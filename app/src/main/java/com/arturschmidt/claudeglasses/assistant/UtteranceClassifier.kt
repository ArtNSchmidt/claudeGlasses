package com.arturschmidt.claudeglasses.assistant

import java.text.Normalizer

/**
 * Reads intent off a transcribed utterance with plain phrase matching.
 *
 * Deliberately not a model call: both answers are needed before the request to Claude goes out
 * (a photo has to be taken first, a dismissal must not cost a request at all).
 */
object UtteranceClassifier {

  /** True when the question is about what the wearer is looking at, so a photo should go along. */
  fun wantsToSee(utterance: String): Boolean {
    val normalized = normalize(utterance)
    return VISION_CUES.any { normalized.contains(it) }
  }

  /** True when the wearer is ending the conversation rather than asking something. */
  fun isDismissal(utterance: String): Boolean {
    val normalized = normalize(utterance).trim().trimEnd('.', '!', '?')
    return DISMISSALS.any { normalized == it || normalized.endsWith(" $it") }
  }

  /**
   * Lowercases and strips diacritics, so "O que é isso?" meets the cue "o que e isso". The glasses
   * transcribe Portuguese with accents; the phrase lists are written without them.
   */
  private fun normalize(text: String): String =
      Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(DIACRITICS, "")

  private val DIACRITICS = Regex("\\p{Mn}+")

  /** Phrases that mean "take a photo first and answer about it". Written without accents. */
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
