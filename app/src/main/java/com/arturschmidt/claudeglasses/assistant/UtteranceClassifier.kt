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

  /**
   * True when the whole utterance is a sign-off ("valeu", "muito obrigado, Claude") rather than a
   * question that happens to contain one ("a que horas o voo chega?").
   *
   * Filler words are peeled off both ends and what remains must be exactly a dismissal phrase.
   */
  fun isDismissal(utterance: String): Boolean {
    val words = normalize(utterance).split(NON_WORD).filter { it.isNotEmpty() }
    val start = words.indexOfFirst { it !in FILLERS }
    if (start < 0) return false
    val end = words.indexOfLast { it !in FILLERS }
    return words.subList(start, end + 1).joinToString(" ") in DISMISSALS
  }

  /**
   * Lowercases and strips diacritics, so "O que é isso?" meets the cue "o que e isso". The glasses
   * transcribe Portuguese with accents; the phrase lists are written without them.
   */
  private fun normalize(text: String): String =
      Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(DIACRITICS, "")

  private val DIACRITICS = Regex("\\p{Mn}+")
  private val NON_WORD = Regex("[^a-z0-9]+")

  /** Phrases that mean "take a photo first and answer about it". Written without accents. */
  private val VISION_CUES =
      listOf(
          "o que estou vendo",
          "o que eu estou vendo",
          "o que eu vejo",
          "voce ve",
          "consegue ver",
          "ta vendo",
          "esta vendo",
          "enxerga",
          "que lugar e esse",
          "que lugar e este",
          "tira uma foto",
          "tire uma foto",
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
          "can you see",
          "what do you see",
          "look at this",
          "read this",
      )

  private val DISMISSALS =
      setOf("obrigado", "obrigada", "valeu", "tchau", "chega", "pode parar", "para", "cancela")

  /** Words that can surround a sign-off without changing it: "ok, valeu, Claude". */
  private val FILLERS =
      setOf("ok", "okay", "ta", "beleza", "entao", "e", "isso", "so", "muito", "claude", "por", "enquanto")
}
