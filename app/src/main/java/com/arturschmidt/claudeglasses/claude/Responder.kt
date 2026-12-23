package com.arturschmidt.claudeglasses.claude

/**
 * Whatever answers the wearer. [ClaudeClient] in the app; a canned fake in instrumented tests, so
 * the whole glasses-to-transcript path can run without a network or an API key.
 */
interface Responder {
  /**
   * Answers [conversation] as it stands and appends the reply to it. [onChunk] receives speakable
   * fragments in order; cancelling the caller aborts mid-reply.
   */
  suspend fun reply(conversation: Conversation, onChunk: (String) -> Unit): String
}
