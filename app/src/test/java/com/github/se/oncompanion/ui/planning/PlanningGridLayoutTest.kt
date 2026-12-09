// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks how the hour grid splits entries into days, places them in lanes and where it opens. */
class PlanningGridLayoutTest {
  private val zone = ZoneId.of("Europe/Zurich")
  private val monday = LocalDate.parse("2026-11-30")
  private val week = (0L..6L).map { monday.plusDays(it) }

  private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant()

  private fun event(id: String, start: String, end: String? = null) =
      PlanningItem(
          PlanningSource.Event(id),
          PlanningTiming.Timed(at(start), end?.let(::at)),
          title = id,
      )

  private val medication =
      PlanningItem(
          PlanningSource.Medication("p", "m"),
          PlanningTiming.DateOnly(monday),
          title = "Ondansetron",
      )

  /** A segment as "day start-end", in minutes. */
  private fun PlanningDaySegment.text() = "$date $startMinute-$endMinute"

  /** A block as "title@lane/lanes start-end", or "+n[titles]@lane/lanes start-end" for "+n". */
  private fun PlanningGridBlock.text(): String {
    val name = if (isMore) "+${items.size}${items.map { it.title }}" else items.single().title
    return "$date $name@$lane/$lanes $startMinute-$endMinute"
  }

  @Test
  fun entriesAreSplitIntoTheDaysTheyCover() {
    val sunday = LocalDate.parse("2026-10-25")
    // item, first day shown, day after the last -> its segments
    val cases =
        listOf(
            Triple(
                event("a", "2026-11-30T10:00", "2026-11-30T11:30"),
                week,
                listOf("2026-11-30 600-690"),
            ),
            // Without an end, it lasts an hour
            Triple(event("a", "2026-11-30T10:00"), week, listOf("2026-11-30 600-660")),
            Triple(
                event("a", "2026-11-30T22:00", "2026-12-01T02:00"),
                week,
                listOf("2026-11-30 1320-1440", "2026-12-01 0-120"),
            ),
            // Ending at midnight leaves nothing on the next day
            Triple(
                event("a", "2026-11-30T22:00", "2026-12-01T00:00"),
                week,
                listOf("2026-11-30 1320-1440"),
            ),
            // Started before the period: only its part inside shows
            Triple(
                event("a", "2026-11-29T20:00", "2026-11-30T09:00"),
                week,
                listOf("2026-11-30 0-540"),
            ),
            // Still going on after the period: cut at its last day
            Triple(
                event("a", "2026-12-06T23:00", "2026-12-08T01:00"),
                week,
                listOf("2026-12-06 1380-1440"),
            ),
            Triple(event("a", "2026-12-08T10:00"), week, emptyList()),
            // 02:30 summer time to 02:15 winter time, after the clocks go back: no negative height
            Triple(
                PlanningItem(
                    PlanningSource.Event("a"),
                    PlanningTiming.Timed(
                        java.time.Instant.parse("2026-10-25T00:30:00Z"),
                        java.time.Instant.parse("2026-10-25T01:15:00Z"),
                    ),
                    title = "a",
                ),
                listOf(sunday),
                listOf("2026-10-25 150-150"),
            ),
            Triple(medication, week, emptyList()),
        )
    for ((item, days, expected) in cases) {
      assertEquals(
          "${item.timing}",
          expected,
          daySegments(item, zone, days.first(), days.last().plusDays(1)).map { it.text() },
      )
    }
  }

