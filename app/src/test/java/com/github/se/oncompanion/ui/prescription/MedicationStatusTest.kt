// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests of [statusOn], [isRunning] and [isCompletedOn]. */
class MedicationStatusTest {

  /** Tuesday 29 September 2026. */
  private val start = LocalDate.of(2026, 9, 29)

  private fun medication(durationDays: Int?, startDate: LocalDate = start) =
      Medication(
          id = "m",
          prescriptionId = "p",
          name = "Ondansetron 8 mg",
          startDate = startDate,
          durationDays = durationDays,
      )

  @Test
  fun fiveDays_areActiveFromTheStartToTheFifthDay_untilThatDay() {
    // 29 and 30 September, 1, 2 and 3 October
    val fiveDays = medication(durationDays = 5)
    val lastDay = LocalDate.of(2026, 10, 3)
    assertEquals(MedicationStatus.Active(until = lastDay), fiveDays.statusOn(start))
    assertEquals(MedicationStatus.Active(until = lastDay), fiveDays.statusOn(lastDay))
  }

  @Test
  fun theDayAfterTheLastOne_isCompleted_onTheLastDay() {
    val fiveDays = medication(durationDays = 5)
    val lastDay = LocalDate.of(2026, 10, 3)
    assertEquals(MedicationStatus.Completed(on = lastDay), fiveDays.statusOn(lastDay.plusDays(1)))
  }

  @Test
  fun oneDay_isActiveOnlyOnItsStartDay() {
    val oneDay = medication(durationDays = 1)
    assertEquals(MedicationStatus.Active(until = start), oneDay.statusOn(start))
    assertEquals(MedicationStatus.Completed(on = start), oneDay.statusOn(start.plusDays(1)))
  }

  @Test
  fun withoutDuration_isOngoingOnceStarted_andNeverCompleted() {
    val noEnd = medication(durationDays = null)
    assertEquals(MedicationStatus.Ongoing, noEnd.statusOn(start))
    assertEquals(MedicationStatus.Ongoing, noEnd.statusOn(start.plusYears(5)))
  }

  @Test
  fun beforeItsStart_isUpcoming_withOrWithoutDuration() {
    val dayBefore = start.minusDays(1)
    assertEquals(MedicationStatus.Upcoming(starts = start), medication(5).statusOn(dayBefore))
    assertEquals(MedicationStatus.Upcoming(starts = start), medication(null).statusOn(dayBefore))
  }

  @Test
  fun prescription_isCompletedOnlyWhenEveryMedicationIs() {
    val done = medication(durationDays = 1)
    val going = medication(durationDays = 5)
    fun of(vararg medications: Medication) =
        Prescription(id = "p", prescribedOn = start, medications = medications.toList())
    val dayAfter = start.plusDays(1)

    assertTrue(of(done).isCompletedOn(dayAfter))
    assertFalse(of(done, going).isCompletedOn(dayAfter))
    assertFalse(of(done, medication(durationDays = null)).isCompletedOn(dayAfter))
    // Not started yet: still to come, so not completed
    assertFalse(of(medication(1, startDate = dayAfter.plusDays(1))).isCompletedOn(dayAfter))
  }

  @Test
  fun onlyActiveAndOngoing_areRunning() {
    assertTrue(MedicationStatus.Active(until = start).isRunning)
    assertTrue(MedicationStatus.Ongoing.isRunning)
    assertFalse(MedicationStatus.Upcoming(starts = start).isRunning)
    assertFalse(MedicationStatus.Completed(on = start).isRunning)
  }
}
