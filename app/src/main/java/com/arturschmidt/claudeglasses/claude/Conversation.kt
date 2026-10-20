package com.arturschmidt.claudeglasses.claude

import com.anthropic.models.messages.Base64ImageSource
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.ImageBlockParam
import com.anthropic.models.messages.MessageParam
import com.anthropic.models.messages.TextBlockParam

/**
 * Rolling conversation history, so follow-ups like "e quanto custa?" resolve against what was
 * just said.
 *
 * Capped by turn count rather than tokens: a spoken exchange is short, and the cap exists to
 * bound cost and latency, not to defend a context limit. Photos are the exception — they are
 * expensive to carry, so old ones are dropped while their text stays.
 */
class Conversation(private val maxTurns: Int = 12) {

  private val messages = mutableListOf<MessageParam>()

  @Synchronized fun snapshot(): List<MessageParam> = messages.toList()

  @Synchronized
  fun addUserText(text: String) {
    messages.add(MessageParam.builder().role(MessageParam.Role.USER).content(text).build())
    trim()
  }

  /** A question asked about what the wearer is looking at, with the photo attached. */
  @Synchronized
  fun addUserTextWithImage(text: String, jpegBase64: String) {
    val image =
        ImageBlockParam.builder()
            .source(
                Base64ImageSource.builder()
                    .mediaType(Base64ImageSource.MediaType.IMAGE_JPEG)
                    .data(jpegBase64)
                    .build())
            .build()
    messages.add(
        MessageParam.builder()
            .role(MessageParam.Role.USER)
            .contentOfBlockParams(
                listOf(
                    ContentBlockParam.ofImage(image),
                    ContentBlockParam.ofText(TextBlockParam.builder().text(text).build())))
            .build())
    trim()
  }

  @Synchronized
  fun addAssistantText(text: String) {
    if (text.isBlank()) return
    messages.add(MessageParam.builder().role(MessageParam.Role.ASSISTANT).content(text).build())
    trim()
  }

  /** Used by the tool loop, which has to replay assistant and tool_result blocks verbatim. */
  @Synchronized
  fun addRaw(message: MessageParam) {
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
      while (messages.isNotEmpty() && messages[0].role() != MessageParam.Role.USER) {
        messages.removeAt(0)
      }
    }
  }
}