  @Test
  fun overlappingEntriesShareTheWidthOrShowMore() {
    data class Case(
        val name: String,
        val items: List<PlanningItem>,
        val maxLanes: Int,
        val expected: List<String>,
        val minMinutes: Int = 0,
    )
    val cases =
        listOf(
            Case(
                "back to back",
                listOf(
                    event("A", "2026-11-30T10:00", "2026-11-30T11:00"),
                    event("B", "2026-11-30T11:00", "2026-11-30T12:00"),
                ),
                2,
                listOf("2026-11-30 A@0/1 600-660", "2026-11-30 B@0/1 660-720"),
            ),
            Case(
                "two overlapping",
                listOf(
                    event("B", "2026-11-30T11:00", "2026-11-30T13:00"),
                    event("A", "2026-11-30T10:00", "2026-11-30T12:00"),
                ),
                2,
                listOf("2026-11-30 A@0/2 600-720", "2026-11-30 B@1/2 660-780"),
            ),
            Case(
                "two overlapping, one lane",
                listOf(
                    event("A", "2026-11-30T10:00", "2026-11-30T12:00"),
                    event("B", "2026-11-30T11:00", "2026-11-30T13:00"),
                ),
                1,
                listOf("2026-11-30 A@0/2 600-720", "2026-11-30 +1[B]@1/2 660-780"),
            ),
            Case(
                "three overlapping, two lanes",
                listOf(
                    event("A", "2026-11-30T10:00", "2026-11-30T13:00"),
                    event("B", "2026-11-30T10:30", "2026-11-30T12:00"),
                    event("C", "2026-11-30T11:00", "2026-11-30T12:30"),
                ),
                2,
                listOf("2026-11-30 A@0/2 600-780", "2026-11-30 +2[B, C]@1/2 630-750"),
            ),
            Case(
                "+n lasts until its longest entry ends",
                listOf(
                    event("A", "2026-11-30T10:00", "2026-11-30T14:00"),
                    event("B", "2026-11-30T10:30", "2026-11-30T13:00"),
                    event("C", "2026-11-30T11:00", "2026-11-30T12:00"),
                ),
                1,
                listOf("2026-11-30 A@0/2 600-840", "2026-11-30 +2[B, C]@1/2 630-780"),
            ),
            Case(
                "the last lane keeps entries away from the crowded moment",
                listOf(
                    event("A", "2026-11-30T09:00", "2026-11-30T17:00"),
                    event("B", "2026-11-30T09:00", "2026-11-30T10:00"),
                    event("C", "2026-11-30T09:30", "2026-11-30T10:30"),
                    event("D", "2026-11-30T15:00", "2026-11-30T16:00"),
                ),
                2,
                listOf(
                    "2026-11-30 A@0/2 540-1020",
                    "2026-11-30 +2[B, C]@1/2 540-630",
                    "2026-11-30 D@1/2 900-960",
                ),
            ),
            Case(
                "each crowded moment gets its own +n",
                listOf(
                    event("A", "2026-11-30T09:00", "2026-11-30T17:00"),
                    event("B", "2026-11-30T09:00", "2026-11-30T10:00"),
                    event("C", "2026-11-30T09:30", "2026-11-30T10:30"),
                    event("D", "2026-11-30T15:00", "2026-11-30T16:00"),
                    event("E", "2026-11-30T15:30", "2026-11-30T16:30"),
                ),
                2,
                listOf(
                    "2026-11-30 A@0/2 540-1020",
                    "2026-11-30 +2[B, C]@1/2 540-630",
                    "2026-11-30 +2[D, E]@1/2 900-990",
                ),
            ),
            Case(
                "a later entry reuses a free lane",
                listOf(
                    event("A", "2026-11-30T10:00", "2026-11-30T12:00"),
                    event("B", "2026-11-30T10:30", "2026-11-30T11:00"),
                    event("C", "2026-11-30T11:30", "2026-11-30T12:00"),
                ),
                2,
                listOf(
                    "2026-11-30 A@0/2 600-720",
                    "2026-11-30 B@1/2 630-660",
                    "2026-11-30 C@1/2 690-720",
                ),
            ),
            Case(
                "short entries overlap once tall enough to read",
                listOf(
                    event("A", "2026-11-30T10:00", "2026-11-30T10:05"),
                    event("B", "2026-11-30T10:10", "2026-11-30T10:20"),
                ),
                2,
                listOf("2026-11-30 A@0/2 600-630", "2026-11-30 B@1/2 610-640"),
                minMinutes = 30,
            ),
            Case(
                "a short entry before midnight grows upward",
                listOf(event("A", "2026-11-30T23:50", "2026-12-01T00:00")),
                2,
                listOf("2026-11-30 A@0/1 1410-1440"),
                minMinutes = 30,
            ),
            Case(
                "crossing midnight, beside an entry of the next day",
                listOf(
                    event("A", "2026-11-30T23:00", "2026-12-01T01:00"),
                    event("B", "2026-12-01T00:30", "2026-12-01T01:30"),
                ),
                2,
                listOf(
                    "2026-11-30 A@0/1 1380-1440",
                    "2026-12-01 A@0/2 0-60",
                    "2026-12-01 B@1/2 30-90",
                ),
            ),
            Case("medications left out", listOf(medication), 2, emptyList()),
        )
    for (case in cases) {
      val byDay = case.items.groupBy { it.timing.dateIn(zone) }
      assertEquals(
          case.name,
          case.expected,
          gridBlocks(byDay, week, zone, case.maxLanes, case.minMinutes)
              .sortedWith(compareBy({ it.date }, { it.startMinute }, { it.lane }))
              .map { it.text() },
      )
    }
    assertEquals(emptyList<PlanningGridBlock>(), gridBlocks(emptyMap(), emptyList(), zone, 2))
  }

