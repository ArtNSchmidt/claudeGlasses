package com.arturschmidt.claudeglasses.claude

import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaTextBlockParam

/**
 * Rolling conversation history, so follow-ups like "e quanto custa?" resolve against what was
 * just said.
 *
 * Capped by turn count rather than tokens: a spoken exchange is short, and the cap exists to
 * bound cost and latency, not to defend a context limit. Photos are the exception — they are
 * expensive to carry, so old ones are dropped while their text stays.
 */
class Conversation(private val maxTurns: Int = 12) {

  private val messages = mutableListOf<BetaMessageParam>()

  @Synchronized fun snapshot(): List<BetaMessageParam> = messages.toList()

  @Synchronized
  fun addUserText(text: String) {
    messages.add(BetaMessageParam.ofUser(text))
    trim()
  }

  /** A question asked about what the wearer is looking at, with the photo attached. */
  @Synchronized
  fun addUserTextWithImage(text: String, jpegBase64: String) {
    val image =
        BetaImageBlockParam.builder()
            .source(
                BetaBase64ImageSource.builder()
                    .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                    .data(jpegBase64)
                    .build())
            .build()
    messages.add(
        BetaMessageParam.ofUserOfContentBlockParams(
            listOf(
                BetaContentBlockParam.ofImage(image),
                BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(text).build()))))
    trim()
  }

  @Synchronized
  fun addAssistantText(text: String) {
    if (text.isBlank()) return
    messages.add(BetaMessageParam.ofAssistant(text))
  }

  /**
   * Used by the tool loop, which has to replay assistant and tool_result blocks verbatim.
   *
   * Does not trim: the loop is mid-turn, and its thinking blocks are bound to the exact history
   * before them. Dropping older messages now would get the next request of the loop rejected.
   */
  @Synchronized
  fun addRaw(message: BetaMessageParam) {
    messages.add(message)
  }

  /**
   * Strips thinking blocks from every assistant turn, keeping their text and tool calls.
   *
   * Call once a turn is over. Claude Opus 5.5 binds each thinking block to the history before it,
   * so the blocks cannot survive [trim] dropping old messages. Removing all of them is allowed (it
   * removes them from the front of the history), and the next turn thinks afresh anyway.
   */
  @Synchronized
  fun dropThinking() {
    messages.replaceAll(::withoutThinking)
  }

  /**
   * Takes back the last question and everything after it. Used when a turn fails: a request the API
   * rejected (an image it could not read, say) would otherwise sit in the history and make every
   * later request fail the same way.
   */
  @Synchronized
  fun removeLastTurn() {
    val lastQuestion = messages.indexOfLast(::isQuestion)
    if (lastQuestion < 0) return
    while (messages.size > lastQuestion) messages.removeAt(messages.lastIndex)
  }

  @Synchronized
  fun clear() {
    messages.clear()
  }

  /**
   * Drops whole turns from the front, and only when a new question comes in, so a turn in progress
   * is never cut. The history must start on a question: an assistant message or a tool_result whose
   * tool_use was dropped is rejected by the API, so the window advances to the next question.
   */
  private fun trim() {
    while (messages.size > maxTurns * 2) {
      messages.removeAt(0)
      while (messages.isNotEmpty() && !isQuestion(messages[0])) {
        messages.removeAt(0)
      }
    }
  }

  /** A user message the wearer asked, as opposed to one carrying tool results. */
  private fun isQuestion(message: BetaMessageParam): Boolean {
    if (!message.isUser()) return false
    val content = message.asUser().content()
    return !content.isContentBlockParams() ||
        content.asContentBlockParams().none { it.isToolResult() }
  }

  private fun withoutThinking(message: BetaMessageParam): BetaMessageParam {
    if (!message.isAssistant()) return message
    val content = message.asAssistant().content()
    if (!content.isContentBlockParams()) return message
    val blocks = content.asContentBlockParams()
    val kept = blocks.filterNot { it.isThinking() || it.isRedactedThinking() }
    return if (kept.size == blocks.size) message
    else BetaMessageParam.ofAssistantOfContentBlockParams(kept)
  }
}
