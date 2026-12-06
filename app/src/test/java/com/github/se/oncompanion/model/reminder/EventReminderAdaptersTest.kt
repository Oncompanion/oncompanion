// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.session.SessionAccess
import java.time.LocalDateTime
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Text and installation stay at the Android boundary and reuse the durable receipt adapter. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventReminderAdaptersTest {
  @After
  fun after() {
    EventReminderPlansProvider.reset()
    SessionAccess.reopen()
  }

  @Test
  fun recordedTextIncludesOptionalPlace_butNoDescriptionOrWebsite() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val text = AndroidEventReminderText(context)
    for (place in listOf("Community room", "", "  ")) {
      val event =
          Event(
              "yoga",
              "Workshop",
              place,
              LocalDateTime.of(2030, 1, 1, 14, 0),
              summary = "Private summary",
              description = "Full description",
              websiteUrl = "https://example.org",
          )
      val result = text.format(event)
      assertEquals("Workshop", result.title)
      assertTrue(result.text.contains("2030"))
      assertFalse(result.text.contains("description"))
      assertFalse(result.text.contains("example.org"))
      if (place.isNotBlank()) assertTrue(result.text.contains(place))
      else assertFalse(result.text.contains(" · "))
    }
  }

  @Test
  fun providerInstallsOnce_andPreservesInjection() {
    SessionAccess.reopen()
    val context = ApplicationProvider.getApplicationContext<Application>()
    EventReminderPlansProvider.reset()
    try {
      EventReminderPlansProvider.repository
      fail("installation required")
    } catch (_: IllegalStateException) {}
    EventReminderPlansProvider.install(context)
    val installed = EventReminderPlansProvider.repository
    EventReminderPlansProvider.install(context)
    assertSame(installed, EventReminderPlansProvider.repository)
    val fake = FakeAppointmentReminderPlans()
    EventReminderPlansProvider.repository = fake
    EventReminderPlansProvider.install(context)
    assertSame(fake, EventReminderPlansProvider.repository)
  }
}
