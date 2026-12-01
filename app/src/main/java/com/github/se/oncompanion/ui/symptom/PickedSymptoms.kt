// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType

/**
 * The symptoms already picked when the symptom form opens, and how strong each one was, so what the
 * patient chose in the Overview's check-in sheet is kept when they switch to speaking.
 *
 * @property types the symptoms picked, in the order they were picked
 * @property strengths how strong each picked symptom was, for those that have a strength
 */
data class PickedSymptoms(
    val types: List<SymptomType> = emptyList(),
    val strengths: Map<SymptomType, Int> = emptyMap(),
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
  }
}
