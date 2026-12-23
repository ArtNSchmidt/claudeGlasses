package com.arturschmidt.claudeglasses.history

import com.arturschmidt.claudeglasses.assistant.Exchange
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A finished conversation, as the wearer saw it on the phone. */
data class SavedConversation(val startedAt: Long, val exchanges: List<Exchange>) {
  /** The first thing the wearer asked, used as the conversation's title. */
  val title: String
    get() = exchanges.firstOrNull { it.fromWearer }?.text ?: exchanges.firstOrNull()?.text.orEmpty()
}

/**
 * Past conversations, kept on the phone in one small JSON file.
 *
 * The conversation in progress is written as it grows, so a process that Android kills (the app
 * runs with the screen off) loses nothing: [recoverInterrupted] files it into the history on the
 * next start. Only text is stored; photos never leave the request that carried them.
 */
class ConversationArchive(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
  private val lock = Any()
  private var current: SavedConversation? = null

  private val _past = MutableStateFlow<List<SavedConversation>>(emptyList())
  /** Newest first. */
  val past: StateFlow<List<SavedConversation>> = _past.asStateFlow()

  init {
    val stored = read()
    current = stored.first
    _past.value = stored.second
  }

  /** Keeps the conversation in progress on disk. An empty one is simply forgotten. */
  fun saveCurrent(exchanges: List<Exchange>) =
      synchronized(lock) {
        current =
            if (exchanges.isEmpty()) null
            else SavedConversation(current?.startedAt ?: clock(), exchanges)
        write()
      }

  /** Moves the conversation in progress into the history. Called for "Nova conversa". */
  fun archiveCurrent() =
      synchronized(lock) {
        current?.let { _past.value = (listOf(it) + _past.value).take(MAX_CONVERSATIONS) }
        current = null
        write()
      }

  /** On start-up: a conversation the last process did not get to archive goes into the history. */
  fun recoverInterrupted() = archiveCurrent()

  private fun read(): Pair<SavedConversation?, List<SavedConversation>> {
    if (!file.exists()) return null to emptyList()
    return runCatching {
          val root = JSONObject(file.readText())
          val current = root.optJSONObject(KEY_CURRENT)?.let(::conversationFrom)
          val pastArray = root.optJSONArray(KEY_PAST) ?: JSONArray()
          val past = (0 until pastArray.length()).map { conversationFrom(pastArray.getJSONObject(it)) }
          current to past
        }
        .getOrElse { null to emptyList() }
  }

  private fun write() {
    val root =
        JSONObject()
            .put(KEY_CURRENT, current?.let(::toJson) ?: JSONObject.NULL)
            .put(KEY_PAST, JSONArray().apply { _past.value.forEach { put(toJson(it)) } })
    // Write-then-rename, so a kill mid-write cannot leave a truncated file behind.
    val temp = File(file.parentFile, file.name + ".tmp")
    temp.writeText(root.toString())
    if (!temp.renameTo(file)) {
      file.delete()
      temp.renameTo(file)
    }
  }

  private fun toJson(conversation: SavedConversation): JSONObject =
      JSONObject()
          .put(KEY_STARTED_AT, conversation.startedAt)
          .put(
              KEY_EXCHANGES,
              JSONArray().apply {
                conversation.exchanges.forEach { exchange ->
                  put(
                      JSONObject()
                          .put(KEY_FROM_WEARER, exchange.fromWearer)
                          .put(KEY_TEXT, exchange.text)
                          .put(KEY_SAW_PHOTO, exchange.sawPhoto))
                }
              })

  private fun conversationFrom(json: JSONObject): SavedConversation {
    val array = json.getJSONArray(KEY_EXCHANGES)
    val exchanges =
        (0 until array.length()).map { index ->
          val item = array.getJSONObject(index)
          Exchange(
              fromWearer = item.getBoolean(KEY_FROM_WEARER),
              text = item.getString(KEY_TEXT),
              sawPhoto = item.optBoolean(KEY_SAW_PHOTO, false),
          )
        }
    return SavedConversation(json.getLong(KEY_STARTED_AT), exchanges)
  }

  private companion object {
    const val MAX_CONVERSATIONS = 200
    const val KEY_CURRENT = "current"
    const val KEY_PAST = "past"
    const val KEY_STARTED_AT = "startedAt"
    const val KEY_EXCHANGES = "exchanges"
    const val KEY_FROM_WEARER = "fromWearer"
    const val KEY_TEXT = "text"
    const val KEY_SAW_PHOTO = "sawPhoto"
  }
}
