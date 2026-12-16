// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.EventRegistration
import com.github.se.oncompanion.model.event.FakeEventRegistrationRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoTextIsClipped
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextInside
import com.github.se.oncompanion.ui.assertTextStyle
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.carecircle.label
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.showNavigationBar
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.PrimaryLight
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.StoneDockLight
import com.github.se.oncompanion.ui.yOf
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [EventDetailScreen]. */
@RunWith(AndroidJUnit4::class)
class EventDetailScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val yoga =
      Event(
          id = "yoga",
          title = "Gentle yoga for patients",
          place = "Wellness center, Building B",
          startDateTime = LocalDateTime.of(2026, 10, 3, 10, 0),
          endDateTime = LocalDateTime.of(2026, 10, 3, 11, 30),
          category = "Wellbeing",
          summary = "Short summary for the list.",
          description = "A relaxing session adapted to people in treatment.",
          websiteUrl = "https://organizer.ch/yoga",
      )

  /** [yoga] loaded, with [registration] and nothing else open. */
  private fun loaded(
      registration: RegistrationStatus,
      event: Event = yoga,
      isConfirmingRemoval: Boolean = false,
  ) =
      EventDetailUiState(
          event = event,
          isLoading = false,
          registration = registration,
          isConfirmingRemoval = isConfirmingRemoval,
      )

  /** Records the links the screen opens, or fails like a phone without a browser. */
  private class RecordingUriHandler(private val canOpen: Boolean = true) : UriHandler {
    val opened = mutableListOf<String>()

    override fun openUri(uri: String) {
      if (!canOpen) throw IllegalArgumentException("Can't open $uri.")
      opened += uri
    }
  }

  private fun setContent(
      uiState: EventDetailUiState,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
      onConfirmRegistration: () -> Unit = {},
      onRequestRemoval: () -> Unit = {},
      onCancelRemoval: () -> Unit = {},
      onRemoveRegistration: () -> Unit = {},
      uriHandler: UriHandler = RecordingUriHandler(),
      caregiverOf: String? = null,
  ) {
    composeTestRule.setContent {
      CompositionLocalProvider(LocalUriHandler provides uriHandler) {
        EventDetailContent(
            uiState = uiState,
            onBack = onBack,
            onRetry = onRetry,
            onConfirmRegistration = onConfirmRegistration,
            onRequestRemoval = onRequestRemoval,
            onCancelRemoval = onCancelRemoval,
            onRemoveRegistration = onRemoveRegistration,
            caregiverOf = caregiverOf,
        )
      }
    }
  }

  private fun assertTagged(text: String, tag: String) {
    composeTestRule.onNodeWithTag(tag).assertTextEquals(text)
  }

  @Test
  fun loadedEvent_showsCategoryTitleDateTimePlaceAndDescription() {
    setContent(EventDetailUiState(event = yoga, isLoading = false))

    composeTestRule.onNodeWithTag(C.Tag.event_detail_category).assertTextEquals("WELLBEING")
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_event_title)
        .assertTextEquals("Gentle yoga for patients")
    composeTestRule.assertTextInside(
        "Oct 3, 2026 · 10:00\u00A0AM – 11:30\u00A0AM",
        C.Tag.event_detail_date_time,
    )
    composeTestRule.assertTextInside(
        context.getString(R.string.event_detail_date_time),
        C.Tag.event_detail_date_time,
    )
    composeTestRule.assertTextInside("Wellness center, Building B", C.Tag.event_detail_location)
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_description)
        .assertTextEquals("A relaxing session adapted to people in treatment.")
  }

  @Test
  fun eventWithoutEndOrCategory_showsOnlyTheStart() {
    setContent(
        EventDetailUiState(
            event = yoga.copy(endDateTime = null, category = null),
            isLoading = false,
        )
    )

    composeTestRule.assertTextInside("Oct 3, 2026 · 10:00\u00A0AM", C.Tag.event_detail_date_time)
    composeTestRule.onNodeWithTag(C.Tag.event_detail_category).assertDoesNotExist()
  }

  @Test
  fun eventEndingAnotherDayShowsBothDatesInTheChosenFormat() {
    val formats =
        DateTimeFormats(
            Locale.US,
            "MMM d, y",
            true,
            DateFormatPreference.YEAR_MONTH_DAY,
            TimeFormatPreference.TWELVE_HOUR,
        )
    composeTestRule.setContent {
      CompositionLocalProvider(LocalDateTimeFormats provides formats) {
        EventDetailContent(
            uiState =
                EventDetailUiState(
                    event = yoga.copy(endDateTime = LocalDateTime.of(2026, 10, 4, 12, 0)),
                    isLoading = false,
                ),
            onBack = {},
            onRetry = {},
            onConfirmRegistration = {},
            onRequestRemoval = {},
            onCancelRemoval = {},
            onRemoveRegistration = {},
        )
      }
    }

    composeTestRule.assertTextInside(
        "2026-10-03 · 10:00\u00A0AM – 2026-10-04 · 12:00\u00A0PM",
        C.Tag.event_detail_date_time,
    )
  }

  @Test
  fun loadingState_showsTheIndicator() {
    setContent(EventDetailUiState())
    composeTestRule.onNodeWithTag(C.Tag.event_detail_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_event_title).assertDoesNotExist()
  }

  @Test
  fun notFoundState_showsAMessage() {
    setContent(EventDetailUiState(isLoading = false))
    composeTestRule.onNodeWithTag(C.Tag.event_detail_not_found).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(R.string.event_detail_not_found),
        C.Tag.event_detail_not_found,
    )
  }

  @Test
  fun errorState_retryCallsBack() {
    var retries = 0
    setContent(EventDetailUiState(isLoading = false, hasError = true), onRetry = { retries++ })

    composeTestRule.onNodeWithTag(C.Tag.event_detail_error).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_retry).performClick()

    composeTestRule.runOnIdle { assertEquals(1, retries) }
  }

  @Test
  fun backArrow_callsBack() {
    var backs = 0
    setContent(EventDetailUiState(event = yoga, isLoading = false), onBack = { backs++ })

    composeTestRule.onNodeWithTag(C.Tag.event_detail_back).performClick()

    composeTestRule.runOnIdle { assertEquals(1, backs) }
  }

  @Test
  fun notFoundState_explainsAndGoesBack() {
    var backs = 0
    setContent(EventDetailUiState(isLoading = false), onBack = { backs++ })

    composeTestRule.assertTextInside(
        context.getString(R.string.event_detail_not_found_hint),
        C.Tag.event_detail_not_found,
    )
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_go_back)
        .assertTextEquals(context.getString(R.string.event_detail_go_back))
        .performClick()

    composeTestRule.runOnIdle { assertEquals(1, backs) }
  }

  @Test
  fun canConfirm_offersTheWebsiteAndConfirming_withTheNote() {
    var confirms = 0
    setContent(
        loaded(RegistrationStatus.CAN_CONFIRM),
        onConfirmRegistration = { confirms++ },
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertIsDisplayed()
    assertTagged(
        context.getString(R.string.event_detail_registration_note),
        C.Tag.event_detail_registration_note,
    )
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_confirmed).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertIsEnabled().performClick()

    composeTestRule.runOnIdle { assertEquals(1, confirms) }
  }

  @Test
  fun visitingTheWebsite_opensTheOrganizersLink_withoutConfirming() {
    val uriHandler = RecordingUriHandler()
    var confirms = 0
    setContent(
        loaded(RegistrationStatus.CAN_CONFIRM),
        onConfirmRegistration = { confirms++ },
        uriHandler = uriHandler,
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf("https://organizer.ch/yoga"), uriHandler.opened)
      assertEquals(0, confirms)
    }
  }

  @Test
  fun eventWithoutWebsite_offersOnlyConfirming() {
    setContent(loaded(RegistrationStatus.CAN_CONFIRM, event = yoga.copy(websiteUrl = null)))

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertIsEnabled()
  }

  @Test
  fun eventWithAnInvalidWebsite_hidesTheWebsiteButton() {
    setContent(loaded(RegistrationStatus.CAN_CONFIRM, event = yoga.copy(websiteUrl = "organizer")))

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertDoesNotExist()
  }

  @Test
  fun websiteThatCantOpen_saysSo_andThatConfirmingStillWorks() {
    setContent(
        loaded(RegistrationStatus.CAN_CONFIRM),
        uriHandler = RecordingUriHandler(canOpen = false),
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).performClick()

    composeTestRule
        .onNode(hasText(context.getString(R.string.event_detail_website_error_can_confirm)))
        .assertIsDisplayed()
  }

  @Test
  fun websiteThatCantOpen_forACaregiverAllowedToConfirm_pointsToTheirButton() {
    setContent(
        loaded(RegistrationStatus.CAN_CONFIRM).copy(caregiverCanConfirm = true),
        uriHandler = RecordingUriHandler(canOpen = false),
        caregiverOf = "Anne",
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).performClick()

    composeTestRule
        .onNode(
            hasText(
                context.getString(R.string.event_detail_website_error_can_confirm_caregiver, "Anne")
            )
        )
        .assertIsDisplayed()
  }

  @Test
  fun websiteThatCantOpen_forAReadOnlyCaregiver_doesntOfferConfirming() {
    setContent(
        loaded(RegistrationStatus.CAN_CONFIRM),
        uriHandler = RecordingUriHandler(canOpen = false),
        caregiverOf = "Anne",
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).performClick()

    composeTestRule
        .onNode(hasText(context.getString(R.string.event_detail_website_error)))
        .assertIsDisplayed()
  }

  @Test
  fun websiteThatCantOpen_onceConfirmed_doesntOfferConfirming() {
    setContent(
        loaded(RegistrationStatus.CONFIRMED),
        uriHandler = RecordingUriHandler(canOpen = false),
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).performClick()

    composeTestRule
        .onNode(hasText(context.getString(R.string.event_detail_website_error)))
        .assertIsDisplayed()
  }

  @Test
  fun confirmed_showsTheBanner_andOffersRemoval() {
    var removals = 0
    setContent(loaded(RegistrationStatus.CONFIRMED), onRequestRemoval = { removals++ })

    composeTestRule.assertTextInside(
        context.getString(R.string.event_detail_registration_confirmed),
        C.Tag.event_detail_registration_confirmed,
    )
    composeTestRule.assertTextInside(
        "Added to your Planning",
        C.Tag.event_detail_registration_confirmed,
    )
    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_dialog).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove).performClick()

    composeTestRule.runOnIdle { assertEquals(1, removals) }
  }

  @Test
  fun removalDialog_explainsIt_andRemoves() {
    var removals = 0
    var cancels = 0
    setContent(
        loaded(RegistrationStatus.CONFIRMED, isConfirmingRemoval = true),
        onRemoveRegistration = { removals++ },
        onCancelRemoval = { cancels++ },
    )

    composeTestRule.assertTextInside(
        context.getString(R.string.event_detail_remove_message),
        C.Tag.event_detail_remove_dialog,
    )
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_confirm).performClick()

    composeTestRule.runOnIdle {
      assertEquals(1, removals)
      assertEquals(0, cancels)
    }
  }

  @Test
  fun removalDialog_cancelOnlyCancels() {
    var removals = 0
    var cancels = 0
    setContent(
        loaded(RegistrationStatus.CONFIRMED, isConfirmingRemoval = true),
        onRemoveRegistration = { removals++ },
        onCancelRemoval = { cancels++ },
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_cancel).performClick()

    composeTestRule.runOnIdle {
      assertEquals(0, removals)
      assertEquals(1, cancels)
    }
  }

  @Test
  fun startedEvent_disablesConfirming_andSaysWhy() {
    setContent(loaded(RegistrationStatus.CLOSED))

    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertIsNotEnabled()
    assertTagged(
        context.getString(R.string.event_detail_registration_closed),
        C.Tag.event_detail_registration_closed,
    )
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_note).assertDoesNotExist()
  }

  @Test
  fun startedEventWithoutWebsite_disablesConfirming() {
    setContent(loaded(RegistrationStatus.CLOSED, event = yoga.copy(websiteUrl = null)))

    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertIsNotEnabled()
  }

  @Test
  fun registrationError_keepsTheEvent_andRetries() {
    var retries = 0
    setContent(loaded(RegistrationStatus.ERROR), onRetry = { retries++ })

    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_event_title)
        .assertTextEquals("Gentle yoga for patients")
    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertIsDisplayed()
    assertTagged(
        context.getString(R.string.event_detail_registration_error),
        C.Tag.event_detail_registration_error,
    )
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_retry).performClick()

    composeTestRule.runOnIdle { assertEquals(1, retries) }
  }

  @Test
  fun registrationLoading_showsOnlyTheWebsite() {
    setContent(loaded(RegistrationStatus.LOADING))

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_error).assertDoesNotExist()
  }

  @Test
  fun screen_showingAConfirmationForThePatient_marksItsNewsSeen() {
    val registrations = FakeEventRegistrationRepository()
    registrations.confirm("alice", "yoga", EventRegistration("sam", "Sam"))
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val zone = ZoneId.of("Europe/Zurich")
    val clock = Clock.fixed(yoga.startDateTime.minusDays(1).atZone(zone).toInstant(), zone)
    val notifications = FakeNotificationRepository { clock.instant() }
    notifications.deliver(
        "alice",
        CircleNotification(
            kind = NotificationKind.EVENT_CONFIRMED,
            itemId = "yoga",
            actorUid = "sam",
            actorFirstName = "Sam",
            createdAt = clock.instant().minusSeconds(60),
        ),
    )
    val viewModel =
        EventDetailViewModel(
            "yoga",
            FakeEventRepository(listOf(yoga)),
            registrations,
            auth,
            clock,
            notifications = notifications,
        )
    composeTestRule.setContent {
      EventDetailScreen(eventId = "yoga", onBack = {}, viewModel = viewModel)
    }

    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_confirmed).assertIsDisplayed()
    composeTestRule.waitUntil { notifications.notificationsOf("alice").single().seen }
  }

  @Test
  fun screen_confirmsAndRemovesTheRegistration() {
    val registrations = FakeEventRegistrationRepository()
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val zone = ZoneId.of("Europe/Zurich")
    // The day before the event
    val clock = Clock.fixed(yoga.startDateTime.minusDays(1).atZone(zone).toInstant(), zone)
    val viewModel =
        EventDetailViewModel("yoga", FakeEventRepository(listOf(yoga)), registrations, auth, clock)
    composeTestRule.setContent {
      EventDetailScreen(eventId = "yoga", onBack = {}, viewModel = viewModel)
    }

    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_event_title)
        .assertTextEquals("Gentle yoga for patients")
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).performClick()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_confirmed).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(setOf("yoga"), registrations.registeredEventIds("alice"))
    }

    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove).performClick()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_confirm).performClick()

    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertIsEnabled()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_dialog).assertDoesNotExist()
    composeTestRule.runOnIdle { assertTrue(registrations.registeredEventIds("alice").isEmpty()) }
  }

  @Test
  fun screen_comingBackAfterTheStart_closesTheRegistration() {
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val zone = ZoneId.of("Europe/Zurich")
    var now = yoga.startDateTime.minusMinutes(5)
    val clock =
        object : Clock() {
          override fun getZone(): ZoneId = zone

          override fun withZone(zone: ZoneId?): Clock = this

          override fun instant() = now.atZone(zone).toInstant()
        }
    val viewModel =
        EventDetailViewModel(
            "yoga",
            FakeEventRepository(listOf(yoga)),
            FakeEventRegistrationRepository(),
            auth,
            clock,
        )
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)

    // The event starts before the screen is shown (resumed) again
    now = yoga.startDateTime.plusMinutes(5)
    composeTestRule.setContent {
      EventDetailScreen(eventId = "yoga", onBack = {}, viewModel = viewModel)
    }

    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_closed).assertIsDisplayed()
  }

  @Test
  fun caregiver_keepsTheWebsite_butCantConfirm() {
    setContent(loaded(RegistrationStatus.CAN_CONFIRM), caregiverOf = "Anne")
    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_note).assertDoesNotExist()
  }

  @Test
  fun caregiver_seesItsInThePatientsPlanning_butCantRemoveIt() {
    setContent(loaded(RegistrationStatus.CONFIRMED), caregiverOf = "Anne")

    composeTestRule.assertTextInside(
        "Added to Anne's Planning",
        C.Tag.event_detail_registration_confirmed,
    )
    composeTestRule
        .onNode(hasText(context.getString(R.string.event_detail_registration_confirmed_supporting)))
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove).assertDoesNotExist()
  }

  @Test
  fun caregiverWithRemovalPermission_confirmsRemovalForTheNamedPatient() {
    val permissions = setOf(CarePermission.EVENTS)
    val patient =
        FollowedPatient(
            CarePermission.EVENTS,
            canAdd = permissions,
            canEditAndDelete = permissions,
        )
    val registrations = FakeEventRegistrationRepository()
    registrations.confirm("patient", "yoga")
    val zone = ZoneId.of("Europe/Zurich")
    val clock = Clock.fixed(yoga.startDateTime.minusDays(1).atZone(zone).toInstant(), zone)
    val viewModel =
        EventDetailViewModel(
            "yoga",
            FakeEventRepository(listOf(yoga)),
            registrations,
            patient.auth,
            clock,
            patientUid = "patient",
            resolveSection = patient.sectionAccess,
            careCircleRepository = patient.circle,
            profileRepository = patient.profiles,
        )
    composeTestRule.setContent {
      EventDetailScreen(eventId = "yoga", onBack = {}, viewModel = viewModel, caregiverOf = "Anne")
    }

    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove).performClick()
    composeTestRule
        .onNodeWithText(context.getString(R.string.event_detail_remove_title_caregiver, "Anne"))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.event_detail_remove_message_caregiver))
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_cancel).performClick()
    composeTestRule.runOnIdle {
      assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))
    }

    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove).performClick()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_confirm).performClick()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_confirmed).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertTrue(registrations.registeredEventIds("patient").isEmpty())
      // Firestore emits the restored confirmation if it rejects a queued removal.
      registrations.confirm("patient", "yoga")
    }
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_confirmed).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove).assertIsEnabled()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun caregiverRemovalDialog_actionsAreVisibleWithLargeTextInLandscape() {
    setContent(
        loaded(RegistrationStatus.CONFIRMED)
            .copy(caregiverCanRemove = true, isConfirmingRemoval = true),
        caregiverOf = "Anne",
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_confirm).assertIsFullyVisible()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_cancel).assertIsFullyVisible()
  }

  @Test
  fun caregiver_eventsNotShared_saysSo_insteadOfTheRegistration() {
    setContent(loaded(RegistrationStatus.NOT_SHARED), caregiverOf = "Anne")

    composeTestRule.onNodeWithTag(C.Tag.event_detail_event_title).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(
            R.string.not_shared_title,
            "Anne",
            context.getString(CarePermission.EVENTS.label),
        ),
        C.Tag.not_shared,
    )
    for (tag in
        listOf(
            C.Tag.event_detail_registration_confirmed,
            C.Tag.event_detail_confirm,
            C.Tag.event_detail_registration_error,
        )) {
      composeTestRule.onNodeWithTag(tag).assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_eventsNotShared_isFullyVisibleInLandscape() {
    setContent(loaded(RegistrationStatus.NOT_SHARED), caregiverOf = "Anne")
    composeTestRule.onNodeWithTag(C.Tag.not_shared).performScrollTo().assertIsFullyVisible()
  }

  @Test
  fun caregiver_noAccessAnymore_showsTheEventAndNothingAboutTheRegistration() {
    setContent(loaded(RegistrationStatus.HIDDEN), caregiverOf = "Anne")

    composeTestRule.onNodeWithTag(C.Tag.not_shared).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_event_title).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertIsDisplayed()
    for (tag in
        listOf(
            C.Tag.event_detail_registration_confirmed,
            C.Tag.event_detail_confirm,
            C.Tag.event_detail_remove,
            C.Tag.event_detail_registration_error,
        )) {
      composeTestRule.onNodeWithTag(tag).assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_patientConfirmed_isFullyVisibleInLandscape() {
    setContent(loaded(RegistrationStatus.CONFIRMED), caregiverOf = "Anne")
    composeTestRule.onNodeWithTag(C.Tag.event_detail_registration_confirmed).assertIsFullyVisible()
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_visit_website)
        .performScrollTo()
        .assertIsFullyVisible()
  }

  // ---- a caregiver the patient lets confirm events ----

  @Test
  fun caregiverAllowedToConfirm_confirmsForThePatient_andSaysItsOnlyTheirRecord() {
    var confirms = 0
    setContent(
        loaded(RegistrationStatus.CAN_CONFIRM).copy(caregiverCanConfirm = true),
        onConfirmRegistration = { confirms++ },
        caregiverOf = "Anne",
    )

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_confirm)
        .assertTextEquals(context.getString(R.string.event_detail_registered_caregiver, "Anne"))
    assertTagged(
        context.getString(R.string.event_detail_registration_note_caregiver, "Anne"),
        C.Tag.event_detail_registration_note,
    )
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).performClick()
    composeTestRule.runOnIdle { assertEquals(1, confirms) }
  }

  @Test
  fun confirmedByACaregiver_saysWho_andOnlyThePatientCanRemoveIt() {
    val confirmed =
        loaded(RegistrationStatus.CONFIRMED).copy(caregiverCanConfirm = true, addedByName = "Sam")
    var caregiverOf by mutableStateOf<String?>("Anne")
    composeTestRule.setContent {
      EventDetailContent(confirmed, {}, {}, {}, {}, {}, {}, caregiverOf = caregiverOf)
    }

    // The caregiver who confirmed it, then the patient
    for (viewer in listOf("Anne", null)) {
      caregiverOf = viewer
      composeTestRule.assertTextInside(
          context.getString(R.string.symptom_added_by, "Sam"),
          C.Tag.event_detail_registration_confirmed,
      )
      composeTestRule.onNode(hasText("Added to", substring = true)).assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertDoesNotExist()
      val remove = composeTestRule.onNodeWithTag(C.Tag.event_detail_remove)
      if (viewer == null) remove.assertExists() else remove.assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiverAllowedToConfirm_isFullyVisibleInLandscape() {
    setContent(
        loaded(RegistrationStatus.CAN_CONFIRM).copy(caregiverCanConfirm = true),
        caregiverOf = "Anne",
    )
    for (tag in listOf(C.Tag.event_detail_confirm, C.Tag.event_detail_registration_note)) {
      composeTestRule.onNodeWithTag(tag).performScrollTo().assertIsFullyVisible()
    }
  }

  // ---- what each button does, and the note read before confirming ----

  /** The website button first when there is one, then the note, then the confirm button. */
  private fun assertNoteIsAboveConfirm(note: String, hasWebsite: Boolean) {
    if (hasWebsite) {
      assertTrue(composeTestRule.yOf(C.Tag.event_detail_visit_website) < composeTestRule.yOf(note))
    }
    assertTrue(composeTestRule.yOf(note) < composeTestRule.yOf(C.Tag.event_detail_confirm))
  }

  @Test
  fun buttonsSayWhatTheyDo_withTheNoteAboveConfirming() {
    var caregiverOf by mutableStateOf<String?>(null)
    var uiState by mutableStateOf(loaded(RegistrationStatus.CAN_CONFIRM))
    composeTestRule.setContent {
      OncompanionTheme {
        EventDetailContent(uiState, {}, {}, {}, {}, {}, {}, caregiverOf = caregiverOf)
      }
    }
    val notes =
        mapOf(
            RegistrationStatus.CAN_CONFIRM to C.Tag.event_detail_registration_note,
            RegistrationStatus.CLOSED to C.Tag.event_detail_registration_closed,
        )

    for ((viewer, confirm) in
        listOf(
            null to "I've signed up · Add to Planning",
            "Alex" to "Alex signed up · Add to Planning",
        )) {
      for (event in listOf(yoga, yoga.copy(websiteUrl = null))) {
        for ((status, note) in notes) {
          caregiverOf = viewer
          uiState = loaded(status, event).copy(caregiverCanConfirm = true)

          assertTagged(confirm, C.Tag.event_detail_confirm)
          val hasWebsite = event.websiteUrl != null
          assertNoteIsAboveConfirm(note, hasWebsite)
        }
      }
    }
  }

  @Test
  fun websiteButton_invitesToSignUp_onlyWhileTheUserCanConfirm() {
    var caregiverOf by mutableStateOf<String?>(null)
    var uiState by mutableStateOf(loaded(RegistrationStatus.LOADING))
    composeTestRule.setContent {
      OncompanionTheme {
        EventDetailContent(uiState, {}, {}, {}, {}, {}, {}, caregiverOf = caregiverOf)
      }
    }

    // The patient, a caregiver allowed to confirm, and one who can only look
    for ((viewer, canConfirm) in listOf(null to false, "Alex" to true, "Alex" to false)) {
      for (status in RegistrationStatus.entries) {
        caregiverOf = viewer
        uiState = loaded(status).copy(caregiverCanConfirm = canConfirm)

        val offersConfirming =
            status == RegistrationStatus.CAN_CONFIRM && (viewer == null || canConfirm)
        composeTestRule
            .onNodeWithTag(C.Tag.event_detail_visit_website)
            .assertTextEquals(
                if (offersConfirming) "Sign up on the website" else "Visit event website"
            )
      }
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun websiteButton_keepsItsPlace_whenTheRegistrationLoads() {
    var status by mutableStateOf(RegistrationStatus.LOADING)
    composeTestRule.setContent {
      OncompanionTheme { EventDetailContent(loaded(status), {}, {}, {}, {}, {}, {}) }
    }
    val website = composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website)
    val loading = website.getUnclippedBoundsInRoot()

    status = RegistrationStatus.CAN_CONFIRM

    website.assertTextEquals("Sign up on the website")
    assertEquals(loading, website.getUnclippedBoundsInRoot())
  }

  @Test
  fun theNote_isBodyText_alsoOnceTheEventStarted() {
    var status by mutableStateOf(RegistrationStatus.CAN_CONFIRM)
    var style = TextStyle.Default
    var color = Color.Unspecified
    composeTestRule.setContent {
      OncompanionTheme {
        style = MaterialTheme.typography.bodyMedium
        color = MaterialTheme.colorScheme.onSurfaceVariant
        EventDetailContent(loaded(status), {}, {}, {}, {}, {}, {})
      }
    }

    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_registration_note)
        .assertTextStyle(style, color)
    status = RegistrationStatus.CLOSED
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_registration_closed)
        .assertTextStyle(style, color)
  }

  /**
   * The labels of the confirm button, the patient's then a caregiver's, each quoted in its error.
   */
  private fun assertConfirmLabels(patient: String, caregiver: String) {
    assertEquals(patient, context.getString(R.string.event_detail_registered))
    assertEquals(caregiver, context.getString(R.string.event_detail_registered_caregiver, "Alex"))
    val errors =
        mapOf(
            patient to context.getString(R.string.event_detail_website_error_can_confirm),
            caregiver to
                context.getString(
                    R.string.event_detail_website_error_can_confirm_caregiver,
                    "Alex",
                ),
        )
    for ((label, error) in errors) assertTrue("$label in: $error", label in error)
  }

  @Test
  fun websiteErrors_quoteTheConfirmButton() =
      assertConfirmLabels("I've signed up · Add to Planning", "Alex signed up · Add to Planning")

  @Test
  @Config(qualifiers = "fr")
  fun websiteErrors_quoteTheConfirmButton_inFrench() =
      assertConfirmLabels(
          "Inscription faite · Ajouter au Planning",
          "Inscription de Alex faite · Ajouter au Planning",
      )

  /** Every viewer, with and without a website: each action and the note scroll fully into view. */
  private fun assertActionsFit() {
    var caregiverOf by mutableStateOf<String?>(null)
    var uiState by mutableStateOf(loaded(RegistrationStatus.CAN_CONFIRM))
    composeTestRule.setContent {
      OncompanionTheme {
        EventDetailContent(uiState, {}, {}, {}, {}, {}, {}, caregiverOf = caregiverOf)
      }
    }
    for (viewer in listOf(null, "Alex")) {
      for (event in listOf(yoga, yoga.copy(websiteUrl = null))) {
        caregiverOf = viewer
        uiState = loaded(RegistrationStatus.CAN_CONFIRM, event).copy(caregiverCanConfirm = true)

        val actions =
            listOf(C.Tag.event_detail_registration_note, C.Tag.event_detail_confirm) +
                listOfNotNull(C.Tag.event_detail_visit_website.takeIf { event.websiteUrl != null })
        for (tag in actions) {
          composeTestRule.onNodeWithTag(tag).performScrollTo().assertIsFullyVisible()
        }
        assertNoteIsAboveConfirm(C.Tag.event_detail_registration_note, event.websiteUrl != null)
        composeTestRule.assertNoTextIsClipped(except = setOf(barTitle))
      }
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun actionsFit_inLandscape() = assertActionsFit()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE, fontScale = 2f)
  fun actionsFit_withLargeText() = assertActionsFit()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun actionsFit_withLargeTextInLandscape() = assertActionsFit()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-$PHONE", fontScale = 2f)
  fun actionsFit_withLargeFrenchText() = assertActionsFit()

  // ---- the header ----

  /** The shared top bar keeps its title on one line: in French at 200 %, "…" ends it. */
  private val barTitle
    get() = context.getString(R.string.event_detail_title)

  @Test
  fun header_saysTheFullDay() {
    setContent(loaded(RegistrationStatus.CAN_CONFIRM))
    assertTagged("Saturday, October 3, 2026", C.Tag.event_detail_date)
  }

  @Test
  @Config(qualifiers = "fr")
  fun header_saysTheFullDay_inFrench() {
    setContent(loaded(RegistrationStatus.CAN_CONFIRM))
    assertTagged("Samedi 3 octobre 2026", C.Tag.event_detail_date)
  }

  /** Shows a state and a viewer the test changes as it goes. */
  private inner class Page(status: RegistrationStatus) {
    var caregiverOf by mutableStateOf<String?>(null)
    var uiState by mutableStateOf(loaded(status))

    init {
      composeTestRule.setContent {
        CompositionLocalProvider(LocalUriHandler provides RecordingUriHandler(canOpen = false)) {
          OncompanionTheme {
            EventDetailContent(uiState, {}, {}, {}, {}, {}, {}, caregiverOf = caregiverOf)
          }
        }
      }
    }
  }

  @Test
  fun theChip_saysConfirmedOrStarted_toThePatientAndACaregiver() {
    val page = Page(RegistrationStatus.LOADING)
    for (viewer in listOf(null, "Alex")) {
      page.caregiverOf = viewer
      for (status in RegistrationStatus.entries) {
        page.uiState = loaded(status)
        val chips =
            mapOf(
                C.Tag.event_detail_registration_confirmed to RegistrationStatus.CONFIRMED,
                C.Tag.event_detail_started to RegistrationStatus.CLOSED,
            )
        for ((tag, shownFor) in chips) {
          val chip = composeTestRule.onNodeWithTag(tag)
          if (status == shownFor) chip.assertIsDisplayed() else chip.assertDoesNotExist()
        }
      }
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun theStartedChip_standsOutFromThePage_dayAndNight() {
    var isDark by mutableStateOf(false)
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = isDark) {
        EventDetailContent(loaded(RegistrationStatus.CLOSED), {}, {}, {}, {}, {}, {})
      }
    }
    for (dark in listOf(false, true)) {
      isDark = dark
      composeTestRule.waitForIdle()
      // Behind the chip's text, then beside the day above it
      val chip = composeTestRule.onNodeWithTag(C.Tag.event_detail_started).colorAt(0.dp, 1.dp)
      val page = composeTestRule.onNodeWithTag(C.Tag.event_detail_date).colorAt(0.dp, 1.dp)
      val difference = listOf(chip.red - page.red, chip.green - page.green, chip.blue - page.blue)
      assertTrue("dark: $dark, $chip on $page", difference.all { it > 0.03f })
    }
  }

  // ---- the dock ----

  private val longEvent = yoga.copy(description = "Mats are provided. ".repeat(200))

  private fun dock() = composeTestRule.onNodeWithTag(C.Tag.event_detail_dock)

  private fun rootHeight() = composeTestRule.onRoot().getUnclippedBoundsInRoot().bottom

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun theActions_stayAtTheBottom_whileALongDescriptionScrolls() {
    val page = Page(RegistrationStatus.CAN_CONFIRM)
    page.uiState = loaded(RegistrationStatus.CAN_CONFIRM, longEvent)

    for (scrolled in listOf(false, true)) {
      if (scrolled) {
        composeTestRule.onNodeWithTag(C.Tag.event_detail_screen).performTouchInput { swipeUp() }
      }
      assertEquals(rootHeight(), dock().getUnclippedBoundsInRoot().bottom)
      for (tag in
          listOf(
              C.Tag.event_detail_visit_website,
              C.Tag.event_detail_registration_note,
              C.Tag.event_detail_confirm,
          )) {
        composeTestRule.onNodeWithTag(tag).assertIsFullyVisible()
      }
    }
  }

  /** The actions come after the whole event and scroll with it, so the event keeps the window. */
  private fun assertActionsScrollWithTheEvent() {
    Page(RegistrationStatus.CAN_CONFIRM).uiState = loaded(RegistrationStatus.CAN_CONFIRM, longEvent)

    dock().assertIsNotDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).performScrollTo()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun heldSideways_theActionsScrollWithTheEvent() = assertActionsScrollWithTheEvent()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE, fontScale = 2f)
  fun withLargeText_theActionsScrollWithTheEvent() = assertActionsScrollWithTheEvent()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun theWebsiteError_showsAboveTheActions() {
    Page(RegistrationStatus.CAN_CONFIRM)

    composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).performClick()

    val error = context.getString(R.string.event_detail_website_error_can_confirm)
    val message = composeTestRule.onNodeWithText(error)
    message.assertIsFullyVisible()
    val dockTop = dock().getUnclippedBoundsInRoot().top
    assertTrue(message.getUnclippedBoundsInRoot().bottom <= dockTop)
  }

  /** The last action stays above a system navigation bar of 48 dp. */
  private fun assertActionsAreAboveTheNavigationBar() {
    Page(RegistrationStatus.CAN_CONFIRM)
    val bar = with(composeTestRule.density) { 48.dp.roundToPx() }
    composeTestRule.showNavigationBar(Insets.of(0, 0, 0, bar))

    val confirm = composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm)
    // Held sideways, they are at the end of the page
    composeTestRule.onNodeWithTag(C.Tag.event_detail_screen).performTouchInput { swipeUp() }
    assertTrue(confirm.getUnclippedBoundsInRoot().bottom <= rootHeight() - 48.dp)
    assertEquals(rootHeight(), dock().getUnclippedBoundsInRoot().bottom)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun theActions_areAboveTheNavigationBar() = assertActionsAreAboveTheNavigationBar()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun heldSideways_theActionsAreAboveTheNavigationBar() = assertActionsAreAboveTheNavigationBar()

  /** With system bars on both sides, the actions clear them once: as wide as the event's card. */
  private fun assertActionsAreAsWideAsTheEvent() {
    Page(RegistrationStatus.CAN_CONFIRM)
    val (left, right) = with(composeTestRule.density) { 48.dp.roundToPx() to 24.dp.roundToPx() }
    composeTestRule.showNavigationBar(Insets.of(left, 0, right, 0))

    val confirm =
        composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).getUnclippedBoundsInRoot()
    val rootWidth = composeTestRule.onRoot().getUnclippedBoundsInRoot().right
    assertEquals(48.dp + Spacing.lg, confirm.left)
    assertEquals(rootWidth - 24.dp - Spacing.lg, confirm.right)
    val title = composeTestRule.onNodeWithTag(C.Tag.event_detail_event_title)
    assertEquals(confirm.left, title.getUnclippedBoundsInRoot().left)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun theActions_clearTheSideBarsOnce() = assertActionsAreAsWideAsTheEvent()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun heldSideways_theActionsClearTheSideBarsOnce() = assertActionsAreAsWideAsTheEvent()

  @Test
  fun withNothingToOffer_thereIsNoDock() {
    val page = Page(RegistrationStatus.LOADING)
    val noWebsite = yoga.copy(websiteUrl = null)
    // A caregiver who can only look, then the patient while the registration loads
    page.caregiverOf = "Alex"
    for (status in RegistrationStatus.entries) {
      page.uiState = loaded(status, noWebsite)
      dock().assertDoesNotExist()
    }
    page.caregiverOf = null
    page.uiState = loaded(RegistrationStatus.LOADING, noWebsite)
    dock().assertDoesNotExist()
    page.uiState = loaded(RegistrationStatus.CAN_CONFIRM, noWebsite)
    dock().assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun websiteButton_keepsItsPlace_alsoForACaregiverWhoCanConfirm() {
    val page = Page(RegistrationStatus.LOADING)
    page.caregiverOf = "Alex"
    val website = composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website)
    val loading = website.getUnclippedBoundsInRoot()

    page.uiState = loaded(RegistrationStatus.CAN_CONFIRM).copy(caregiverCanConfirm = true)

    assertEquals(loading, website.getUnclippedBoundsInRoot())
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun websiteButton_isTheMainAction_untilConfirmedOrStarted() {
    val page = Page(RegistrationStatus.LOADING)
    for (status in RegistrationStatus.entries) {
      page.uiState = loaded(status)
      val isDone = status == RegistrationStatus.CONFIRMED || status == RegistrationStatus.CLOSED
      assertSameColor(
          "$status",
          if (isDone) StoneDockLight else PrimaryLight,
          composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website).colorAt(28.dp, 28.dp),
      )
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun whileLoading_theHiddenConfirmButtonTakesNoKeyboardFocus() {
    lateinit var inputMode: InputModeManager
    composeTestRule.setContent {
      inputMode = LocalInputModeManager.current
      EventDetailContent(loaded(RegistrationStatus.LOADING), {}, {}, {}, {}, {}, {})
    }
    composeTestRule.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
    val website = composeTestRule.onNodeWithTag(C.Tag.event_detail_visit_website)
    website.requestFocus().assertIsFocused()

    website.performKeyInput { pressKey(Key.Tab) }

    // The hidden button has no semantics: with the focus on it, nothing would say it's focused
    composeTestRule.onNode(isFocused()).assertExists()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun theTimes_areNeverSplitOverTwoLines() {
    setContent(loaded(RegistrationStatus.CAN_CONFIRM))

    val layouts = mutableListOf<TextLayoutResult>()
    composeTestRule
        .onNodeWithText("11:30", substring = true, useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    val text = layout.layoutInput.text.text
    val lines =
        (0 until layout.lineCount).map {
          text.substring(layout.getLineStart(it), layout.getLineEnd(it)).trim()
        }
    assertEquals(listOf("Oct 3, 2026 · 10:00\u00A0AM –", "11:30\u00A0AM"), lines)
  }

  // ---- the other states, whole ----

  private fun assertStatesWithoutAnEventFit() {
    val page = Page(RegistrationStatus.LOADING)
    for ((state, action) in
        mapOf(
            EventDetailUiState(isLoading = false) to C.Tag.event_detail_go_back,
            EventDetailUiState(isLoading = false, hasError = true) to C.Tag.event_detail_retry,
        )) {
      page.uiState = state
      composeTestRule.onNodeWithTag(action).performScrollTo().assertIsFullyVisible()
      composeTestRule.assertNoTextIsClipped(except = setOf(barTitle))
      dock().assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun statesWithoutAnEvent_fitInLandscape() = assertStatesWithoutAnEventFit()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-$PHONE", fontScale = 2f)
  fun statesWithoutAnEvent_fitWithLargeFrenchText() = assertStatesWithoutAnEventFit()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun removalDialog_fitsInLandscape() {
    setContent(loaded(RegistrationStatus.CONFIRMED, isConfirmingRemoval = true))
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_confirm).assertIsFullyVisible()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_remove_cancel).assertIsFullyVisible()
  }
}
