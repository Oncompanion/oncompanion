// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException

/**
 * What is already filled in when the symptom form opens, so what the patient chose in the
 * Overview's check-in sheet is kept when they switch to speaking: the symptoms and how strong each
 * one was, when, and a note.
 *
 * @property types the symptoms picked, in the order they were picked
 * @property strengths how strong each picked symptom was, for those that have a strength
 * @property date the day chosen, or `null` for today
 * @property time the time chosen, or `null` for now
 * @property notes the note typed, or empty
 * @property otherName the name typed for "Other", or empty
 */
data class PickedSymptoms(
    val types: List<SymptomType> = emptyList(),
    val strengths: Map<SymptomType, Int> = emptyMap(),
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val notes: String = "",
    val otherName: String = "",
) {

  /**
   * These picks as a route argument, e.g. `NAUSEA:4,FATIGUE`: each symptom in order, with its
   * strength when it has one. Symptom names hold only letters and `_`, so nothing needs escaping.
   */
  fun toArg(): String =
      types.joinToString(SEPARATOR) { type ->
        strengths[type]?.let { "${type.name}$STRENGTH_MARK$it" } ?: type.name
      }

  /** Reads route arguments made by [toArg]. */
  companion object {
    private const val SEPARATOR = ","
    private const val STRENGTH_MARK = ":"

    /**
     * The picks in [arg], made by [toArg]. Whatever can't be read is left out rather than failing,
     * since a route can be typed by hand: an unknown symptom or one given twice is skipped, and a
     * strength that isn't a number from [SymptomEntry.MIN_INTENSITY] to
     * [SymptomEntry.MAX_INTENSITY] leaves its symptom without one. `null` or blank picks nothing.
     */
    fun fromArg(arg: String?): PickedSymptoms {
      if (arg.isNullOrBlank()) return PickedSymptoms()
      val types = mutableListOf<SymptomType>()
      val strengths = mutableMapOf<SymptomType, Int>()
      for (part in arg.split(SEPARATOR)) {
        val name = part.substringBefore(STRENGTH_MARK)
        val type = SymptomType.entries.firstOrNull { it.name == name }
        if (type == null || type in types) continue
        types += type
        part
            .substringAfter(STRENGTH_MARK, missingDelimiterValue = "")
            .toIntOrNull()
            ?.takeIf { it in SymptomEntry.MIN_INTENSITY..SymptomEntry.MAX_INTENSITY }
            ?.let { strengths[type] = it }
      }
      return PickedSymptoms(types, strengths)
    }

    /**
     * What is filled in from the route's arguments: the symptoms in [picked], made by [toArg], the
     * day in [date] and the time in [time] (ISO, e.g. `2026-12-01` and `21:00`), the note in
     * [notes] and the name of "Other" in [otherName]. As with [fromArg], what can't be read is left
     * out, and a text longer than an entry can store is cut.
     */
    fun fromArgs(
        picked: String?,
        date: String?,
        time: String?,
        notes: String?,
        otherName: String?,
    ): PickedSymptoms =
        fromArg(picked)
            .copy(
                date = date?.let { parsedOrNull { LocalDate.parse(it) } },
                time = time?.let { parsedOrNull { LocalTime.parse(it) } },
                notes = notes.orEmpty().take(SymptomEntry.MAX_NOTES_LENGTH),
                otherName = otherName.orEmpty().take(SymptomEntry.MAX_OTHER_NAME_LENGTH),
            )

    private fun <T> parsedOrNull(parse: () -> T): T? =
        try {
          parse()
        } catch (_: DateTimeParseException) {
          null
        }
  }
}
