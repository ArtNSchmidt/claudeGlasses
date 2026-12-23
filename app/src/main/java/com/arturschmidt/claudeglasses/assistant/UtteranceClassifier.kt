package com.arturschmidt.claudeglasses.assistant

/**
 * Reads intent off a transcribed utterance with plain phrase matching.
 *
 * Deliberately not a model call: both answers are needed before the request to Claude goes out
 * (a photo has to be taken first, a dismissal must not cost a request at all).
 */
object UtteranceClassifier {

  /** True when the question is about what the wearer is looking at, so a photo should go along. */
  fun wantsToSee(utterance: String): Boolean {
    val normalized = utterance.lowercase()
    return VISION_CUES.any { normalized.contains(it) }
  }

  /** True when the wearer is ending the conversation rather than asking something. */
  fun isDismissal(utterance: String): Boolean {
    val normalized = utterance.lowercase().trim().trimEnd('.', '!', '?')
    return DISMISSALS.any { normalized == it || normalized.endsWith(" $it") }
  }

  /** Phrases that mean "take a photo first and answer about it". */
  private val VISION_CUES =
      listOf(
          "o que estou vendo",
          "o que eu estou vendo",
          "o que e isso",
          "que isso",
          "olha isso",
          "olhe isso",
          "olha pra isso",
          "veja isso",
          "da uma olhada",
          "descreve",
          "descreva",
          "le isso",
          "leia isso",
          "esta escrito",
          "ta escrito",
          "na minha frente",
          "what am i looking at",
          "look at this",
          "read this",
      )

  private val DISMISSALS =
      listOf("obrigado", "obrigada", "valeu", "tchau", "chega", "pode parar", "para", "cancela")
}
