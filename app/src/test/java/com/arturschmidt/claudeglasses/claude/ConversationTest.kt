package com.arturschmidt.claudeglasses.claude

import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaThinkingBlockParam
import com.anthropic.models.beta.messages.BetaToolResultBlockParam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationTest {

  @Test
  fun `keeps at most maxTurns exchanges`() {
    val conversation = Conversation(maxTurns = 2)

    repeat(5) { turn ->
      conversation.addUserText("pergunta $turn")
      conversation.addAssistantText("resposta $turn")
    }

    val history = conversation.snapshot()
    assertEquals(4, history.size)
    assertTrue(history.first().isUser())
  }

  @Test
  fun `history always starts on a user message after trimming`() {
    val conversation = Conversation(maxTurns = 1)

    conversation.addUserText("primeira")
    conversation.addAssistantText("resposta")
    conversation.addUserText("segunda")

    val history = conversation.snapshot()
    assertEquals(1, history.size)
    assertTrue(history.single().isUser())
  }

  @Test
  fun `ignores a blank assistant reply`() {
    val conversation = Conversation()

    conversation.addUserText("oi")
    conversation.addAssistantText("   ")

    assertEquals(1, conversation.snapshot().size)
  }

  @Test
  fun `clear empties the history`() {
    val conversation = Conversation()
    conversation.addUserText("oi")

    conversation.clear()

    assertTrue(conversation.snapshot().isEmpty())
  }

  @Test
  fun `a turn in progress is never trimmed`() {
    val conversation = Conversation(maxTurns = 1)

    conversation.addUserText("que horas sao?")
    conversation.addRaw(assistantThinkingAndSaying("vou olhar o relogio"))
    conversation.addRaw(toolResult("12:00"))
    conversation.addAssistantText("Meio-dia.")

    assertEquals(4, conversation.snapshot().size)
  }

  @Test
  fun `trimming never leaves an orphaned tool result at the front`() {
    val conversation = Conversation(maxTurns = 2)

    conversation.addUserText("que horas sao?")
    conversation.addRaw(assistantThinkingAndSaying("vou olhar o relogio"))
    conversation.addRaw(toolResult("12:00"))
    conversation.addAssistantText("Meio-dia.")
    conversation.addUserText("e amanha?")

    val history = conversation.snapshot()
    assertEquals(1, history.size)
    assertEquals("e amanha?", history.single().asUser().content().asString())
  }

  @Test
  fun `dropThinking keeps the text of an assistant turn and removes its thinking`() {
    val conversation = Conversation()
    conversation.addUserText("que horas sao?")
    conversation.addRaw(assistantThinkingAndSaying("vou olhar o relogio"))

    conversation.dropThinking()

    val blocks = conversation.snapshot()[1].asAssistant().content().asContentBlockParams()
    assertEquals(1, blocks.size)
    assertFalse(blocks.single().isThinking())
    assertEquals("vou olhar o relogio", blocks.single().asText().text())
  }

  @Test
  fun `a failed turn is removed whole, image included`() {
    val conversation = Conversation()
    conversation.addUserText("oi")
    conversation.addAssistantText("Oi!")
    conversation.addUserTextWithImage("o que é isso?", "bm90LWFuLWltYWdl")

    conversation.removeLastTurn()

    val history = conversation.snapshot()
    assertEquals(2, history.size)
    assertTrue(history.last().isAssistant())
  }

  @Test
  fun `removing a turn also removes the tool rounds that followed its question`() {
    val conversation = Conversation()
    conversation.addUserText("que horas sao?")
    conversation.addRaw(assistantThinkingAndSaying("vou olhar"))
    conversation.addRaw(toolResult("12:00"))

    conversation.removeLastTurn()

    assertTrue(conversation.snapshot().isEmpty())
  }

  private fun assistantThinkingAndSaying(text: String): BetaMessageParam =
      BetaMessageParam.ofAssistantOfContentBlockParams(
          listOf(
              BetaContentBlockParam.ofThinking(
                  BetaThinkingBlockParam.builder().thinking("pensando").signature("sig").build()),
              BetaContentBlockParam.ofText(text),
          ))

  private fun toolResult(output: String): BetaMessageParam =
      BetaMessageParam.ofUserOfContentBlockParams(
          listOf(
              BetaContentBlockParam.ofToolResult(
                  BetaToolResultBlockParam.builder().toolUseId("toolu_1").content(output).build())))
}
