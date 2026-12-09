// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Checks the weeks of the Month grid and the marks under each of its days. */
class PlanningMonthLayoutTest {
  private fun month(text: String) = PlanningPeriod.of(PlanningView.MONTH, LocalDate.parse(text))

  @Test
  fun aMonthShowsTheWholeWeeksThatHoldItsDays() {
    // month to (rows, first day shown, last day shown)
    val cases =
        listOf(
            // Starts on a Monday, ends on a Tuesday
            "2026-06-01" to Triple(5, "2026-06-01", "2026-07-05"),
            // Starts on a Sunday: its first row is almost all of the month before
            "2026-11-01" to Triple(6, "2026-10-26", "2026-12-06"),
            // 28 days from a Monday: four rows, no other month shown
            "2027-02-01" to Triple(4, "2027-02-01", "2027-02-28"),
            // Year 1 starts on a Monday
            "0001-01-01" to Triple(5, "0001-01-01", "0001-02-04"),
        )
    for ((start, expected) in cases) {
      val weeks = monthWeeks(month(start))
      val (rows, first, last) = expected
      assertEquals(start, rows, weeks.size)
      assertEquals(start, List(rows) { 7 }, weeks.map { it.size })
      assertEquals(start, LocalDate.parse(first), weeks.first().first())
      assertEquals(start, LocalDate.parse(last), weeks.last().last())
      assertEquals(start, DayOfWeek.MONDAY, weeks.first().first()?.dayOfWeek)
    }
  }

  @Test
  fun theLastMonthLeavesTheDaysAfterYear9999Empty() {
    val lastRow = monthWeeks(month("9999-12-01")).last()
    // 31 December 9999 is a Friday: Saturday and Sunday are past the last supported day
    assertEquals(PlanningDates.MAX_DAY, lastRow[4])
    assertEquals(listOf(null, null), lastRow.drop(5))
  }

  @Test
  fun onlyAMonthHasAMonthGrid() {
    assertThrows(IllegalArgumentException::class.java) {
      monthWeeks(PlanningPeriod.of(PlanningView.WEEK, LocalDate.parse("2026-11-17")))
    }
  }

  @Test
  fun aDayIsMarkedForItsAppointmentsAndEventsButNotItsMedications() {
    val time = PlanningTiming.Timed(Instant.parse("2026-11-17T10:00:00Z"))
    val appointment = PlanningItem(PlanningSource.Appointment("a"), time, "Oncology")
    val event = PlanningItem(PlanningSource.Event("e"), time, "Yoga")
    val medication =
        PlanningItem(
            PlanningSource.Medication("p", "m"),
            PlanningTiming.DateOnly(LocalDate.parse("2026-11-17")),
            "Ondansetron",
        )
    val cases =
        listOf(
            emptyList<PlanningItem>() to MonthDayMarks(0, 0),
            listOf(medication) to MonthDayMarks(0, 0),
            listOf(appointment, medication) to MonthDayMarks(1, 0),
            listOf(event) to MonthDayMarks(0, 1),
            listOf(
                appointment,
                appointment.copy(source = PlanningSource.Appointment("b")),
                event,
            ) to MonthDayMarks(2, 1),
        )
    for ((items, expected) in cases) assertEquals(items.toString(), expected, monthDayMarks(items))
  }
}
