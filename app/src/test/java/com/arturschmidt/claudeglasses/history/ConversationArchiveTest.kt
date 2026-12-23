package com.arturschmidt.claudeglasses.history

import com.arturschmidt.claudeglasses.assistant.Exchange
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConversationArchiveTest {

  @get:Rule val folder = TemporaryFolder()

  private val question = Exchange(fromWearer = true, text = "Que horas são?")
  private val answer = Exchange(fromWearer = false, text = "Meio-dia.")
  private val photoQuestion = Exchange(fromWearer = true, text = "O que é isso?", sawPhoto = true)

  private fun archiveAt(file: File, now: Long = 1_000L) = ConversationArchive(file) { now }

  @Test
  fun `archiving moves the current conversation to the top of the history`() {
    val archive = archiveAt(folder.newFile())
    archive.saveCurrent(listOf(question, answer))
    archive.archiveCurrent()
    archive.saveCurrent(listOf(photoQuestion))
    archive.archiveCurrent()

    assertEquals(listOf("O que é isso?", "Que horas são?"), archive.past.value.map { it.title })
  }

  @Test
  fun `an empty conversation is not archived`() {
    val archive = archiveAt(folder.newFile())
    archive.saveCurrent(emptyList())
    archive.archiveCurrent()

    assertTrue(archive.past.value.isEmpty())
  }

  @Test
  fun `a conversation interrupted by process death is recovered into the history`() {
    val file = File(folder.root, "conversations.json")
    archiveAt(file, now = 42L).saveCurrent(listOf(question, answer))

    val reopened = archiveAt(file)
    reopened.recoverInterrupted()

    val recovered = reopened.past.value.single()
    assertEquals(42L, recovered.startedAt)
    assertEquals(listOf(question, answer), recovered.exchanges)
  }

  @Test
  fun `history and photo markers survive a restart`() {
    val file = File(folder.root, "conversations.json")
    archiveAt(file).apply {
      saveCurrent(listOf(photoQuestion, answer))
      archiveCurrent()
    }

    assertEquals(listOf(photoQuestion, answer), archiveAt(file).past.value.single().exchanges)
  }

  @Test
  fun `a corrupt file starts an empty history instead of crashing`() {
    val file = folder.newFile().apply { writeText("{not json") }

    assertTrue(archiveAt(file).past.value.isEmpty())
  }
}
