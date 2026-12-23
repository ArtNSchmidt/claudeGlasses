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
    trim()
  }

  /** Used by the tool loop, which has to replay assistant and tool_result blocks verbatim. */
  @Synchronized
  fun addRaw(message: BetaMessageParam) {
    messages.add(message)
    trim()
  }

  @Synchronized
  fun clear() {
    messages.clear()
  }

  /**
   * Drops whole turns from the front. A conversation must never start on an assistant message or
   * on an orphaned tool_result, so the window is advanced to the next user message.
   */
  private fun trim() {
    while (messages.size > maxTurns * 2) {
      messages.removeAt(0)
      while (messages.isNotEmpty() && !messages[0].isUser()) {
        messages.removeAt(0)
      }
    }
  }
}
