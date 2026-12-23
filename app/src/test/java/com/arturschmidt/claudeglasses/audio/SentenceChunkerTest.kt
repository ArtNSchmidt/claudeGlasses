package com.arturschmidt.claudeglasses.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SentenceChunkerTest {

  @Test
  fun `emits a sentence once its terminator is followed by whitespace`() {
    val chunker = SentenceChunker()

    assertEquals(emptyList<String>(), chunker.push("Hoje faz vinte e tres graus em Sao Paulo."))
    assertEquals(
        listOf("Hoje faz vinte e tres graus em Sao Paulo."),
        chunker.push(" Leve um casaco."),
    )
  }

  @Test
  fun `keeps a decimal point inside one chunk`() {
    val chunker = SentenceChunker()

    val chunks = chunker.push("O aluguel custa R$ 1.500 por mes. Fim ")

    assertEquals(listOf("O aluguel custa R$ 1.500 por mes."), chunks)
  }

  @Test
  fun `does not split before the minimum chunk length`() {
    val chunker = SentenceChunker(minChunkLength = 24)

    assertEquals(emptyList<String>(), chunker.push("Sim. Claro. "))
    assertEquals("Sim. Claro.", chunker.flush())
  }

  @Test
  fun `flush returns the unterminated tail and then nothing`() {
    val chunker = SentenceChunker()
    chunker.push("Uma resposta sem ponto final")

    assertEquals("Uma resposta sem ponto final", chunker.flush())
    assertNull(chunker.flush())
  }

  @Test
  fun `reassembles a sentence split across many deltas`() {
    val chunker = SentenceChunker()
    val deltas = listOf("A capital ", "da Franca ", "e Paris", ".", " Quer ", "saber mais?")

    val chunks = deltas.flatMap { chunker.push(it) }

    assertEquals(listOf("A capital da Franca e Paris."), chunks)
    assertEquals("Quer saber mais?", chunker.flush())
  }
}
