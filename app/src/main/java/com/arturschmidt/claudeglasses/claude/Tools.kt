package com.arturschmidt.claudeglasses.claude

import com.anthropic.core.JsonValue
import com.anthropic.models.beta.messages.BetaTool
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * A capability Claude can invoke mid-answer.
 *
 * [run] receives the raw JSON of the tool input so each tool owns its own parsing — the SDK hands
 * tool arguments back as an untyped JSON value, and decoding it in one place here would force a
 * schema abstraction that earns nothing at this size.
 */
interface LocalTool {
  val name: String
  val description: String
  /** JSON Schema property definitions, keyed by argument name. */
  val properties: Map<String, Map<String, Any>>
  val required: List<String>

  suspend fun run(rawInputJson: String): String
}

/**
 * Tools are wired end to end but switched off.
 *
 * Switching [enabled] on moves every request off the streaming path and onto the tool loop in
 * [ClaudeClient], which has to wait for a whole response before it can know whether Claude wants
 * to call something. That costs the wearer the sentence-by-sentence playback that makes the
 * assistant feel fast, so turn it on only once a tool actually earns the delay.
 */
class ToolRegistry(val enabled: Boolean = false, tools: List<LocalTool> = defaults()) {

  private val byName = tools.associateBy { it.name }

  fun isEmpty(): Boolean = !enabled || byName.isEmpty()

  fun find(name: String): LocalTool? = byName[name]

  /** Tool definitions in the shape the Messages API expects. */
  fun definitions(): List<BetaTool> =
      if (isEmpty()) emptyList()
      else
          byName.values.map { tool ->
            val properties =
                BetaTool.InputSchema.Properties.builder()
                    .apply {
                      tool.properties.forEach { (key, schema) ->
                        putAdditionalProperty(key, JsonValue.from(schema))
                      }
                    }
                    .build()
            BetaTool.builder()
                .name(tool.name)
                .description(tool.description)
                .inputSchema(
                    BetaTool.InputSchema.builder().properties(properties).required(tool.required).build())
                .build()
          }

  companion object {
    /**
     * Starter tools. Both answer from the phone, need no network and no credentials, which makes
     * them safe to leave registered while [enabled] is false.
     */
    fun defaults(): List<LocalTool> = listOf(CurrentTimeTool)
  }
}

/** Claude has no clock of its own; without this it guesses the date from context. */
object CurrentTimeTool : LocalTool {
  override val name = "hora_atual"
  override val description =
      "Retorna a data e a hora atuais do telefone do usuário. Use sempre que a pergunta " +
          "depender de que dia ou que horas são agora."
  override val properties = emptyMap<String, Map<String, Any>>()
  override val required = emptyList<String>()

  override suspend fun run(rawInputJson: String): String {
    val now = LocalDateTime.now()
    val weekday = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("pt-BR"))
    return "$weekday, ${now.dayOfMonth}/${now.monthValue}/${now.year}, " +
        "%02d:%02d".format(now.hour, now.minute)
  }
}
