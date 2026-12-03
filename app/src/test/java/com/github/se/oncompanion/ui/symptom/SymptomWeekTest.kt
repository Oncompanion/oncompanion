// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests of the journal's week summary: which week it sums up, its days, each day's highest
 * intensity and the symptom logged most often.
 */
class SymptomWeekTest {

  /** Wednesday 7 October 2026: its week runs from Monday 5 to Sunday 11 October. */
  private val today = LocalDate.of(2026, 10, 7)

  private fun entry(vararg types: SymptomType, intensity: Int? = null) =
      JournalEntry(
          SymptomEntry(types = types.toList(), intensity = intensity, occurredAt = Instant.EPOCH),
          LocalTime.NOON,
      )

  private fun other(name: String?) =
      JournalEntry(
          SymptomEntry(
              types = listOf(SymptomType.OTHER),
              otherName = name,
              occurredAt = Instant.EPOCH,
          ),
          LocalTime.NOON,
      )

  private fun day(date: String, vararg entries: JournalEntry) =
      JournalDay(LocalDate.parse(date), entries.toList())

  @Test
  fun theSummary_isOfThisWeek_elseLastWeek_elseNone() {
    val pain = entry(SymptomType.PAIN)
    // (days, today) to the Monday of the week summed up and whether it is last week; null for none
    val cases =
        listOf(
            (emptyList<JournalDay>() to today) to null,
            // Logged this week: last week's entries don't count
            (listOf(day("2026-10-05", pain), day("2026-10-04", pain, pain)) to today) to
                Triple("2026-10-05", false, 1),
            // Nothing this week: last week, from its Monday to its Sunday
            (listOf(day("2026-10-04", pain), day("2026-09-28", pain)) to today) to
                Triple("2026-09-28", true, 2),
            // On a Monday, yesterday was last week
            (listOf(day("2026-10-04", pain)) to LocalDate.of(2026, 10, 5)) to
                Triple("2026-09-28", true, 1),
            // Two weeks ago, or next week, is never shown
            (listOf(day("2026-09-27", pain)) to today) to null,
            (listOf(day("2026-10-12", pain)) to today) to null,
        )
    for ((input, expected) in cases) {
      val (days, now) = input
      val summary = weekSummaryOf(days, now)
      if (expected == null) {
        assertNull("$input", summary)
      } else {
        val (monday, isLastWeek, count) = expected
        assertEquals("$input", LocalDate.parse(monday), summary!!.days.first().date)
        assertEquals("$input", isLastWeek, summary.isLastWeek)
        assertEquals("$input", count, summary.entryCount)
      }
    }
  }

  @Test
  fun theWeek_runsFromMondayToSunday_whateverTheDayOfToday() {
    // Monday and Sunday are the first and last days of the week they belong to
    for ((now, monday) in
        listOf(
            "2026-10-05" to "2026-10-05",
            "2026-10-11" to "2026-10-05",
            "2026-10-12" to "2026-10-12",
        )) {
      val summary = weekSummaryOf(listOf(day(now, entry(SymptomType.PAIN))), LocalDate.parse(now))!!
      assertEquals(LocalDate.parse(monday), summary.days.first().date)
      assertEquals(LocalDate.parse(monday).plusDays(6), summary.days.last().date)
      assertEquals(7, summary.days.size)
    }
  }

  @Test
  fun eachDay_showsItsHighestIntensity_orWhetherSomethingWasLogged() {
    val summary =
        weekSummaryOf(
            listOf(
                // Newest first, as in the journal
                day("2026-10-07", entry(SymptomType.PAIN)),
                day(
                    "2026-10-06",
                    entry(SymptomType.FATIGUE, intensity = 3),
                    entry(SymptomType.NAUSEA, intensity = 8),
                    entry(SymptomType.FEVER),
                ),
                // Last week: not counted
                day("2026-10-02", entry(SymptomType.FEVER, intensity = 10)),
            ),
            today,
        )!!

    val byDate = summary.days.associateBy { it.date.toString() }
    assertEquals(WeekDay(LocalDate.parse("2026-10-05"), null, false), byDate["2026-10-05"])
    assertEquals(WeekDay(LocalDate.parse("2026-10-06"), 8, true), byDate["2026-10-06"])
    assertEquals(WeekDay(LocalDate.parse("2026-10-07"), null, true), byDate["2026-10-07"])
    assertEquals(WeekDay(LocalDate.parse("2026-10-08"), null, false), byDate["2026-10-08"])
    assertEquals(4, summary.entryCount)
  }

  @Test
  fun aDay_showsItsStrongestSymptom_amongOldAndNewEntries() {
    val strengths =
        JournalEntry(
            SymptomEntry(
                types = listOf(SymptomType.FATIGUE, SymptomType.NAUSEA),
                strengths = mapOf(SymptomType.FATIGUE to 4, SymptomType.NAUSEA to 6),
                occurredAt = Instant.EPOCH,
            ),
            LocalTime.NOON,
        )

    // An intensity an older app version left beside a strength doesn't count
    val leftover =
        JournalEntry(
            SymptomEntry(
                types = listOf(SymptomType.FEVER),
                intensity = 10,
                strengths = mapOf(SymptomType.FEVER to 2),
                occurredAt = Instant.EPOCH,
            ),
            LocalTime.NOON,
        )

    val summary =
        weekSummaryOf(
            listOf(day("2026-10-06", entry(SymptomType.PAIN, intensity = 5), strengths, leftover)),
            today,
        )!!

    assertEquals(6, summary.days.single { it.date == LocalDate.parse("2026-10-06") }.intensity)
  }

  @Test
  fun mostOften_isTheSymptomLoggedTheMost_orNoneOnATie() {
    val cases =
        listOf(
            listOf(entry(SymptomType.PAIN), entry(SymptomType.FATIGUE, SymptomType.PAIN)) to
                WeekSymptom(SymptomType.PAIN),
            listOf(entry(SymptomType.NAUSEA), entry(SymptomType.FATIGUE)) to null,
            listOf(entry(SymptomType.HEADACHE, SymptomType.FATIGUE)) to null,
            // An "Other" from before it could be named
            listOf(entry(SymptomType.OTHER)) to WeekSymptom(SymptomType.OTHER),
            // Each named "Other" is its own symptom, however its name was typed
            listOf(other("Hiccups"), other(" hiccups "), entry(SymptomType.NAUSEA)) to
                WeekSymptom(SymptomType.OTHER, "Hiccups"),
            listOf(other("Hiccups"), other("Cramps"), entry(SymptomType.NAUSEA)) to null,
            listOf(other("Hiccups"), other(null), entry(SymptomType.NAUSEA)) to null,
        )
    for ((entries, expected) in cases) {
      val summary = weekSummaryOf(listOf(JournalDay(today, entries)), today)!!
      assertEquals(expected, summary.mostOften)
      assertEquals(entries.size, summary.entryCount)
    }
  }
}
