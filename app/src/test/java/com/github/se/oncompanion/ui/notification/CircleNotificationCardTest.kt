// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.notification

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.notification.CircleItem
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.common.toCalendarDayInstant
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation.PENDING
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.saveScreenshot
import com.github.se.oncompanion.ui.symptom.label
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [CircleNotificationCard]. */
@RunWith(AndroidJUnit4::class)
class CircleNotificationCardTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun string(id: Int) = context.getString(id)

  private val opened = mutableListOf<String>()

  /**
   * The formats chosen in Settings: a written date and 24-hour times unless a test changes them.
   */
  private var formats = DateTimeFormats(Locale.US, "d MMM uuuu", deviceUses24Hours = true)

  private fun prescription(
      confirmation: PrescriptionConfirmation,
      prescribedBy: String? = "Dr. Martin",
  ): Prescription {
    val day = LocalDate.of(2026, 10, 3)
    return Prescription(
        id = "p1",
        prescribedBy = prescribedBy,
        prescribedOn = day,
        medications =
            listOf("Ondansetron", "Dexamethasone").mapIndexed { i, name ->
              Medication(id = "p1-$i", prescriptionId = "p1", name = name, startDate = day)
            },
        confirmation = confirmation,
    )
  }

  private val notification =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = "p1",
          actorUid = "marc",
          actorFirstName = "Marc",
          createdAt = Instant.EPOCH,
      )

  /** Shows the card of [by]'s notification at [time], about [prescription] as it is now. */
  private fun show(
      prescription: Prescription?,
      time: LocalTime = LocalTime.of(8, 5),
      by: String = "Marc",
  ) {
    compose.setContent {
      OncompanionTheme {
        CompositionLocalProvider(LocalDateTimeFormats provides formats) {
          Column(Modifier.verticalScroll(rememberScrollState())) {
            CircleNotificationCard(
                CircleCard(
                    notification.copy(actorFirstName = by),
                    time,
                    prescription?.let(CircleItem::OfPrescription),
                ),
                { opened += it },
                onClear = {},
            )
          }
        }
      }
    }
  }

  private val link = C.Tag.circleSheetOpen(notification.id)

  /** Shows the card of [by]'s notification of [kind] about [itemId] at [time], about [item]. */
  private fun showItem(
      kind: NotificationKind,
      itemId: String,
      item: CircleItem?,
      time: LocalTime,
      by: String = "Sophie",
  ) {
    compose.setContent {
      OncompanionTheme {
        CompositionLocalProvider(LocalDateTimeFormats provides formats) {
          CircleNotificationCard(
              CircleCard(
                  notification.copy(kind = kind, itemId = itemId, actorFirstName = by),
                  time,
                  item,
              ),
              { opened += it },
              onClear = {},
          )
        }
      }
    }
  }

  private fun linkOf(kind: NotificationKind, itemId: String) =
      C.Tag.circleSheetOpen(CircleNotification.idOf(kind, itemId))

  private val october8At10 =
      LocalDateTime.of(2026, 10, 8, 10, 0).atZone(ZoneId.systemDefault()).toInstant()

  private val yoga =
      Event(
          id = "yoga",
          title = "Gentle yoga for patients",
          place = "Wellness center",
          startDateTime = LocalDateTime.of(2026, 10, 10, 10, 0),
          summary = "Yoga",
          description = "Gentle yoga",
      )

  @Test
  fun aSymptomLoggedForThePatient_saysItsStrength_andTheWholeRowOpensIt() {
    val nausea =
        SymptomEntry(
            id = "sym-1",
            types = listOf(SymptomType.NAUSEA),
            occurredAt = Instant.EPOCH,
            strengths = mapOf(SymptomType.NAUSEA to 3),
        )
    showItem(
        NotificationKind.SYMPTOM_LOGGED,
        "sym-1",
        CircleItem.OfSymptom(nausea),
        LocalTime.of(7, 50),
    )

    compose.onNodeWithText("Sophie · 07:50 · logged for you").assertIsDisplayed()
    // As the Overview says it, with a non-breaking space before the strength
    compose.onNodeWithText("Nausea\u00A03/10").assertIsDisplayed()
    compose
        .onNodeWithTag(linkOf(NotificationKind.SYMPTOM_LOGGED, "sym-1"))
        .assertHeightIsAtLeast(48.dp)
        .performClick()
    assertEquals(listOf(Screen.symptomDetail("sym-1")), opened)
  }

  @Test
  fun anAppointmentAdded_saysWhenAndWhere_andOpensIt() {
    val bloodTest =
        Appointment(
            id = "appt-1",
            title = "Blood test",
            scheduledAt = october8At10,
            type = AppointmentType.CONSULTATION,
            location = "HUG, ground floor",
        )
    showItem(
        NotificationKind.APPOINTMENT_ADDED,
        "appt-1",
        CircleItem.OfAppointment(bloodTest),
        LocalTime.of(18, 30),
    )

    compose.onNodeWithText("Sophie · 18:30 · added").assertIsDisplayed()
    compose.onNodeWithText("Blood test").assertIsDisplayed()
    compose.onNodeWithText("8 Oct 2026 · 10:00 · HUG, ground floor").assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_see_appointment)).assertIsDisplayed()
    compose
        .onNodeWithTag(linkOf(NotificationKind.APPOINTMENT_ADDED, "appt-1"))
        .assertHeightIsAtLeast(48.dp)
        .performClick()
    assertEquals(listOf(Screen.appointmentDetail("appt-1")), opened)
  }

  @Test
  fun theTimesAndTheDay_followTheFormatsChosenInSettings() {
    formats =
        DateTimeFormats(
            Locale.US,
            "d MMM uuuu",
            deviceUses24Hours = true,
            dateChoice = DateFormatPreference.DAY_MONTH_YEAR,
            timeChoice = TimeFormatPreference.TWELVE_HOUR,
        )
    val bloodTest =
        Appointment(
            id = "appt-1",
            title = "Blood test",
            scheduledAt = october8At10,
            type = AppointmentType.CONSULTATION,
            location = "HUG, ground floor",
        )
    showItem(
        NotificationKind.APPOINTMENT_ADDED,
        "appt-1",
        CircleItem.OfAppointment(bloodTest),
        LocalTime.of(18, 30),
    )

    compose.onNodeWithText("Sophie · 6:30 PM · added").assertIsDisplayed()
    compose.onNodeWithText("08/10/2026 · 10:00 AM · HUG, ground floor").assertIsDisplayed()
  }

  @Test
  fun anAppointmentWithoutPlace_saysOnlyWhen() {
    val bloodTest =
        Appointment(
            id = "appt-1",
            title = "Blood test",
            scheduledAt = october8At10,
            type = AppointmentType.CONSULTATION,
            location = " ",
        )
    showItem(
        NotificationKind.APPOINTMENT_ADDED,
        "appt-1",
        CircleItem.OfAppointment(bloodTest),
        LocalTime.of(18, 30),
    )

    compose.onNodeWithText("8 Oct 2026 · 10:00").assertIsDisplayed()
  }

  @Test
  fun anEventConfirmed_saysWhenAndWhere_andOpensItsPage() {
    showItem(
        NotificationKind.EVENT_CONFIRMED,
        "yoga",
        CircleItem.OfEvent(yoga),
        LocalTime.of(9, 40),
        by = "Marc",
    )

    compose.onNodeWithText("Marc · 09:40 · confirmed for you").assertIsDisplayed()
    compose.onNodeWithText("Gentle yoga for patients").assertIsDisplayed()
    compose.onNodeWithText("10 Oct 2026 · 10:00 · Wellness center").assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_see_event)).assertIsDisplayed()
    compose.onNodeWithTag(linkOf(NotificationKind.EVENT_CONFIRMED, "yoga")).performClick()
    assertEquals(listOf(Screen.eventDetail("yoga")), opened)
  }

  private val longNote =
      Note(id = "note-1", text = "Thinking of you today. ".repeat(13).trim(), senderUid = "marc")

  /** A note says who sent it and when, without a verb, then what it says; there is no page. */
  @Test
  fun aNote_saysWhoAndWhen_thenItsText_withNothingToOpen() {
    val note = longNote.copy(text = "Thinking of you today")
    showItem(
        NotificationKind.NOTE_SENT,
        note.id,
        CircleItem.OfNote(note),
        LocalTime.of(9, 12),
        "Marc",
    )

    compose.onNodeWithText("Marc · 09:12").assertIsDisplayed()
    compose.onNodeWithText("Thinking of you today").assertIsDisplayed()
    compose.onNodeWithTag(linkOf(NotificationKind.NOTE_SENT, note.id)).assertDoesNotExist()
  }

  /** At the largest font on a small phone, a note of 300 characters still shows all of it. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
  fun largestFont_onASmallPhone_showsALongNoteWhole() {
    assertTrue(longNote.text.length in 290..Note.MAX_LENGTH)
    compose.setContent {
      OncompanionTheme {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          CircleNotificationCard(
              CircleCard(
                  notification.copy(kind = NotificationKind.NOTE_SENT, itemId = longNote.id),
                  LocalTime.NOON,
                  CircleItem.OfNote(longNote),
              ),
              { opened += it },
              onClear = {},
          )
        }
      }
    }

    val layout = compose.onNodeWithText(longNote.text).textLayout()
    assertTrue(layout.lineCount > 1)
    assertFalse(layout.hasVisualOverflow)
    assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
  }

  @Test
  fun anEventNotOnThePhoneYet_saysItWillShow_andStillOpensItsPage() {
    showItem(
        NotificationKind.EVENT_CONFIRMED,
        "yoga",
        CircleItem.EventPending,
        LocalTime.of(9, 40),
        by = "Marc",
    )

    compose.onNodeWithText("Marc · 09:40 · confirmed for you").assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_event_pending)).assertIsDisplayed()
    // Not "no longer exists": it may well exist
    compose.onNodeWithText(string(R.string.circle_sheet_event_gone)).assertDoesNotExist()
    compose.onNodeWithTag(linkOf(NotificationKind.EVENT_CONFIRMED, "yoga")).performClick()
    assertEquals(listOf(Screen.eventDetail("yoga")), opened)
  }

  /** An appointment of the patient's, called [title], at [at]. */
  private fun appointment(title: String, at: Instant) =
      Appointment(
          id = "appt-1",
          title = title,
          scheduledAt = at,
          type = AppointmentType.CONSULTATION,
      )

  /** The deletion of [kind] by Sam at 18:31, with the [title] and [date] the rules copied. */
  private fun deletion(kind: NotificationKind, title: List<String>, date: Instant) =
      CircleCard(
          notification.copy(
              kind = kind,
              itemId = "gone-${kind.name}",
              actorFirstName = "Sam",
              title = title,
              date = date,
          ),
          LocalTime.of(18, 31),
          null,
      )

  /** Shows [cards] one under the other, scrolling. */
  private fun showCards(cards: List<CircleCard>) {
    compose.setContent {
      OncompanionTheme {
        CompositionLocalProvider(LocalDateTimeFormats provides formats) {
          Column(Modifier.verticalScroll(rememberScrollState())) {
            for (card in cards) CircleNotificationCard(card, { opened += it }, onClear = {})
          }
        }
      }
    }
  }

  /**
   * An edit and a removed registration say what was done and open their item as an addition does
   * (design: M3, "Overview · Patient · Care circle · Changed").
   */
  @Test
  fun anEditOrARemoval_saysWhatWasDone_andOpensItsItem() {
    val nausea =
        SymptomEntry(id = "sym-1", types = listOf(SymptomType.NAUSEA), occurredAt = Instant.EPOCH)
    showCards(
        listOf(
            CircleCard(
                notification.copy(kind = NotificationKind.SYMPTOM_EDITED, itemId = "sym-1"),
                LocalTime.of(18, 30),
                CircleItem.OfSymptom(nausea),
            ),
            CircleCard(
                notification.copy(
                    kind = NotificationKind.REGISTRATION_REMOVED,
                    itemId = "yoga",
                    actorFirstName = "Lou",
                ),
                LocalTime.of(18, 32),
                CircleItem.OfEvent(yoga),
            ),
            CircleCard(
                notification.copy(
                    kind = NotificationKind.PRESCRIPTION_EDITED,
                    actorFirstName = "Ana",
                ),
                LocalTime.of(18, 33),
                CircleItem.OfPrescription(prescription(PrescriptionConfirmation.CONFIRMED)),
            ),
        )
    )

    compose.onNodeWithText("Marc · 18:30 · changed").assertIsDisplayed()
    compose
        .onNodeWithText("Lou · 18:32 · removed your registration")
        .performScrollTo()
        .assertIsDisplayed()
    compose.onNodeWithText("Ana · 18:33 · changed").performScrollTo().assertIsDisplayed()
    compose.onNodeWithTag(linkOf(NotificationKind.SYMPTOM_EDITED, "sym-1")).performClick()
    compose
        .onNodeWithTag(linkOf(NotificationKind.REGISTRATION_REMOVED, "yoga"))
        .performScrollTo()
        .performClick()
    compose
        .onNodeWithTag(linkOf(NotificationKind.PRESCRIPTION_EDITED, "p1"))
        .performScrollTo()
        .performClick()
    assertEquals(
        listOf(
            Screen.symptomDetail("sym-1"),
            Screen.eventDetail("yoga"),
            Screen.prescriptionDetail("p1"),
        ),
        opened,
    )
  }

  /**
   * A deleted item shows the title and date it had, never what the phone may still have, and has
   * nothing to open (design: M3, "Overview · Patient · Care circle · Deleted and removed").
   */
  @Test
  fun aDeletion_showsItsItemsTitleAndDate_withNothingToOpen() {
    val cards =
        listOf(
            deletion(NotificationKind.APPOINTMENT_DELETED, listOf("Blood test"), october8At10),
            deletion(NotificationKind.SYMPTOM_DELETED, listOf("NAUSEA", "FATIGUE"), october8At10),
            deletion(
                NotificationKind.PRESCRIPTION_DELETED,
                listOf("Ondansetron", "Dexamethasone"),
                october8At10,
            ),
        )
    // The phone still has the appointment: the card shows what was deleted all the same
    showCards(
        listOf(
            cards[0].copy(
                item = CircleItem.OfAppointment(appointment("Something else", october8At10))
            )
        ) + cards.drop(1)
    )

    compose.onAllNodesWithText("Sam · 18:31 · deleted").assertCountEquals(3)
    listOf(
            "Blood test" to "8 Oct 2026 · 10:00",
            "Nausea, Fatigue" to "8 Oct 2026 · 10:00",
            // A prescription's day only: it was written on a day, not at a time
            "Ondansetron, Dexamethasone" to "8 Oct 2026",
        )
        .forEachIndexed { i, (title, date) ->
          val id = cards[i].notification.id
          compose.onNodeWithTag(C.Tag.circleSheetDeletedTitle(id)).performScrollTo()
          compose.onNodeWithTag(C.Tag.circleSheetDeletedTitle(id)).assertTextEquals(title)
          compose
              .onNode(
                  hasText(date) and hasAnyAncestor(hasTestTag(C.Tag.circleSheetCard(id))),
                  useUnmergedTree = true,
              )
              .assertExists()
          compose.onNodeWithTag(C.Tag.circleSheetOpen(id)).assertDoesNotExist()
        }
    compose.onNodeWithText("Something else").assertDoesNotExist()
    compose.onNodeWithText(string(R.string.circle_sheet_appointment_gone)).assertDoesNotExist()
    assertTrue(opened.isEmpty())
  }

  /**
   * A deleted symptom names its types as the journal does, "Other" by the name the patient gave it,
   * and leaves out a type this version of the app doesn't know.
   */
  @Test
  fun aDeletedSymptom_namesItsTypes_withOthersName() {
    val cases =
        listOf(
            listOf("NAUSEA", "OTHER", "Hiccups") to "Nausea, Hiccups",
            // A symptom named after a type is still the name the patient gave
            listOf("OTHER", "NAUSEA") to "NAUSEA",
            listOf("PAIN", "SOMETHING_NEW") to string(SymptomType.PAIN.label),
            // "Other" saved without its name, as older entries could be: its name is ""
            listOf("NAUSEA", "OTHER", "") to
                "${string(SymptomType.NAUSEA.label)}, ${string(SymptomType.OTHER.label)}",
            // Tapped first, unnamed: not "Other" named "NAUSEA"
            listOf("OTHER", "NAUSEA", "") to
                "${string(SymptomType.OTHER.label)}, ${string(SymptomType.NAUSEA.label)}",
        )
    showCards(
        cases.map { (title, _) ->
          deletion(NotificationKind.SYMPTOM_DELETED, title, october8At10).let {
            it.copy(notification = it.notification.copy(itemId = title.joinToString("-")))
          }
        }
    )
    cases.forEach { (title, expected) ->
      val id = CircleNotification.idOf(NotificationKind.SYMPTOM_DELETED, title.joinToString("-"))
      compose.onNodeWithTag(C.Tag.circleSheetDeletedTitle(id)).assertTextEquals(expected)
    }
  }

  @Test
  fun aDeletedPrescription_saysTheDayItWasWritten_whereverThePhoneIs() {
    val before = TimeZone.getDefault()
    // Lisbon is an hour behind Zurich, where the day is stored at midnight
    TimeZone.setDefault(TimeZone.getTimeZone("Europe/Lisbon"))
    try {
      val card =
          deletion(
              NotificationKind.PRESCRIPTION_DELETED,
              listOf("Ondansetron"),
              LocalDate.of(2026, 10, 3).toCalendarDayInstant(),
          )
      showCards(listOf(card))
      compose.onNodeWithText("3 Oct 2026").assertIsDisplayed()
    } finally {
      TimeZone.setDefault(before)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
  fun largestFont_onASmallPhone_showsADeletionWhole() {
    val card =
        deletion(
            NotificationKind.PRESCRIPTION_DELETED,
            listOf("Ondansetron", "Dexamethasone", "Metoclopramide"),
            october8At10,
        )
    showCards(listOf(card))
    compose
        .onNodeWithTag(C.Tag.circleSheetDeletedTitle(card.notification.id))
        .performScrollTo()
        .assertIsFullyVisible()
    compose.onNodeWithText("8 Oct 2026").performScrollTo().assertIsFullyVisible()
  }

  @Test
  @Config(qualifiers = "w640dp-h360dp")
  fun inLandscape_aDeletionAndAnEdit_showWhole() {
    val card = deletion(NotificationKind.APPOINTMENT_DELETED, listOf("Blood test"), october8At10)
    val edit =
        CircleCard(
            notification.copy(kind = NotificationKind.APPOINTMENT_EDITED, itemId = "appt-1"),
            LocalTime.of(18, 30),
            CircleItem.OfAppointment(appointment("Blood test", october8At10)),
        )
    showCards(listOf(card, edit))
    compose
        .onNodeWithTag(C.Tag.circleSheetDeletedTitle(card.notification.id))
        .assertIsFullyVisible()
    compose
        .onNodeWithTag(linkOf(NotificationKind.APPOINTMENT_EDITED, "appt-1"))
        .performScrollTo()
        .assertIsFullyVisible()
  }

  /** The cards of the "Changed" and "Deleted and removed" frames, as the screenshots show them. */
  private fun changedAndDeleted(): List<CircleCard> {
    val bloodTest = appointment("Blood test", october8At10)
    val nausea =
        SymptomEntry(
            id = "sym-1",
            types = listOf(SymptomType.NAUSEA),
            strengths = mapOf(SymptomType.NAUSEA to 5),
            occurredAt = october8At10,
        )
    return listOf(
        CircleCard(
            notification.copy(kind = NotificationKind.APPOINTMENT_EDITED, itemId = "appt-1"),
            LocalTime.of(18, 30),
            CircleItem.OfAppointment(bloodTest),
        ),
        CircleCard(
            notification.copy(kind = NotificationKind.SYMPTOM_EDITED, itemId = "sym-1"),
            LocalTime.of(17, 5),
            CircleItem.OfSymptom(nausea),
        ),
        deletion(NotificationKind.SYMPTOM_DELETED, listOf("NAUSEA", "FATIGUE"), october8At10),
        deletion(
            NotificationKind.PRESCRIPTION_DELETED,
            listOf("Ondansetron", "Dexamethasone"),
            october8At10,
        ),
        CircleCard(
            notification.copy(kind = NotificationKind.REGISTRATION_REMOVED, itemId = "yoga"),
            LocalTime.of(9, 40),
            CircleItem.OfEvent(yoga),
        ),
    )
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w390dp-h844dp-xhdpi")
  fun changedAndDeletedCards_areRenderedForTheDocs() {
    var dark by mutableStateOf(false)
    val cards = changedAndDeleted()
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        CompositionLocalProvider(LocalDateTimeFormats provides formats) {
          Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              for (card in cards) CircleNotificationCard(card, {}, onClear = {})
            }
          }
        }
      }
    }
    compose.onNodeWithText("Marc · 09:40 · removed your registration").assertIsDisplayed()
    compose.saveScreenshot("circle-cards-light")
    dark = true
    compose.waitForIdle()
    compose.onNodeWithText("Marc · 09:40 · removed your registration").assertIsDisplayed()
    compose.saveScreenshot("circle-cards-dark")
  }

  @Test
  fun eachGoneItem_saysSo_withNothingToOpen_andANoteStillComingIsOnItsWay() {
    val cases =
        mapOf(
            NotificationKind.SYMPTOM_LOGGED to R.string.symptom_detail_not_found_title,
            NotificationKind.APPOINTMENT_ADDED to R.string.circle_sheet_appointment_gone,
            NotificationKind.EVENT_CONFIRMED to R.string.circle_sheet_event_gone,
            NotificationKind.NOTE_SENT to R.string.circle_sheet_note_gone,
        )
    compose.setContent {
      OncompanionTheme {
        Column {
          for (kind in cases.keys) {
            CircleNotificationCard(
                CircleCard(notification.copy(kind = kind, itemId = "x"), LocalTime.NOON, null),
                { opened += it },
                onClear = {},
            )
          }
          CircleNotificationCard(
              CircleCard(
                  notification.copy(kind = NotificationKind.NOTE_SENT, itemId = "y"),
                  LocalTime.NOON,
                  CircleItem.NotePending,
              ),
              { opened += it },
              onClear = {},
          )
        }
      }
    }

    for ((kind, gone) in cases) {
      compose.onNodeWithText(string(gone)).assertIsDisplayed()
      compose.onNodeWithTag(linkOf(kind, "x")).assertDoesNotExist()
    }
    compose.onNodeWithText(string(R.string.circle_sheet_note_pending)).assertIsDisplayed()
  }

  @Test
  fun aWaitingPrescription_saysWhoAndWhen_andOpensItsReview() {
    show(prescription(PrescriptionConfirmation.PENDING))

    compose.onNodeWithText("M").assertIsDisplayed()
    // The time in the chosen format, here the 24-hour clock
    compose.onNodeWithText("Marc · 08:05 · added").assertIsDisplayed()
    compose.onNodeWithText("Dr. Martin").assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_to_confirm)).assertIsDisplayed()
    compose.onNodeWithText("Ondansetron, Dexamethasone").assertIsDisplayed()
    // A full row, at Android's 48 dp touch target
    compose.onNodeWithTag(link).assertHeightIsAtLeast(48.dp).performClick()
    assertEquals(listOf(Screen.prescriptionEdit("p1")), opened)
  }

  @Test
  fun aConfirmedPrescription_withoutPrescriber_opensItsPage() {
    show(prescription(PrescriptionConfirmation.CONFIRMED, prescribedBy = " "), LocalTime.of(18, 30))

    compose.onNodeWithText("Marc · 18:30 · added").assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_prescription)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.circle_sheet_confirmed)).assertIsDisplayed()
    compose.onNodeWithTag(link).performClick()
    assertEquals(listOf(Screen.prescriptionDetail("p1")), opened)
  }

  @Test
  fun aRejectedPrescription_keepsItsMedications_withNothingToOpen() {
    show(prescription(PrescriptionConfirmation.REJECTED))

    compose.onNodeWithText(string(R.string.circle_sheet_rejected)).assertIsDisplayed()
    compose.onNodeWithText("Ondansetron, Dexamethasone").assertIsDisplayed()
    compose.onNodeWithTag(link).assertDoesNotExist()
  }

  @Test
  fun aGonePrescription_saysWhatItsPageSays_withNothingToOpen() {
    show(null, by = "sophie")

    // The initial is a capital, whatever case the name was typed in, and TalkBack skips it
    compose
        .onNodeWithText("S")
        .assertIsDisplayed()
        .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility))
    compose.onNodeWithText("sophie · 08:05 · added").assertIsDisplayed()
    compose.onNodeWithText(string(R.string.prescription_detail_not_found_title)).assertIsDisplayed()
    compose.onNodeWithTag(link).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onlyAPrescriptionStillWaiting_isOutlinedInDawn() {
    var dawn = Color.Unspecified
    compose.setContent {
      OncompanionTheme {
        dawn = MaterialTheme.colorScheme.secondary
        Column {
          for (confirmation in PrescriptionConfirmation.entries) {
            val item = "p-$confirmation"
            CircleNotificationCard(
                CircleCard(
                    notification.copy(itemId = item),
                    LocalTime.NOON,
                    CircleItem.OfPrescription(prescription(confirmation).copy(id = item)),
                ),
                {},
                onClear = {},
            )
          }
        }
      }
    }

    for (confirmation in PrescriptionConfirmation.entries) {
      val id = CircleNotification.idOf(NotificationKind.PRESCRIPTION_ADDED, "p-$confirmation")
      // Halfway down the card's left edge, on its outline
      val edge = compose.onNodeWithTag(C.Tag.circleSheetCard(id)).colorAt(0.5.dp, 40.dp)
      val outlined = abs(edge.red - dawn.red) + abs(edge.green - dawn.green) < 0.05f
      assertEquals("$confirmation outlined in dawn", confirmation == PENDING, outlined)
    }
  }

  @Test
  // Real text widths: the default graphics mode measures text as almost 0 wide, so nothing would
  // wrap or overflow at 200%
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
  fun largestFont_onASmallPhone_keepsTheStateAndTheLinkWhole() {
    show(prescription(PrescriptionConfirmation.PENDING))

    // The state moves under the prescriber rather than being squeezed onto two lines
    val state =
        compose.onNodeWithText(string(R.string.circle_sheet_to_confirm), useUnmergedTree = true)
    state.performScrollTo()
    state.assertIsFullyVisible()
    assertEquals(1, state.textLayout().lineCount)
    // The link stays whole; CardLinkTest checks its chevron keeps its room
    compose.onNodeWithTag(link).performScrollTo().assertIsFullyVisible()
  }
}
