package com.arturschmidt.claudeglasses.claude

import android.util.Log
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.BetaThinkingConfigAdaptive
import com.anthropic.models.beta.messages.BetaToolResultBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams
import com.anthropic.models.messages.Model
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Talks to the Messages API.
 *
 * Two paths, picked by whether any tool is registered:
 *  - no tools: stream, so the first sentence can start playing while the rest is still being
 *    written. This is the shipping configuration.
 *  - tools: a request/response loop, because a tool call can only be acted on once the whole
 *    response has arrived.
 *
 * Requests go through the beta Messages endpoint for one reason: server-side refusal fallbacks.
 * When the model's safety classifiers decline a request, the API reruns it on a fallback model in
 * the same round trip, so a false positive costs the wearer nothing. The streamed text is the same
 * either way; a switch only adds a `fallback` block that this client ignores.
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
        else loopWithTools(conversation, onChunk).also { conversation.dropThinking() }
      }

  private suspend fun streamReply(conversation: Conversation, onChunk: (String) -> Unit): String {
    val reply = StringBuilder()
    var refused = false
    client.beta().messages().createStreaming(buildParams(conversation.snapshot())).use { response ->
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
        event.messageDelta().ifPresent { messageDelta ->
          if (messageDelta.delta().stopReason().orElse(null) == BetaStopReason.REFUSAL) {
            refused = true
          }
        }
      }
    }
    return finish(conversation, reply.toString(), refused, onChunk)
  }

  private suspend fun loopWithTools(conversation: Conversation, onChunk: (String) -> Unit): String {
    var spoken = ""
    repeat(MAX_TOOL_ROUNDS) {
      currentCoroutineContext().ensureActive()
      val response: BetaMessage = client.beta().messages().create(buildParams(conversation.snapshot()))
      val stopReason = response.stopReason().orElse(null)

      val text = response.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString(" ")
      if (stopReason == BetaStopReason.REFUSAL) {
        if (text.isNotBlank()) onChunk(text)
        return finish(conversation, text, refused = true, onChunk)
      }
      if (text.isNotBlank()) {
        spoken = text
        onChunk(text)
      }

      // Replay the assistant turn verbatim: dropping thinking or tool_use blocks here would
      // orphan the tool_result that follows.
      conversation.addRaw(response.toParam())

      if (stopReason != BetaStopReason.TOOL_USE) {
        return spoken
      }

      val results = mutableListOf<BetaContentBlockParam>()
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
            BetaContentBlockParam.ofToolResult(
                BetaToolResultBlockParam.builder()
                    .toolUseId(toolUse.id())
                    .content(output)
                    .isError(failed)
                    .build()))
      }

      // Every tool_result for one assistant turn goes back in a single user message.
      conversation.addRaw(BetaMessageParam.ofUserOfContentBlockParams(results))
    }
    Log.w(TAG, "Tool loop hit $MAX_TOOL_ROUNDS rounds without settling")
    return spoken
  }

  /**
   * Records the reply and returns what was spoken. When every model in the fallback chain declined,
   * the wearer hears [RefusalNotice.LINE] instead of silence or a sentence cut off mid-way.
   */
  private fun finish(
      conversation: Conversation,
      text: String,
      refused: Boolean,
      onChunk: (String) -> Unit,
  ): String {
    val spoken = if (refused) RefusalNotice.appendTo(text) else text
    if (refused) {
      Log.w(TAG, "Request declined by every model in the fallback chain")
      onChunk(" " + RefusalNotice.LINE)
    }
    conversation.addAssistantText(spoken)
    return spoken
  }

  private fun buildParams(history: List<BetaMessageParam>): MessageCreateParams {
    val builder =
        MessageCreateParams.builder()
            .model(Model.CLAUDE_OPUS_5_5)
            .maxTokens(MAX_TOKENS)
            // The system prompt is byte-identical on every turn, so it caches cleanly and the
            // volatile part of the request (the conversation) sits after the breakpoint.
            .systemOfBetaTextBlockParams(
                listOf(
                    BetaTextBlockParam.builder()
                        .text(SystemPrompt.VOICE)
                        .cacheControl(BetaCacheControlEphemeral.builder().build())
                        .build()))
            .thinking(BetaThinkingConfigAdaptive.builder().build())
            // Spoken answers are short and latency matters more than depth here. Set explicitly:
            // Opus 5.5 defaults to medium. Raise it if you start asking the glasses harder
            // questions.
            .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
            // On a policy decline the API reruns the request on the model it picks for that
            // refusal category, instead of returning an empty answer.
            .fallbacksDefault()
            .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
            .messages(history)

    tools.definitions().forEach { builder.addTool(it) }
    return builder.build()
  }

  private companion object {
    const val TAG = "ClaudeClient"
    // Adaptive thinking spends from this budget too, so a tight cap can cut a reply mid-sentence.
    // Spoken replies stay short because the system prompt asks for it; unused room costs nothing.
    const val MAX_TOKENS = 16_000L
    const val MAX_TOOL_ROUNDS = 5
  }
}

/** What the wearer hears when no model in the chain would answer. */
object RefusalNotice {
  const val LINE = "Essa eu prefiro não responder."

  /** Keeps whatever was already spoken and closes it with [LINE]. */
  fun appendTo(partial: String): String =
      if (partial.isBlank()) LINE else partial.trimEnd() + " " + LINE
}
