// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.event

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * [EventRepository] backed by a fixed list, for tests. By default it returns a few sample events,
 * scheduled in the coming days so the list is never empty. The support group has no website link,
 * so both cases are covered.
 *
 * @param events the events it holds
 * @param now the current time, to leave out past events
 * @param zone the time zone of the events' local times, to compare them with instants
 */
class FakeEventRepository(
    private val events: List<Event> = sampleEvents(LocalDate.now()),
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : EventRepository {

  override fun getUpcomingEvents(): Flow<List<Event>> {
    val from = now()
    return flowOf(
        events.filterNot { it.startDateTime.isBefore(from) }.sortedBy { it.startDateTime }
    )
  }

  override fun observeEvents(from: Instant, until: Instant): Flow<List<Event>> {
    val inRange = events.filter { it.startDateTime.atZone(zone()).toInstant() in from..<until }
    return flowOf(inRange.sortedBy { it.startDateTime })
  }

  override suspend fun getEvent(id: String): Event? = events.find { it.id == id }

  override fun observeEvent(id: String): Flow<EventLookup> =
      flowOf(events.find { it.id == id }?.let(EventLookup::Found) ?: EventLookup.Gone)

  companion object {
    /** A few sample events, in the days following [today]. */
    fun sampleEvents(today: LocalDate): List<Event> {
      fun at(daysFromToday: Long, hour: Int, minute: Int = 0) =
          LocalDateTime.of(today.plusDays(daysFromToday), LocalTime.of(hour, minute))

      return listOf(
          Event(
              id = "gentle-yoga",
              title = "Gentle yoga for patients",
              place = "Wellness center, Building B",
              startDateTime = at(1, 10),
              endDateTime = at(1, 11, 30),
              category = "Wellbeing",
              summary =
                  "A relaxing session adapted to people in treatment. Free, all levels welcome.",
              description =
                  "A relaxing session adapted to people in treatment, led by a certified " +
                      "instructor. Mats are provided. Come in comfortable clothes — all levels " +
                      "welcome.",
              websiteUrl = "https://example.org/events/gentle-yoga",
          ),
          Event(
              id = "nutrition-workshop",
              title = "Nutrition workshop",
              place = "Ligue office, Room 2",
              startDateTime = at(4, 18, 30),
              endDateTime = at(4, 20),
              category = "Nutrition",
              summary = "Simple recipes to keep your energy up during chemotherapy.",
              description =
                  "A dietitian shares simple, gentle recipes to keep your energy up during " +
                      "chemotherapy, and answers your questions about eating when you have " +
                      "little appetite.",
              websiteUrl = "https://example.org/events/nutrition-workshop",
          ),
          Event(
              id = "support-group",
              title = "Patient support group",
              place = "Ligue office, Meeting room",
              startDateTime = at(13, 14),
              endDateTime = at(13, 15, 30),
              category = "Support group",
              summary = "Share your experience with others in a safe and caring space.",
              description =
                  "Share your experience with other patients in a safe and caring space, " +
                      "guided by a psycho-oncology counsellor. No need to speak if you'd " +
                      "rather just listen.",
          ),
          Event(
              id = "pink-october-walk",
              title = "Pink October charity walk",
              place = "Parc des Bastions",
              startDateTime = at(22, 9, 30),
              category = "Fundraising",
              summary = "A 5 km walk to raise awareness and funds for cancer research.",
              description =
                  "A 5 km walk at your own pace to raise awareness and funds for cancer " +
                      "research. Relatives and friends are welcome too.",
              websiteUrl = "https://example.org/events/pink-october-walk",
          ),
      )
    }
  }
}
