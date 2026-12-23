package com.arturschmidt.claudeglasses.audio

/**
 * Turns a stream of token deltas into speakable chunks.
 *
 * Speaking sentence by sentence as they arrive is what makes the assistant feel responsive: the
 * first sentence is already in the wearer's ears while Claude is still writing the third.
 */
class SentenceChunker(private val minChunkLength: Int = 24) {

  private val buffer = StringBuilder()

  /** Feeds a delta and returns any complete chunks it closed off. */
  fun push(delta: String): List<String> {
    buffer.append(delta)
    val chunks = mutableListOf<String>()
    while (true) {
      val cut = findBoundary() ?: break
      val chunk = buffer.substring(0, cut).trim()
      buffer.delete(0, cut)
      if (chunk.isNotEmpty()) chunks.add(chunk)
    }
    return chunks
  }

  /** Returns whatever is left once the stream ends. */
  fun flush(): String? {
    val rest = buffer.toString().trim()
    buffer.setLength(0)
    return rest.ifEmpty { null }
  }

  /**
   * Index just past a sentence terminator, or null if the buffer holds no complete sentence yet.
   * A terminator only counts when followed by whitespace, so "R$ 1.500" stays whole. An
   * abbreviation such as "Dr. Silva" does split; the TTS just pauses there, which is harmless.
   */
  private fun findBoundary(): Int? {
    for (index in 0 until buffer.length - 1) {
      if (index + 1 < minChunkLength) continue
      val char = buffer[index]
      if (char != '.' && char != '!' && char != '?' && char != '\n') continue
      if (!buffer[index + 1].isWhitespace()) continue
      return index + 1
    }
    return null
  }
}
