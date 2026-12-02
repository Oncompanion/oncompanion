// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.symptom

import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests of [GenerateAppointmentSummary] and the summary it computes. */
class GenerateAppointmentSummaryTest {

  private val zurich = ZoneId.of("Europe/Zurich")

  /** Saturday 7 November 2026, 09:00 in Zurich. */
  private val now = at("2026-11-07T09:00")
  private val today = LocalDate.of(2026, 11, 7)

  private fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zurich).toInstant()

  private fun appointment(
      id: String,
      local: String,
      type: AppointmentType = AppointmentType.CONSULTATION,
  ) = Appointment(id = id, title = id, scheduledAt = at(local), type = type)

  private fun entry(
      id: String,
      local: String,
      vararg types: SymptomType = arrayOf(SymptomType.FATIGUE),
      strengths: Map<SymptomType, Int> = emptyMap(),
      intensity: Int? = null,
      otherName: String? = null,
  ) =
      SymptomEntry(
          id = id,
          types = types.toList(),
          occurredAt = at(local),
          strengths = strengths,
          intensity = intensity,
          otherName = otherName,
      )

  private fun summary(
      symptoms: List<SymptomEntry> = emptyList(),
      appointments: List<Appointment> = emptyList(),
      appointmentId: String? = null,
      period: SummaryPeriod = SummaryPeriod.SinceLastAppointment,
  ) = summaryOf(symptoms, appointments, appointmentId, period, now, zurich)

  private fun SymptomSummary.ids() = entries.map { it.id }

  // ----- The period -----

  @Test
  fun sinceLastAppointment_startsAtThePreviousAppointmentOfAnyType_andRunsToTheEndOfToday() {
    for (type in AppointmentType.entries) {
      val blood = appointment("blood", "2026-10-12T10:00", type)
      val symptoms =
          listOf(
              entry("before", "2026-10-12T09:59"),
              entry("at", "2026-10-12T10:00"),
              entry("since", "2026-11-06T20:00"),
          )

      val summary = summary(symptoms, listOf(appointment("older", "2026-09-01T10:00"), blood))

      val range = summary.range
      assertEquals(type.name, SummaryPeriod.SinceLastAppointment, range.period)
      assertEquals(type.name, blood, range.previousAppointment)
      assertEquals(LocalDate.of(2026, 10, 12), range.firstDay)
      assertEquals(today, range.lastDay)
      assertEquals(at("2026-11-08T00:00"), range.until)
      assertFalse(range.isLimited)
      assertEquals(type.name, listOf("at", "since"), summary.ids())
    }
  }

  @Test
  fun forAFutureAppointment_theSummaryStartsAtTheLastPastAppointment_andRunsToTheEndOfToday() {
    val checkUp = appointment("check-up", "2026-11-20T09:30")
    val upcoming = appointment("upcoming", "2026-11-10T14:00")
    val blood = appointment("blood", "2026-10-12T10:00")

    val summary =
        summary(appointments = listOf(blood, upcoming, checkUp), appointmentId = "check-up")

    assertEquals(checkUp, summary.appointment)
    assertEquals(blood, summary.range.previousAppointment)
    assertEquals(today, summary.range.lastDay)
    assertEquals(at("2026-11-08T00:00"), summary.range.until)
  }

  @Test
  fun forAPastAppointment_theSummaryEndsAtThatAppointment() {
    val checkUp = appointment("check-up", "2026-11-02T09:30")
    val blood = appointment("blood", "2026-10-12T10:00")
    val symptoms =
        listOf(
            entry("between", "2026-10-20T08:00"),
            entry("during", "2026-11-02T09:30"),
            entry("after", "2026-11-03T08:00"),
        )

    val summary =
        summary(
            symptoms,
            listOf(blood, checkUp, appointment("later", "2026-11-05T10:00")),
            "check-up",
        )

    assertEquals(blood, summary.range.previousAppointment)
    assertEquals(at("2026-11-02T09:30"), summary.range.until)
    assertEquals(LocalDate.of(2026, 11, 2), summary.range.lastDay)
    assertEquals(listOf("between"), summary.ids())
  }

  @Test
  fun withoutAPreviousAppointment_theSummaryCoversTheLast30Days_andOffersNoSinceLastChoice() {
    val firstOne = appointment("first", "2026-11-20T09:30")

    val summary =
        summary(
            symptoms =
                listOf(
                    entry("too old", "2026-10-08T23:59"),
                    entry("first day", "2026-10-09T00:00"),
                ),
            appointments = listOf(firstOne),
            appointmentId = "first",
        )

    assertEquals(SummaryPeriod.LastThirtyDays, summary.range.period)
    assertEquals(LocalDate.of(2026, 10, 9), summary.range.firstDay)
    assertNull(summary.range.previousAppointment)
    assertEquals(listOf("first day"), summary.ids())
    assertEquals(
        listOf(SummaryPeriod.LastSevenDays, SummaryPeriod.LastThirtyDays),
        summary.choices.map { it.period },
    )
  }

  @Test
  fun forAPastFirstAppointment_theSummaryCoversThe30DaysUpToThatAppointment() {
    val firstOne = appointment("first", "2026-11-02T09:30")
    val symptoms =
        listOf(
            entry("too old", "2026-10-03T23:59"),
            entry("first day", "2026-10-04T00:00"),
            entry("before", "2026-11-02T09:29"),
            entry("during", "2026-11-02T09:30"),
            entry("after", "2026-11-05T08:00"),
        )

    val summary = summary(symptoms, listOf(firstOne), "first")

    assertEquals(SummaryPeriod.LastThirtyDays, summary.range.period)
    assertNull(summary.range.previousAppointment)
    assertEquals(LocalDate.of(2026, 10, 4), summary.range.firstDay)
    assertEquals(LocalDate.of(2026, 11, 2), summary.range.lastDay)
    assertEquals(at("2026-11-02T09:30"), summary.range.until)
    assertEquals(listOf("first day", "before"), summary.ids())
    assertEquals(30, summary.days.size)
    // The choices the sheet offers stay the last days up to today
    assertEquals(listOf(today, today), summary.choices.map { it.lastDay })
  }

  @Test
  fun aPeriodEndingToday_keepsTodaysEntriesAheadOfTheClock_butNotTomorrows() {
    // Monday 23:58 on the viewer's phone: entries from a phone 1 and 3 minutes ahead are dated
    // Monday 23:59 and Tuesday 00:01
    val lateMonday = at("2026-11-09T23:58")
    val monday = LocalDate.of(2026, 11, 9)
    val symptoms =
        listOf(
            entry("monday", "2026-11-09T23:00"),
            entry("ahead", "2026-11-09T23:59"),
            entry("tuesday", "2026-11-10T00:01"),
        )
    val blood = appointment("blood", "2026-10-12T10:00")
    val cases =
        listOf(
            listOf(blood) to SummaryPeriod.SinceLastAppointment,
            emptyList<Appointment>() to SummaryPeriod.SinceLastAppointment,
            listOf(blood) to SummaryPeriod.LastSevenDays,
            listOf(blood) to SummaryPeriod.LastThirtyDays,
        )

    for ((appointments, period) in cases) {
      val summary = summaryOf(symptoms, appointments, null, period, lateMonday, zurich)

      val case = "$period, ${appointments.size} appointment(s)"
      assertEquals(case, listOf("monday", "ahead"), summary.ids())
      assertEquals(case, listOf(2), summary.symptoms.map { it.count })
      assertEquals(case, monday, summary.days.last().date)
      // Both of Monday's entries are on its bar, the last of the chart
      assertEquals(case, listOf(monday), summary.days.filter { it.hasEntries }.map { it.date })
    }
  }

  @Test
  fun aDeletedAppointment_givesTheSummarySinceTheLastAppointmentBeforeNow() {
    val blood = appointment("blood", "2026-10-12T10:00")

    val summary = summary(appointments = listOf(blood), appointmentId = "deleted")

    assertNull(summary.appointment)
    assertEquals(blood, summary.range.previousAppointment)
  }

  @Test
  fun eachChoice_coversItsDays_fromMidnight_inThePhonesTimeZone() {
    val symptoms =
        listOf(
            entry("31 days ago", "2026-10-08T23:59"),
            entry("30 days ago", "2026-10-09T00:00"),
            entry("7 days ago", "2026-10-31T23:59"),
            entry("6 days ago", "2026-11-01T00:00"),
            entry("this morning", "2026-11-07T08:00"),
        )
    val cases =
        listOf(
            SummaryPeriod.LastSevenDays to
                Triple(LocalDate.of(2026, 11, 1), today, listOf("6 days ago", "this morning")),
            SummaryPeriod.LastThirtyDays to
                Triple(
                    LocalDate.of(2026, 10, 9),
                    today,
                    listOf("30 days ago", "7 days ago", "6 days ago", "this morning"),
                ),
            SummaryPeriod.Dates(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 1)) to
                Triple(
                    LocalDate.of(2026, 10, 31),
                    LocalDate.of(2026, 11, 1),
                    listOf("7 days ago", "6 days ago"),
                ),
            // Today at most, and one day when both are the same
            SummaryPeriod.Dates(today, today.plusDays(3)) to
                Triple(today, today, listOf("this morning")),
        )

    for ((period, expected) in cases) {
      val summary = summary(symptoms, period = period)

      val (firstDay, lastDay, ids) = expected
      assertEquals(period, summary.range.period)
      assertEquals("$period", firstDay, summary.range.firstDay)
      assertEquals("$period", lastDay, summary.range.lastDay)
      assertEquals("$period", ids, summary.ids())
      assertFalse("$period", summary.range.isLimited)
    }
  }

  @Test
  fun choices_giveTheDaysOfEachPeriodTheSheetOffers() {
    val blood = appointment("blood", "2026-10-12T10:00")

    val choices = summary(appointments = listOf(blood)).choices

    assertEquals(
        listOf(
            SummaryPeriod.SinceLastAppointment to LocalDate.of(2026, 10, 12),
            SummaryPeriod.LastSevenDays to LocalDate.of(2026, 11, 1),
            SummaryPeriod.LastThirtyDays to LocalDate.of(2026, 10, 9),
        ),
        choices.map { it.period to it.firstDay },
    )
    assertEquals(blood, choices.first().previousAppointment)
  }

  @Test
  fun aPeriodCoversAtMost90Days_itsLastOnes() {
    val longAgo = appointment("long ago", "2026-05-01T10:00")
    val cases =
        listOf(
            summary(appointments = listOf(longAgo)),
            summary(period = SummaryPeriod.Dates(LocalDate.of(2026, 1, 1), today)),
        )

    for (summary in cases) {
      assertTrue(summary.range.isLimited)
      assertEquals(LocalDate.of(2026, 8, 10), summary.range.firstDay)
      assertEquals(at("2026-08-10T00:00"), summary.range.from)
      assertEquals(90, summary.days.size)
    }
  }

  // ----- What it shows -----

  @Test
  fun eachSymptom_isCountedOncePerEntryThatNamesIt_mostOftenFirst() {
    val symptoms =
        listOf(
            entry("1", "2026-11-01T08:00", SymptomType.FATIGUE, SymptomType.NAUSEA),
            entry("2", "2026-11-02T08:00", SymptomType.FATIGUE),
            entry("3", "2026-11-04T08:00", SymptomType.FATIGUE, SymptomType.HEADACHE),
        )

    val summary = summary(symptoms, period = SummaryPeriod.LastSevenDays)

    assertEquals(3, summary.entries.size)
    assertEquals(
        listOf(SymptomType.FATIGUE to 3, SymptomType.HEADACHE to 1, SymptomType.NAUSEA to 1),
        summary.symptoms.map { it.type to it.count },
    )
    val fatigue = summary.symptoms.first()
    assertEquals(LocalDate.of(2026, 11, 1), fatigue.firstDay)
    assertEquals(LocalDate.of(2026, 11, 4), fatigue.lastDay)
  }

  @Test
  fun symptomsLoggedAsOften_areOrderedByTheMostRecentlyLogged() {
    val symptoms =
        listOf(
            entry("1", "2026-11-01T08:00", SymptomType.PAIN),
            entry("2", "2026-11-03T08:00", SymptomType.FEVER),
            entry("3", "2026-11-02T08:00", SymptomType.NAUSEA),
        )

    val summary = summary(symptoms, period = SummaryPeriod.LastSevenDays)

    assertEquals(
        listOf(SymptomType.FEVER, SymptomType.NAUSEA, SymptomType.PAIN),
        summary.symptoms.map { it.type },
    )
  }

  @Test
  fun strengths_giveTheHighestAndTheLatestGiven_orNoneWhenNoneWasGiven() {
    val symptoms =
        listOf(
            entry("1", "2026-11-01T08:00", strengths = mapOf(SymptomType.FATIGUE to 8)),
            entry("2", "2026-11-02T08:00", strengths = mapOf(SymptomType.FATIGUE to 5)),
            // No strength: the latest one given stays the latest
            entry("3", "2026-11-03T08:00"),
            entry("4", "2026-11-04T08:00", SymptomType.SLEEP_PROBLEMS),
        )

    val summary = summary(symptoms, period = SummaryPeriod.LastSevenDays)

    val byType = summary.symptoms.associateBy { it.type }
    assertEquals(
        SummaryStrengths(highest = 8, latest = 5),
        byType.getValue(SymptomType.FATIGUE).strengths,
    )
    assertNull(byType.getValue(SymptomType.SLEEP_PROBLEMS).strengths)
  }

  @Test
  fun anOlderEntrysSingleIntensity_isTheStrengthOfEachOfItsSymptoms() {
    val symptoms =
        listOf(entry("old", "2026-11-01T08:00", SymptomType.FEVER, SymptomType.PAIN, intensity = 6))

    val summary = summary(symptoms, period = SummaryPeriod.LastSevenDays)

    assertEquals(
        listOf(SummaryStrengths(6, 6), SummaryStrengths(6, 6)),
        summary.symptoms.map { it.strengths },
    )
  }

  @Test
  fun eachOtherName_isItsOwnSymptom_howeverItWasTyped() {
    val symptoms =
        listOf(
            entry("1", "2026-11-01T08:00", SymptomType.OTHER, otherName = "Hiccups"),
            entry("2", "2026-11-02T08:00", SymptomType.OTHER, otherName = "  hiccups "),
            entry("3", "2026-11-03T08:00", SymptomType.OTHER, otherName = "Cramps"),
            // Saved before "Other" could be named
            entry("4", "2026-11-04T08:00", SymptomType.OTHER),
        )

    val summary = summary(symptoms, period = SummaryPeriod.LastSevenDays)

    assertEquals(
        listOf("Hiccups" to 2, null to 1, "Cramps" to 1),
        summary.symptoms.map { it.otherName to it.count },
    )
  }

  @Test
  fun anotherSymptom_ignoresTheEntrysOtherName() {
    val symptoms =
        listOf(
            entry("1", "2026-11-01T08:00", SymptomType.FATIGUE, SymptomType.OTHER, otherName = "A"),
            entry("2", "2026-11-02T08:00", SymptomType.FATIGUE, SymptomType.OTHER, otherName = "B"),
        )

    val summary = summary(symptoms, period = SummaryPeriod.LastSevenDays)

    val fatigue = summary.symptoms.single { it.type == SymptomType.FATIGUE }
    assertEquals(2, fatigue.count)
    assertNull(fatigue.otherName)
  }

  @Test
  fun entries_areOldestFirst_andKeepWhoAddedThem() {
    val byCaregiver =
        entry("sam", "2026-11-03T08:00").copy(addedBy = "sam-uid", addedByName = "Sam")
    val symptoms =
        listOf(
            entry("later", "2026-11-04T08:00"),
            byCaregiver,
            entry("b", "2026-11-02T08:00"),
            entry("a", "2026-11-02T08:00"),
        )

    val summary = summary(symptoms, period = SummaryPeriod.LastSevenDays)

    assertEquals(listOf("a", "b", "sam", "later"), summary.ids())
    assertEquals("Sam", summary.entries[2].addedByName)
  }

  @Test
  fun eachDay_hasItsStrongestStrength_aDayLoggedWithoutOne_andEmptyDays() {
    val symptoms =
        listOf(
            // Two days, either side of midnight in Zurich
            entry("late", "2026-11-03T23:30", strengths = mapOf(SymptomType.FATIGUE to 3)),
            entry(
                "early",
                "2026-11-04T00:30",
                SymptomType.FATIGUE,
                SymptomType.NAUSEA,
                strengths = mapOf(SymptomType.FATIGUE to 2, SymptomType.NAUSEA to 7),
            ),
            entry("old", "2026-11-04T12:00", intensity = 4),
            entry("no strength", "2026-11-05T12:00"),
        )

    val summary = summary(symptoms, period = SummaryPeriod.LastSevenDays)

    assertEquals(
        listOf(
            SummaryDay(LocalDate.of(2026, 11, 1), null, false),
            SummaryDay(LocalDate.of(2026, 11, 2), null, false),
            SummaryDay(LocalDate.of(2026, 11, 3), 3, true),
            SummaryDay(LocalDate.of(2026, 11, 4), 7, true),
            SummaryDay(LocalDate.of(2026, 11, 5), null, true),
            SummaryDay(LocalDate.of(2026, 11, 6), null, false),
            SummaryDay(today, null, false),
        ),
        summary.days,
    )
  }

  // ----- The use case -----

  @Test
  fun useCase_summarizesTheCachedData_andFollowsThePeriodAndNewSymptoms() = runTest {
    val symptoms = FakeSymptomRepository(clock = { now })
    val appointments = FakeAppointmentRepository()
    symptoms.seed("alice", entry("week", "2026-11-05T08:00"), entry("month", "2026-10-20T08:00"))
    appointments.seed("alice", appointment("blood", "2026-10-12T10:00"))
    val period = MutableStateFlow<SummaryPeriod>(SummaryPeriod.SinceLastAppointment)
    val generate = GenerateAppointmentSummary(symptoms, appointments, Clock.fixed(now, zurich))

    val summaries = mutableListOf<SymptomSummary>()
    val collecting = launch { generate("alice", null, period).take(3).toList(summaries) }
    runCurrent()
    period.value = SummaryPeriod.LastSevenDays
    runCurrent()
    symptoms.seed("alice", entry("today", "2026-11-07T08:00"))
    collecting.join()

    assertEquals(
        listOf(listOf("month", "week"), listOf("week"), listOf("week", "today")),
        summaries.map { it.ids() },
    )
  }

  @Test
  fun useCase_followsTheAppointmentsThatSetItsPeriod() = runTest {
    val symptoms = FakeSymptomRepository(clock = { now })
    val appointments = FakeAppointmentRepository()
    symptoms.seed(
        "alice",
        entry("october", "2026-10-20T08:00"),
        entry("november", "2026-11-03T08:00"),
        entry("today", "2026-11-07T08:00"),
    )
    val checkUp = appointment("check-up", "2026-11-20T09:30")
    appointments.seed("alice", appointment("blood", "2026-10-12T10:00"), checkUp)
    val generate = GenerateAppointmentSummary(symptoms, appointments, Clock.fixed(now, zurich))

    val summaries = mutableListOf<SymptomSummary>()
    val period = MutableStateFlow<SummaryPeriod>(SummaryPeriod.SinceLastAppointment)
    val collecting = launch { generate("alice", "check-up", period).take(4).toList(summaries) }
    runCurrent()
    // A newer appointment starts the period later
    val scanId = appointments.addAppointment("alice", appointment("scan", "2026-11-01T10:00"))
    runCurrent()
    // The check-up moved into the past now ends it
    appointments.updateAppointment("alice", checkUp.copy(scheduledAt = at("2026-11-05T09:30")))
    runCurrent()
    // Without the scan, it starts at the blood test again
    appointments.deleteAppointment("alice", scanId)
    collecting.join()

    assertEquals(
        listOf(
            listOf("october", "november", "today"),
            listOf("november", "today"),
            listOf("november"),
            listOf("october", "november"),
        ),
        summaries.map { it.ids() },
    )
    assertEquals(
        listOf("blood", "scan", "scan", "blood"),
        summaries.map { it.range.previousAppointment?.title },
    )
    assertEquals(at("2026-11-05T09:30"), summaries.last().range.until)
  }

  @Test
  fun useCase_readsTheOwnersData() = runTest {
    val symptoms = FakeSymptomRepository(clock = { now })
    symptoms.seed("bob", entry("bob's", "2026-11-05T08:00"))
    val generate =
        GenerateAppointmentSummary(symptoms, FakeAppointmentRepository(), Clock.fixed(now, zurich))

    val summary = generate("alice", null, MutableStateFlow(SummaryPeriod.LastSevenDays)).first()

    assertTrue(summary.entries.isEmpty())
  }
}
