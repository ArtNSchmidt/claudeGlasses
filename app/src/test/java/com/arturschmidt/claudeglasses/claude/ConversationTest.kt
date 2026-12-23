package com.arturschmidt.claudeglasses.claude

import com.anthropic.models.messages.MessageParam
import org.junit.Assert.assertEquals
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
    assertEquals(MessageParam.Role.USER, history.first().role())
  }

  @Test
  fun `history always starts on a user message after trimming`() {
    val conversation = Conversation(maxTurns = 1)

    conversation.addUserText("primeira")
    conversation.addAssistantText("resposta")
    conversation.addUserText("segunda")

    val history = conversation.snapshot()
    assertEquals(1, history.size)
    assertEquals(MessageParam.Role.USER, history.single().role())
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
}
