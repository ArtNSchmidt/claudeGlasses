package com.arturschmidt.claudeglasses

import com.arturschmidt.claudeglasses.claude.Conversation
import com.arturschmidt.claudeglasses.claude.Responder

/** The real app wiring with one change: Claude is [CannedResponder], so no network is needed. */
class TestClaudeGlassesApp : ClaudeGlassesApp() {
  override fun createResponder(): Responder = CannedResponder
}

/** Answers every question with [ANSWER], the way ClaudeClient would: spoken, then recorded. */
object CannedResponder : Responder {
  const val ANSWER = "Paris é a capital da França."

  override suspend fun reply(conversation: Conversation, onChunk: (String) -> Unit): String {
    onChunk(ANSWER)
    conversation.addAssistantText(ANSWER)
    return ANSWER
  }
}