  @Test
  fun theWeekShowsFewerEntriesSideBySideWithLargeText() {
    val cases =
        listOf(
            Triple(PlanningView.WEEK, 1f, 2),
            Triple(PlanningView.WEEK, 1.2f, 2),
            Triple(PlanningView.WEEK, 1.3f, 1),
            Triple(PlanningView.WEEK, 2f, 1),
            Triple(PlanningView.LIST, 1f, 1),
        )
    for ((view, fontScale, expected) in cases) {
      assertEquals("$view at $fontScale", expected, maxLanes(view, fontScale))
    }
  }

  @Test
  fun theGridOpensAtNowTheFirstEntryOrEightOClock() {
    val block = { start: Int ->
      PlanningGridBlock(monday, listOf(medication), start, start + 60, 0, 1)
    }
    // blocks, now, minutes on screen -> opening minute
    val cases =
        listOf(
            Triple(Triple(listOf(block(900)), 600, 480), 440, "now a third of the way down"),
            Triple(Triple(emptyList(), 30, 480), 0, "not before midnight"),
            Triple(Triple(emptyList(), 1430, 480), 960, "not past the end of the day"),
            Triple(
                Triple(listOf(block(900), block(600)), null, 480),
                540,
                "an hour before the first",
            ),
            Triple(Triple(listOf(block(30)), null, 480), 0, "first entry just after midnight"),
            Triple(Triple(emptyList(), null, 480), 480, "08:00"),
            Triple(Triple(emptyList(), null, 2000), 0, "the whole day fits"),
        )
    for ((input, expected, name) in cases) {
      val (blocks, now, visible) = input
      assertEquals(name, expected, openingMinute(blocks, now, visible))
    }
  }

  @Test
  fun aTappedBlockOpensTheListOnTheDayItsEntriesStart() {
    val tuesday = monday.plusDays(1)
    val night = event("night", "2026-11-30T22:00", "2026-12-01T02:00")
    val early = event("early", "2026-12-01T01:00", "2026-12-01T03:00")
    fun block(vararg items: PlanningItem) =
        PlanningGridBlock(tuesday, items.toList(), 0, 120, lane = 0, lanes = 1)
    val cases =
        listOf(
            // The part after midnight opens the day the entry starts
            block(night) to PlanningListJump(monday, setOf(night.key)),
            block(early) to PlanningListJump(tuesday, setOf(early.key)),
            // A "+n" opens its own day when one of its entries starts on it
            block(night, early) to PlanningListJump(tuesday, setOf(early.key)),
        )
    for ((block, expected) in cases) assertEquals(expected, listJump(block, zone))
  }

  @Test
  fun theNowPillHidesOnlyTheHourLabelItCovers() {
    val hours = (2 until 24 step 2).toList()
    // (now, minutes the pill covers) to the hour hidden
    val cases =
        listOf(
            (14 * 60 + 20 to 25) to 14,
            (14 * 60 + 40 to 25) to null,
            (13 * 60 + 50 to 25) to 14,
            (0 to 25) to null,
            (23 * 60 + 59 to 25) to null,
            (22 * 60 + 30 to 45) to 22,
        )
    for ((input, expected) in cases) {
      assertEquals("$input", expected, coveredHour(hours, input.first, input.second))
    }
  }
}
