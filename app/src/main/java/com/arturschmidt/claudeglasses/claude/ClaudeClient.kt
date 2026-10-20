package com.arturschmidt.claudeglasses.claude

import android.util.Log
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.Message
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.MessageParam
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
import com.anthropic.models.messages.ThinkingConfigAdaptive
import com.anthropic.models.messages.ToolResultBlockParam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * Talks to the Messages API.
 *
 * Two paths, picked by whether any tool is registered:
 *  - no tools: stream, so the first sentence can start playing while the rest is still being
 *    written. This is the shipping configuration.
 *  - tools: a request/response loop, because a tool call can only be acted on once the whole
 *    response has arrived.
 */
class ClaudeClient(apiKey: String, private val tools: ToolRegistry = ToolRegistry()) {

  private val client: AnthropicClient =
      AnthropicOkHttpClient.builder().apiKey(apiKey).build()

  /**
   * Answers the conversation as it currently stands and appends Claude's reply to it.
   *
   * [onChunk] is called from a background thread with speakable fragments, in order. Cancelling
   * the calling coroutine aborts mid-reply, which is what barge-in relies on.
   */
  suspend fun reply(conversation: Conversation, onChunk: (String) -> Unit): String =
      withContext(Dispatchers.IO) {
        if (tools.isEmpty()) streamReply(conversation, onChunk)
        else loopWithTools(conversation, onChunk)
      }

  private suspend fun streamReply(conversation: Conversation, onChunk: (String) -> Unit): String {
    val reply = StringBuilder()
    client.messages().createStreaming(buildParams(conversation.snapshot())).use { response ->
      val events = response.stream().iterator()
      while (events.hasNext()) {
        currentCoroutineContext().ensureActive()
        val event = events.next()
        event.contentBlockDelta().ifPresent { blockDelta ->
          blockDelta.delta().text().ifPresent { textDelta ->
            reply.append(textDelta.text())
            onChunk(textDelta.text())
          }
        }
      }
    }
    val text = reply.toString()
    conversation.addAssistantText(text)
    return text
  }

  private suspend fun loopWithTools(conversation: Conversation, onChunk: (String) -> Unit): String {
    var spoken = ""
    repeat(MAX_TOOL_ROUNDS) {
      currentCoroutineContext().ensureActive()
      val response: Message = client.messages().create(buildParams(conversation.snapshot()))

      val text = response.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString(" ")
      if (text.isNotBlank()) {
        spoken = text
        onChunk(text)
      }

      // Replay the assistant turn verbatim: dropping thinking or tool_use blocks here would
      // orphan the tool_result that follows.
      conversation.addRaw(response.toParam())

      if (response.stopReason().orElse(null) != StopReason.TOOL_USE) {
        return spoken
      }

      val results = mutableListOf<ContentBlockParam>()
      for (block in response.content()) {
        val toolUse = block.toolUse().orElse(null) ?: continue
        val tool = tools.find(toolUse.name())
        val (output, failed) =
            if (tool == null) {
              "Ferramenta desconhecida: ${toolUse.name()}" to true
            } else {
              runCatching { tool.run(toolUse._input().toString()) }
                  .fold({ it to false }, { error -> (error.message ?: "falhou") to true })
            }
        results.add(
            ContentBlockParam.ofToolResult(
                ToolResultBlockParam.builder()
                    .toolUseId(toolUse.id())
                    .content(output)
                    .isError(failed)
                    .build()))
      }

      // Every tool_result for one assistant turn goes back in a single user message.
      conversation.addRaw(
          MessageParam.builder()
              .role(MessageParam.Role.USER)
              .contentOfBlockParams(results)
              .build())
    }
    Log.w(TAG, "Tool loop hit $MAX_TOOL_ROUNDS rounds without settling")
    return spoken
  }

  private fun buildParams(history: List<MessageParam>): MessageCreateParams {
    val builder =
        MessageCreateParams.builder()
            .model(MODEL)
            .maxTokens(MAX_TOKENS)
            // The system prompt is byte-identical on every turn, so it caches cleanly and the
            // volatile part of the request (the conversation) sits after the breakpoint.
            .systemOfTextBlockParams(
                listOf(
                    TextBlockParam.builder()
                        .text(SystemPrompt.VOICE)
                        .cacheControl(CacheControlEphemeral.builder().build())
                        .build()))
            .thinking(ThinkingConfigAdaptive.builder().build())
            // Spoken answers are short and latency matters more than depth here. Raise this if
            // you start asking the glasses harder questions.
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .messages(history)

    tools.definitions().forEach { builder.addTool(it) }
    return builder.build()
  }

  private companion object {
    const val TAG = "ClaudeClient"
    const val MODEL = "claude-opus-5"
    const val MAX_TOKENS = 2_000L
    const val MAX_TOOL_ROUNDS = 5
  }
}
