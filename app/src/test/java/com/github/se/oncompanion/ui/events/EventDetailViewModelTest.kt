// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.EventLookup
import com.github.se.oncompanion.model.event.EventRegistration
import com.github.se.oncompanion.model.event.EventRegistrationRepository
import com.github.se.oncompanion.model.event.EventRepository
import com.github.se.oncompanion.model.event.FakeEventRegistrationRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.auth.signedIn
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

// Robolectric provides the main dispatcher used by viewModelScope
/** Tests of [EventDetailViewModel]. */
@RunWith(AndroidJUnit4::class)
class EventDetailViewModelTest {

  private val yoga =
      Event(
          id = "yoga",
          title = "Gentle yoga for patients",
          place = "Wellness center, Building B",
          startDateTime = LocalDateTime.of(2026, 10, 10, 10, 0),
          summary = "Summary",
          description = "Description",
      )

  private val rejectedWrites = RejectedWrites()
  private val registrations = FakeEventRegistrationRepository(rejectedWrites)

  /** The notifications a caregiver's page sends the patient. */
  private val notifications = FakeNotificationRepository()

  /** A clock showing [time] in Zurich, the zone the test events' times are given in. */
  private fun clockAt(time: LocalDateTime): Clock {
    val zone = ZoneId.of("Europe/Zurich")
    return Clock.fixed(time.atZone(zone).toInstant(), zone)
  }

  /** A clock in Zurich that the tests can move forward. */
  private class TestClock(var time: LocalDateTime) : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("Europe/Zurich")

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = time.atZone(zone).toInstant()
  }

  /** The day before [yoga] starts. */
  private val beforeYoga = LocalDateTime.of(2026, 10, 9, 10, 0)

  private fun viewModel(
      event: Event = yoga,
      now: LocalDateTime = beforeYoga,
      auth: AuthRepository = signedIn(),
      events: EventRepository = FakeEventRepository(listOf(event)),
      clock: Clock = clockAt(now),
  ) =
      EventDetailViewModel(
          event.id,
          events,
          registrations,
          auth,
          clock,
          notifications = notifications,
      )

  /** Returns [event] from getEvent only once [release] is completed. */
  private class SlowRepository(private val event: Event) : EventRepository {
    val release = CompletableDeferred<Unit>()

    override fun getUpcomingEvents(): Flow<List<Event>> = flowOf(listOf(event))

    override fun observeEvents(from: Instant, until: Instant): Flow<List<Event>> =
        flowOf(emptyList())

    override suspend fun getEvent(id: String): Event? {
      release.await()
      return event.takeIf { it.id == id }
    }

    override fun observeEvent(id: String): Flow<EventLookup> = emptyFlow()
  }

  /** Fails the first time getEvent is called, then returns [event]. */
  private class FailingOnceRepository(private val event: Event) : EventRepository {
    var calls = 0

    override fun getUpcomingEvents(): Flow<List<Event>> = flowOf(listOf(event))

    override fun observeEvents(from: Instant, until: Instant): Flow<List<Event>> =
        flowOf(emptyList())

    override suspend fun getEvent(id: String): Event? {
      if (calls++ == 0) throw IllegalStateException("no network")
      return event
    }

    override fun observeEvent(id: String): Flow<EventLookup> = emptyFlow()
  }

  @Test
  fun existingEvent_isLoaded() {
    val state = viewModel().uiState.value

    assertEquals(yoga, state.event)
    assertFalse(state.isLoading)
    assertFalse(state.hasError)
  }

  @Test
  fun unknownEvent_isNotFound() {
    val state =
        viewModel(events = FakeEventRepository(listOf(yoga.copy(id = "other")))).uiState.value

    assertNull(state.event)
    assertFalse(state.isLoading)
  }

  @Test
  fun defaultRepository_readsFirestore() {
    // Firebase isn't initialized in unit tests: reaching Firestore fails, which a fake wouldn't
    val viewModel = EventDetailViewModel("gentle-yoga")
    ShadowLooper.idleMainLooper()

    assertTrue(viewModel.uiState.value.hasError)
  }

  @Test
  fun stateIsLoading_untilTheEventArrives() {
    val repository = SlowRepository(yoga)
    val viewModel = viewModel(events = repository)

    assertTrue(viewModel.uiState.value.isLoading)

    repository.release.complete(Unit)
    ShadowLooper.idleMainLooper()

    assertEquals(yoga, viewModel.uiState.value.event)
  }

  @Test
  fun failure_givesAnError_andReloadRecovers() {
    val viewModel = viewModel(events = FailingOnceRepository(yoga))

    assertTrue(viewModel.uiState.value.hasError)
    assertFalse(viewModel.uiState.value.isLoading)

    viewModel.loadEvent()

    assertFalse(viewModel.uiState.value.hasError)
    assertEquals(yoga, viewModel.uiState.value.event)
  }

  @Test
  fun upcomingEvent_notConfirmed_canBeConfirmed() {
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel().uiState.value.registration)
  }

  @Test
  fun confirming_savesIt_andShowsItConfirmed() {
    val viewModel = viewModel()

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertEquals(setOf("yoga"), registrations.registeredEventIds("alice"))
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
  }

  @Test
  fun confirmingRejectedLaterByTheServer_offersToConfirmAgainAndTellsTheUser() {
    registrations.serverRejectsWrites = true
    val viewModel = viewModel()

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    // Done without waiting for the server
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
    assertEquals(0, rejectedWrites.unseen.value)

    registrations.rejectPendingWrites()
    ShadowLooper.idleMainLooper()

    assertEquals(emptySet<String>(), registrations.registeredEventIds("alice"))
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)
    assertEquals(1, rejectedWrites.unseen.value)
  }

  @Test
  fun removing_deletesIt_andOffersToConfirmAgain() {
    registrations.confirm("alice", "yoga")
    val viewModel = viewModel()
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)

    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    assertTrue(registrations.registeredEventIds("alice").isEmpty())
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)
    assertFalse(viewModel.uiState.value.isConfirmingRemoval)
    // The patient's own removal is news to nobody
    assertTrue(registrations.removalNotices.isEmpty())
  }

  @Test
  fun anotherPatientsConfirmation_isNotShown() {
    registrations.confirm("bob", "yoga")

    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel().uiState.value.registration)
  }

  @Test
  fun startedEvent_notConfirmed_isClosed_andCantBeConfirmed() {
    val viewModel = viewModel(now = yoga.startDateTime)
    assertEquals(RegistrationStatus.CLOSED, viewModel.uiState.value.registration)

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertTrue(registrations.registeredEventIds("alice").isEmpty())
    assertEquals(RegistrationStatus.CLOSED, viewModel.uiState.value.registration)
  }

  @Test
  fun confirmation_staysShown_until24HoursAfterTheEnd() {
    val end = LocalDateTime.of(2026, 10, 10, 11, 30)
    val event = yoga.copy(endDateTime = end)
    registrations.confirm("alice", "yoga")

    assertEquals(
        RegistrationStatus.CONFIRMED,
        viewModel(event, now = end.plusHours(24)).uiState.value.registration,
    )
    assertEquals(
        RegistrationStatus.CLOSED,
        viewModel(event, now = end.plusHours(24).plusMinutes(1)).uiState.value.registration,
    )
  }

  @Test
  fun confirmation_withoutEnd_isShownUntil24HoursAfterTheStart() {
    registrations.confirm("alice", "yoga")
    val start = yoga.startDateTime

    assertEquals(
        RegistrationStatus.CONFIRMED,
        viewModel(now = start.plusHours(24)).uiState.value.registration,
    )
    assertEquals(
        RegistrationStatus.CLOSED,
        viewModel(now = start.plusHours(24).plusMinutes(1)).uiState.value.registration,
    )
  }

  @Test
  fun confirmationDuringThe24Hours_canStillBeRemoved() {
    registrations.confirm("alice", "yoga")
    val viewModel = viewModel(now = yoga.startDateTime.plusHours(2))

    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    assertTrue(registrations.registeredEventIds("alice").isEmpty())
    // The event has started, so it can't be confirmed again
    assertEquals(RegistrationStatus.CLOSED, viewModel.uiState.value.registration)
  }

  @Test
  fun removing_withoutConfirmation_changesNothing() {
    registrations.confirm("alice", "other")
    val viewModel = viewModel()

    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    assertFalse(viewModel.uiState.value.isConfirmingRemoval)
    assertEquals(setOf("other"), registrations.registeredEventIds("alice"))
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)
  }

  @Test
  fun registrationReadFailure_keepsTheEvent_withARegistrationError() {
    registrations.observeError = IllegalStateException("permission denied")

    val state = viewModel().uiState.value

    assertEquals(yoga, state.event)
    assertFalse(state.hasError)
    assertEquals(RegistrationStatus.ERROR, state.registration)
  }

  @Test
  fun registrationWriteFailure_givesARegistrationError_andSavesNothing() {
    val viewModel = viewModel()
    registrations.writeError = IllegalStateException("invalid")

    viewModel.confirmRegistration()

    assertTrue(registrations.registeredEventIds("alice").isEmpty())
    assertEquals(yoga, viewModel.uiState.value.event)
    assertEquals(RegistrationStatus.ERROR, viewModel.uiState.value.registration)
  }

  @Test
  fun signedOut_keepsTheEvent_withARegistrationError() {
    val state = viewModel(auth = FakeAuthRepository()).uiState.value

    assertEquals(yoga, state.event)
    assertEquals(RegistrationStatus.ERROR, state.registration)
  }

  @Test
  fun missingEvent_readsNoRegistration() {
    registrations.observeError = IllegalStateException("must not be observed")

    val state =
        viewModel(events = FakeEventRepository(listOf(yoga.copy(id = "other")))).uiState.value

    assertNull(state.event)
    assertEquals(RegistrationStatus.LOADING, state.registration)
  }

  @Test
  fun reload_afterAnError_alsoReadsTheRegistration() {
    registrations.confirm("alice", "yoga")
    val viewModel = viewModel(events = FailingOnceRepository(yoga))
    assertEquals(RegistrationStatus.LOADING, viewModel.uiState.value.registration)

    viewModel.loadEvent()

    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
  }

  /** A ViewModel showing [yoga] confirmed, with the removal confirmation open. */
  private fun confirmingRemoval(): EventDetailViewModel {
    registrations.confirm("alice", "yoga")
    return viewModel().apply { requestRemoval() }
  }

  @Test
  fun requestingRemoval_asksFirst_andRemovesNothing() {
    val viewModel = confirmingRemoval()

    assertTrue(viewModel.uiState.value.isConfirmingRemoval)
    assertEquals(setOf("yoga"), registrations.registeredEventIds("alice"))
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
  }

  @Test
  fun cancellingRemoval_closesIt_andKeepsTheConfirmation() {
    val viewModel = confirmingRemoval()

    viewModel.cancelRemoval()
    ShadowLooper.idleMainLooper()

    assertFalse(viewModel.uiState.value.isConfirmingRemoval)
    assertEquals(setOf("yoga"), registrations.registeredEventIds("alice"))
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
  }

  @Test
  fun removing_withoutAskingFirst_changesNothing() {
    registrations.confirm("alice", "yoga")
    val viewModel = viewModel()

    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    assertEquals(setOf("yoga"), registrations.registeredEventIds("alice"))
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
  }

  @Test
  fun confirmationRemovedElsewhere_closesTheRemovalConfirmation() {
    val viewModel = confirmingRemoval()

    // e.g. removed on another device
    registrations.remove("alice", "yoga")
    ShadowLooper.idleMainLooper()

    assertFalse(viewModel.uiState.value.isConfirmingRemoval)
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)
  }

  @Test
  fun removalFailure_givesARegistrationError_andKeepsTheConfirmation() {
    val viewModel = confirmingRemoval()
    registrations.writeError = IllegalStateException("invalid")

    viewModel.removeRegistration()

    assertEquals(setOf("yoga"), registrations.registeredEventIds("alice"))
    assertFalse(viewModel.uiState.value.isConfirmingRemoval)
    assertEquals(RegistrationStatus.ERROR, viewModel.uiState.value.registration)
  }

  @Test
  fun eventStartingWhileThePageIsOpen_cantBeConfirmed() {
    val clock = TestClock(yoga.startDateTime.minusMinutes(5))
    val viewModel = viewModel(clock = clock)
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)

    // The patient comes back after the start, before the screen refreshes
    clock.time = yoga.startDateTime.plusMinutes(5)
    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertTrue(registrations.registeredEventIds("alice").isEmpty())
    assertEquals(RegistrationStatus.CLOSED, viewModel.uiState.value.registration)
  }

  @Test
  fun refreshingAfterTheStart_closesTheRegistration() {
    val clock = TestClock(yoga.startDateTime.minusMinutes(5))
    val viewModel = viewModel(clock = clock)

    clock.time = yoga.startDateTime
    viewModel.refreshStatus()

    assertEquals(RegistrationStatus.CLOSED, viewModel.uiState.value.registration)
  }

  @Test
  fun refreshingMoreThanADayAfterTheEvent_hidesTheConfirmation() {
    registrations.confirm("alice", "yoga")
    val clock = TestClock(yoga.startDateTime.plusHours(2))
    val viewModel = viewModel(clock = clock)
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)

    clock.time = yoga.startDateTime.plusHours(24).plusMinutes(1)
    viewModel.refreshStatus()

    assertEquals(RegistrationStatus.CLOSED, viewModel.uiState.value.registration)
  }

  @Test
  fun refreshing_keepsARegistrationError() {
    val viewModel = viewModel()
    registrations.writeError = IllegalStateException("invalid")
    viewModel.confirmRegistration()
    assertEquals(RegistrationStatus.ERROR, viewModel.uiState.value.registration)

    viewModel.refreshStatus()

    assertEquals(RegistrationStatus.ERROR, viewModel.uiState.value.registration)
  }

  @Test
  fun refreshing_beforeTheRegistrationIsKnown_changesNothing() {
    val viewModel = viewModel(events = SlowRepository(yoga))

    viewModel.refreshStatus()

    assertEquals(RegistrationStatus.LOADING, viewModel.uiState.value.registration)
  }

  /** The event page of the caregiver of [patient], who follows "patient". */
  private fun caregiverViewModel(
      patient: FollowedPatient,
      now: LocalDateTime = beforeYoga,
      registrationRepository: EventRegistrationRepository = registrations,
      profiles: UserProfileRepository = patient.profiles,
      notifier: NotificationRepository = notifications,
      auth: AuthRepository = patient.auth,
  ) =
      EventDetailViewModel(
          yoga.id,
          FakeEventRepository(listOf(yoga)),
          registrationRepository,
          auth,
          clockAt(now),
          patientUid = "patient",
          resolveSection = patient.sectionAccess,
          careCircleRepository = patient.circle,
          profileRepository = profiles,
          notifications = notifier,
      )

  /** [profiles], whose reads wait for [release], like a slow cache. */
  private class SlowProfiles(private val profiles: UserProfileRepository) :
      UserProfileRepository by profiles {
    val release = CompletableDeferred<Unit>()

    override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
      release.await()
      emitAll(profiles.observeProfile(uid))
    }
  }

  /** [registrations], counting the confirmations saved. */
  private class CountingRegistrations(private val registrations: FakeEventRegistrationRepository) :
      EventRegistrationRepository by registrations {
    var confirms = 0

    override fun confirm(uid: String, eventId: String, by: EventRegistration) {
      confirms++
      registrations.confirm(uid, eventId, by)
    }
  }

  @Test
  fun caregiver_eventsShared_seesThePatientsConfirmation_notTheirOwn() {
    registrations.confirm("patient", "yoga")
    val confirmed = caregiverViewModel(FollowedPatient(CarePermission.EVENTS))
    assertEquals(RegistrationStatus.CONFIRMED, confirmed.uiState.value.registration)

    registrations.remove("patient", "yoga")
    registrations.confirm("caregiver", "yoga")
    ShadowLooper.idleMainLooper()
    assertEquals(RegistrationStatus.CAN_CONFIRM, confirmed.uiState.value.registration)
  }

  @Test
  fun caregiver_eventsNotShared_isToldSo_andReadsNoRegistration() {
    // A read would fail and show an error instead of nothing
    registrations.observeError = IllegalStateException("must not be read")

    val state = caregiverViewModel(FollowedPatient(CarePermission.PLANNING)).uiState.value

    assertEquals(yoga, state.event)
    assertEquals(RegistrationStatus.NOT_SHARED, state.registration)
  }

  @Test
  fun caregiver_accessChanges_hideTheConfirmationLive() {
    registrations.confirm("patient", "yoga")
    val patient = FollowedPatient(CarePermission.EVENTS)
    val viewModel = caregiverViewModel(patient)
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)

    // The patient stops sharing Events, then shares it again, then removes the caregiver
    val steps =
        listOf(
            { patient.shares(CarePermission.PLANNING) } to RegistrationStatus.NOT_SHARED,
            { patient.shares(CarePermission.EVENTS) } to RegistrationStatus.CONFIRMED,
            { patient.removesTheCaregiver() } to RegistrationStatus.HIDDEN,
        )
    for ((change, expected) in steps) {
      change()
      ShadowLooper.idleMainLooper()
      assertEquals(expected, viewModel.uiState.value.registration)
    }
  }

  @Test
  fun caregiver_readRefusedBeforeTheAccessChange_stillEndsNotShared() {
    // The patient stops sharing Events: the server refuses the open read before the access change
    // arrives
    registrations.observeError = IllegalStateException("permission denied")
    val patient = FollowedPatient(CarePermission.EVENTS)
    val viewModel = caregiverViewModel(patient)
    assertEquals(RegistrationStatus.ERROR, viewModel.uiState.value.registration)

    patient.shares(CarePermission.PLANNING)
    ShadowLooper.idleMainLooper()

    assertEquals(RegistrationStatus.NOT_SHARED, viewModel.uiState.value.registration)
  }

  @Test
  fun caregiver_cantConfirmNorRemoveThePatientsRegistration() {
    val patient = FollowedPatient(CarePermission.EVENTS)
    val viewModel = caregiverViewModel(patient)
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)

    viewModel.confirmRegistration()
    assertTrue(registrations.registeredEventIds("patient").isEmpty())
    assertTrue(registrations.registeredEventIds("caregiver").isEmpty())

    registrations.confirm("patient", "yoga")
    ShadowLooper.idleMainLooper()
    viewModel.requestRemoval()
    viewModel.removeRegistration()
    assertFalse(viewModel.uiState.value.isConfirmingRemoval)
    assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
  }

  @Test
  fun caregiver_cantConfirm_untilThePatientAllowsIt() {
    val patient = FollowedPatient(CarePermission.EVENTS)
    val viewModel = caregiverViewModel(patient)
    assertFalse(viewModel.uiState.value.caregiverCanConfirm)

    patient.shares(CarePermission.EVENTS, canAdd = setOf(CarePermission.EVENTS))
    ShadowLooper.idleMainLooper()
    assertTrue(viewModel.uiState.value.caregiverCanConfirm)

    // Turning Events off takes the permission away with it
    patient.shares(CarePermission.PLANNING)
    ShadowLooper.idleMainLooper()
    assertFalse(viewModel.uiState.value.caregiverCanConfirm)
  }

  @Test
  fun caregiver_allowedToConfirm_confirmsOnce_signedWithTheirName_andCantRemoveIt() {
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = setOf(CarePermission.EVENTS))
    val counting = CountingRegistrations(registrations)
    val slowProfiles = SlowProfiles(patient.profiles)
    val viewModel =
        caregiverViewModel(patient, registrationRepository = counting, profiles = slowProfiles)

    // Tapped twice before the name is read: a second write would be refused, replacing the first
    viewModel.confirmRegistration()
    viewModel.confirmRegistration()
    slowProfiles.release.complete(Unit)
    ShadowLooper.idleMainLooper()
    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertEquals(1, counting.confirms)
    assertEquals(
        EventRegistration("caregiver", "Sam"),
        registrations.registration("patient", "yoga"),
    )
    assertTrue(registrations.registeredEventIds("caregiver").isEmpty())
    val state = viewModel.uiState.value
    assertEquals(RegistrationStatus.CONFIRMED, state.registration)
    assertEquals("Sam", state.addedByName)

    viewModel.requestRemoval()
    assertFalse(viewModel.uiState.value.isConfirmingRemoval)
  }

  @Test
  fun caregiver_confirming_notifiesThePatientOnce_afterTheRegistrationIsSaved() {
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = setOf(CarePermission.EVENTS))
    var registeredWhenNotified = false
    val notifier =
        object : NotificationRepository by notifications {
          override suspend fun notify(recipientUid: String, notification: CircleNotification) {
            registeredWhenNotified = "yoga" in registrations.registeredEventIds("patient")
            notifications.notify(recipientUid, notification)
          }
        }
    val viewModel = caregiverViewModel(patient, notifier = notifier)

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    val sent = notifications.notificationsOf("patient").single()
    assertEquals(NotificationKind.EVENT_CONFIRMED, sent.kind)
    assertEquals("yoga", sent.itemId)
    assertEquals("caregiver" to "Sam", sent.actorUid to sent.actorFirstName)
    assertEquals(1, notifications.notifyCalls)
    assertTrue(registeredWhenNotified)
  }

  @Test
  fun caregiver_aNotificationThatCantBeSent_stillConfirms() {
    notifications.notifyError = IllegalStateException("refused")
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = setOf(CarePermission.EVENTS))
    val viewModel = caregiverViewModel(patient)

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
    assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))
  }

  @Test
  fun caregiver_aConfirmationThatCantBeSaved_notifiesNobody() {
    registrations.writeError = IllegalStateException("invalid")
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = setOf(CarePermission.EVENTS))
    val viewModel = caregiverViewModel(patient)

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertEquals(RegistrationStatus.ERROR, viewModel.uiState.value.registration)
    assertEquals(0, notifications.notifyCalls)
  }

  @Test
  fun caregiver_nobodySignedInWhenConfirming_writesNothing_andNotifiesNobody() {
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = setOf(CarePermission.EVENTS))
    // The account is gone by the time the confirmation is signed
    val signedOut =
        object : AuthRepository by patient.auth {
          override val currentUser: AuthUser?
            get() = null
        }
    val viewModel =
        EventDetailViewModel(
            yoga.id,
            FakeEventRepository(listOf(yoga)),
            registrations,
            signedOut,
            clockAt(beforeYoga),
            patientUid = "patient",
            resolveSection = patient.sectionAccess,
            careCircleRepository = patient.circle,
            profileRepository = patient.profiles,
            notifications = notifications,
        )
    assertTrue(viewModel.uiState.value.caregiverCanConfirm)

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertTrue(registrations.registeredEventIds("patient").isEmpty())
    assertEquals(0, notifications.notifyCalls)
  }

  @Test
  fun patient_ownConfirmation_notifiesNobody() {
    val viewModel = viewModel()

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertEquals(setOf("yoga"), registrations.registeredEventIds("alice"))
    assertEquals(0, notifications.notifyCalls)
  }

  /** Sam's news that they removed alice's registration for the event [eventId]. */
  private fun removedFor(eventId: String) =
      confirmedFor(eventId).copy(kind = NotificationKind.REGISTRATION_REMOVED)

  /** Sam's news about the event [eventId], confirmed for alice a minute ago. */
  private fun confirmedFor(eventId: String) =
      CircleNotification(
          kind = NotificationKind.EVENT_CONFIRMED,
          itemId = eventId,
          actorUid = "caregiver",
          actorFirstName = "Sam",
          createdAt = Instant.now().minusSeconds(60),
      )

  @Test
  fun patient_pageShowingTheConfirmation_marksItsNewsSeen_onlyIts() {
    registrations.confirm("alice", "yoga", EventRegistration("caregiver", "Sam"))
    notifications.deliver("alice", confirmedFor("yoga"))
    notifications.deliver("alice", confirmedFor("choir"))
    val viewModel = viewModel()
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)

    val marking = viewModel.markSeenWhileShown()
    try {
      ShadowLooper.idleMainLooper()
      val seen = notifications.notificationsOf("alice").associate { it.itemId to it.seen }
      assertEquals(mapOf("yoga" to true, "choir" to false), seen)
    } finally {
      marking.cancel()
    }
  }

  @Test
  fun patient_pageWithoutTheConfirmation_marksNothing() {
    // The registration was removed since: the page doesn't show it
    notifications.deliver("alice", confirmedFor("yoga"))
    val viewModel = viewModel()
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)

    val marking = viewModel.markSeenWhileShown()
    try {
      ShadowLooper.idleMainLooper()
      assertFalse(notifications.notificationsOf("alice").single().seen)
    } finally {
      marking.cancel()
    }
  }

  @Test
  fun patient_pageWithoutTheConfirmation_marksItsRemovalSeen_notAnOlderConfirmation() {
    // Sam confirmed it, then removed it: the page shows the removal, not the confirmation
    notifications.deliver("alice", confirmedFor("yoga"))
    notifications.deliver("alice", removedFor("yoga"))
    notifications.deliver("alice", removedFor("choir"))
    val viewModel = viewModel()
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)

    val marking = viewModel.markSeenWhileShown()
    try {
      ShadowLooper.idleMainLooper()
      val seen = notifications.notificationsOf("alice").associate { it.id to it.seen }
      assertEquals(
          mapOf(
              confirmedFor("yoga").id to false,
              removedFor("yoga").id to true,
              removedFor("choir").id to false,
          ),
          seen,
      )
    } finally {
      marking.cancel()
    }
  }

  @Test
  fun patient_removalArrivingBeforeTheRegistrationGoes_isOnlySeenOnceThePageShowsIt() {
    registrations.confirm("alice", "yoga")
    val viewModel = viewModel()
    val marking = viewModel.markSeenWhileShown()
    try {
      ShadowLooper.idleMainLooper()
      // The notification listener answers before the registration's
      notifications.deliver("alice", removedFor("yoga"))
      ShadowLooper.idleMainLooper()
      assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)
      assertFalse(notifications.notificationsOf("alice").single().seen)

      registrations.remove("alice", "yoga")
      ShadowLooper.idleMainLooper()
      assertTrue(notifications.notificationsOf("alice").single().seen)
    } finally {
      marking.cancel()
    }
  }

  @Test
  fun patient_pageMarksARemovalSeen_onlyWhileItShowsTheRegistrationAsNotConfirmed() {
    val neverRead =
        object : EventRegistrationRepository by registrations {
          override fun observeRegistration(uid: String, eventId: String) =
              flow<EventRegistration?> { awaitCancellation() }
        }
    val failing = FakeEventRegistrationRepository().apply { observeError = IllegalStateException() }
    val afterYoga = LocalDateTime.of(2026, 10, 12, 10, 0)
    val cases =
        listOf(
            Triple(
                RegistrationStatus.CAN_CONFIRM,
                registrations as EventRegistrationRepository,
                beforeYoga,
            ) to true,
            Triple(RegistrationStatus.CLOSED, registrations, afterYoga) to true,
            Triple(RegistrationStatus.LOADING, neverRead, beforeYoga) to false,
            Triple(RegistrationStatus.ERROR, failing, beforeYoga) to false,
        )
    for ((case, marked) in cases) {
      val (status, repository, now) = case
      val news = FakeNotificationRepository()
      news.deliver("alice", removedFor("yoga"))
      val viewModel =
          EventDetailViewModel(
              "yoga",
              FakeEventRepository(listOf(yoga)),
              repository,
              signedIn(),
              clockAt(now),
              notifications = news,
          )
      val marking = viewModel.markSeenWhileShown()
      try {
        ShadowLooper.idleMainLooper()
        assertEquals(status, viewModel.uiState.value.registration)
        assertEquals("$status", marked, news.notificationsOf("alice").single().seen)
      } finally {
        marking.cancel()
      }
    }
  }

  @Test
  fun caregiver_page_marksNothing() {
    registrations.confirm("patient", "yoga", EventRegistration("caregiver", "Sam"))
    // The caregiver's own news, about the same event
    notifications.deliver("caregiver", confirmedFor("yoga"))
    val viewModel = caregiverViewModel(FollowedPatient(CarePermission.EVENTS))
    assertEquals(RegistrationStatus.CONFIRMED, viewModel.uiState.value.registration)

    val marking = viewModel.markSeenWhileShown()
    try {
      ShadowLooper.idleMainLooper()
      assertFalse(notifications.notificationsOf("caregiver").single().seen)
    } finally {
      marking.cancel()
    }
  }

  @Test
  fun caregiverWithRemovalPermission_removesOnlyTheFollowedPatientsConfirmation() {
    val events = setOf(CarePermission.EVENTS)
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    registrations.confirm("patient", "yoga")
    registrations.confirm("caregiver", "yoga")
    val viewModel = caregiverViewModel(patient)

    viewModel.requestRemoval()
    assertTrue(viewModel.uiState.value.isConfirmingRemoval)
    viewModel.cancelRemoval()
    viewModel.removeRegistration()
    assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))

    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    assertTrue(registrations.registeredEventIds("patient").isEmpty())
    assertEquals(setOf("yoga"), registrations.registeredEventIds("caregiver"))
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)
  }

  @Test
  fun caregiverRemoving_tellsThePatient_inTheSameWrite_signedWithTheirProfileName() {
    val events = setOf(CarePermission.EVENTS)
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    registrations.confirm("patient", "yoga")
    val viewModel = caregiverViewModel(patient)

    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    assertTrue(registrations.registeredEventIds("patient").isEmpty())
    val (patientUid, notice) = registrations.removalNotices.single()
    assertEquals("patient", patientUid)
    assertEquals(NotificationKind.REGISTRATION_REMOVED, notice.kind)
    assertEquals("yoga", notice.itemId)
    assertEquals("caregiver", notice.actorUid)
    assertEquals("Sam", notice.actorFirstName)
    // Written with the removal, not through a separate notification
    assertEquals(0, notifications.notifyCalls)
  }

  /** [patient]'s caregiver profile, read only once [nameRead] completes, as a slow first read. */
  private fun profilesAnsweringAfter(
      patient: FollowedPatient,
      nameRead: CompletableDeferred<Unit>,
  ) =
      object : UserProfileRepository by patient.profiles {
        override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
          nameRead.await()
          emitAll(patient.profiles.observeProfile(uid))
        }
      }

  @Test
  fun caregiverRemovalPermission_takenAwayAndGivenBack_whileTheirNameIsRead_removesNothing() {
    val events = setOf(CarePermission.EVENTS)
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    registrations.confirm("patient", "yoga")
    val nameRead = CompletableDeferred<Unit>()
    val viewModel =
        caregiverViewModel(patient, profiles = profilesAnsweringAfter(patient, nameRead))
    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    // A regained permission needs a fresh request
    patient.shares(CarePermission.EVENTS, canAdd = events)
    ShadowLooper.idleMainLooper()
    patient.shares(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    ShadowLooper.idleMainLooper()
    nameRead.complete(Unit)
    ShadowLooper.idleMainLooper()

    assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))
    assertTrue(registrations.removalNotices.isEmpty())
  }

  @Test
  fun anotherCaregiverSigningIn_whileTheNameIsRead_removesNothing() {
    val events = setOf(CarePermission.EVENTS)
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    // A second member with the same rights, on the same phone
    patient.circle.setMembers(
        "patient",
        listOf("caregiver" to "Sam", "dana" to "Dana").map { (uid, name) ->
          CareCircleMember(
              uid = uid,
              firstName = name,
              permissions = events,
              canAdd = events,
              canEditAndDelete = events,
          )
        },
    )
    patient.profiles.seed(UserProfile("dana", Role.CAREGIVER, firstName = "Dana"))
    registrations.confirm("patient", "yoga")
    val nameRead = CompletableDeferred<Unit>()
    val viewModel =
        caregiverViewModel(patient, profiles = profilesAnsweringAfter(patient, nameRead))
    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    runBlocking { patient.auth.signInWithGoogle("dana") }
    ShadowLooper.idleMainLooper()
    nameRead.complete(Unit)
    ShadowLooper.idleMainLooper()

    assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))
    assertTrue(registrations.removalNotices.isEmpty())
  }

  @Test
  fun caregiverLosingRemovalPermission_whileTheirNameIsRead_removesNothing() {
    val events = setOf(CarePermission.EVENTS)
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    registrations.confirm("patient", "yoga")
    val nameRead = CompletableDeferred<Unit>()
    val viewModel =
        caregiverViewModel(patient, profiles = profilesAnsweringAfter(patient, nameRead))
    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    patient.shares(CarePermission.EVENTS, canAdd = events)
    ShadowLooper.idleMainLooper()
    nameRead.complete(Unit)
    ShadowLooper.idleMainLooper()

    assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))
    assertTrue(registrations.removalNotices.isEmpty())
  }

  @Test
  fun caregiverRemoving_aRegistrationRemovedElsewhere_whileTheirNameIsRead_sendsNothing() {
    val events = setOf(CarePermission.EVENTS)
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    registrations.confirm("patient", "yoga")
    val nameRead = CompletableDeferred<Unit>()
    val viewModel =
        caregiverViewModel(patient, profiles = profilesAnsweringAfter(patient, nameRead))
    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()

    // The patient removes it on their phone meanwhile
    registrations.remove("patient", "yoga")
    ShadowLooper.idleMainLooper()
    nameRead.complete(Unit)
    ShadowLooper.idleMainLooper()

    assertTrue(registrations.removalNotices.isEmpty())
    assertEquals(RegistrationStatus.CAN_CONFIRM, viewModel.uiState.value.registration)
  }

  @Test
  fun caregiverRegainingRemovalPermission_requiresFreshRequest() {
    val events = setOf(CarePermission.EVENTS)
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    registrations.confirm("patient", "yoga")
    val viewModel = caregiverViewModel(patient)
    viewModel.requestRemoval()
    assertTrue(viewModel.uiState.value.isConfirmingRemoval)

    patient.shares(CarePermission.EVENTS, canAdd = events)
    ShadowLooper.idleMainLooper()
    viewModel.removeRegistration()

    val state = viewModel.uiState.value
    assertTrue(state.caregiverCanConfirm)
    assertFalse(state.caregiverCanRemove)
    assertFalse(state.isConfirmingRemoval)
    assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))

    // Restoring permission must not restore the dismissed confirmation dialog.
    patient.shares(CarePermission.EVENTS, canAdd = events, canEditAndDelete = events)
    ShadowLooper.idleMainLooper()
    assertTrue(viewModel.uiState.value.caregiverCanRemove)
    assertFalse(viewModel.uiState.value.isConfirmingRemoval)

    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()
    assertEquals(setOf("yoga"), registrations.registeredEventIds("patient"))

    viewModel.requestRemoval()
    assertTrue(viewModel.uiState.value.isConfirmingRemoval)
  }

  @Test
  fun caregiver_changesWhileTheirNameIsRead_areKept() {
    // What happens on the patient's side while the caregiver's name is still being read
    val cases =
        listOf<Pair<(FollowedPatient) -> Unit, EventRegistration?>>(
            // The patient stops letting them confirm: nothing is saved
            { p: FollowedPatient -> p.shares(CarePermission.EVENTS) } to null,
            // The patient confirms it themselves: their confirmation is kept, unsigned
            { _: FollowedPatient ->
              registrations.confirm("patient", "yoga")
            } to EventRegistration(),
        )
    for ((change, expected) in cases) {
      registrations.remove("patient", "yoga")
      val patient = FollowedPatient(CarePermission.EVENTS, canAdd = setOf(CarePermission.EVENTS))
      val counting = CountingRegistrations(registrations)
      val slowProfiles = SlowProfiles(patient.profiles)
      val viewModel =
          caregiverViewModel(patient, registrationRepository = counting, profiles = slowProfiles)

      viewModel.confirmRegistration()
      change(patient)
      ShadowLooper.idleMainLooper()
      slowProfiles.release.complete(Unit)
      ShadowLooper.idleMainLooper()

      assertEquals(0, counting.confirms)
      assertEquals(expected, registrations.registration("patient", "yoga"))
      assertNull(viewModel.uiState.value.addedByName)
    }
  }

  /** Reloading the event invalidates confirmation work from the previous observation. */
  @Test
  fun caregiverReloadCancelsPendingConfirmation() {
    val events = CarePermission.EVENTS
    val patient = FollowedPatient(events, canAdd = setOf(events))
    val counting = CountingRegistrations(registrations)
    val slowProfiles = SlowProfiles(patient.profiles)
    val vm = caregiverViewModel(patient, registrationRepository = counting, profiles = slowProfiles)

    vm.confirmRegistration()
    vm.loadEvent()
    slowProfiles.release.complete(Unit)
    ShadowLooper.idleMainLooper()
    assertEquals(0, counting.confirms)
    assertEquals(RegistrationStatus.CAN_CONFIRM, vm.uiState.value.registration)
  }

  /** Signing out blocks a previously displayed caregiver action before the observer catches up. */
  @Test
  fun caregiverSignOutBlocksStaleRegistrationActions() {
    val events = CarePermission.EVENTS
    val patient = FollowedPatient(events, canAdd = setOf(events), canEditAndDelete = setOf(events))
    val vm = caregiverViewModel(patient)
    assertEquals(RegistrationStatus.CAN_CONFIRM, vm.uiState.value.registration)
    patient.auth.signOut()
    vm.confirmRegistration()
    ShadowLooper.idleMainLooper()
    assertNull(registrations.registration("patient", "yoga"))

    val removing = FollowedPatient(events, canAdd = setOf(events), canEditAndDelete = setOf(events))
    registrations.confirm("patient", "yoga")
    val removal = caregiverViewModel(removing)
    removal.requestRemoval()
    assertTrue(removal.uiState.value.isConfirmingRemoval)
    removing.auth.signOut()
    removal.removeRegistration()
    ShadowLooper.idleMainLooper()
    assertNotNull(registrations.registration("patient", "yoga"))
  }

  /** A registration update already in flight cannot keep removal available after sign-out. */
  @Test
  fun caregiverSignOutBlocksRemovalAfterLateRegistrationUpdate() {
    val events = CarePermission.EVENTS
    val patient = FollowedPatient(events, canAdd = setOf(events), canEditAndDelete = setOf(events))
    val auth =
        object : AuthRepository by patient.auth {
          private var signedOut = false

          override val currentUser: AuthUser?
            get() = patient.auth.currentUser.takeUnless { signedOut }

          override fun signOut() {
            // The synchronous account read changes before the access observer hears about sign-out.
            signedOut = true
          }
        }
    registrations.confirm("patient", yoga.id)
    val vm = caregiverViewModel(patient, auth = auth)
    vm.requestRemoval()
    assertTrue(vm.uiState.value.isConfirmingRemoval)

    auth.signOut()
    val updated = EventRegistration("caregiver", "Sam")
    registrations.confirm("patient", yoga.id, updated)
    ShadowLooper.idleMainLooper()
    assertEquals(updated.addedByName, vm.uiState.value.addedByName)

    vm.removeRegistration()

    assertEquals(updated, registrations.registration("patient", yoga.id))
    assertFalse(vm.uiState.value.isConfirmingRemoval)
  }

  /** Regranting add access does not revive a confirmation still waiting for a name. */
  @Test
  fun caregiverConfirmationRequiresFreshTapAfterRegrant() {
    val events = CarePermission.EVENTS
    val patient = FollowedPatient(events, canAdd = setOf(events))
    val counting = CountingRegistrations(registrations)
    val slowProfiles = SlowProfiles(patient.profiles)
    val viewModel =
        caregiverViewModel(patient, registrationRepository = counting, profiles = slowProfiles)

    viewModel.confirmRegistration()
    patient.shares(events)
    ShadowLooper.idleMainLooper()
    patient.shares(events, canAdd = setOf(events))
    ShadowLooper.idleMainLooper()
    slowProfiles.release.complete(Unit)
    ShadowLooper.idleMainLooper()

    assertEquals(0, counting.confirms)
    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()
    assertEquals(1, counting.confirms)
  }

  @Test
  fun caregiver_allowedToConfirm_cantConfirmAnEventThatStarted() {
    val patient = FollowedPatient(CarePermission.EVENTS, canAdd = setOf(CarePermission.EVENTS))
    val viewModel = caregiverViewModel(patient, now = yoga.startDateTime.plusMinutes(1))
    assertEquals(RegistrationStatus.CLOSED, viewModel.uiState.value.registration)

    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertNull(registrations.registration("patient", "yoga"))
  }

  @Test
  fun patient_seesWhoConfirmedIt_asTheyNamedThem_andConfirmsUnsignedAfterRemoving() {
    val circle =
        FakeCareCircleRepository().apply {
          setMembers("alice", listOf(CareCircleMember(uid = "sam", firstName = "Samuel")))
        }
    registrations.confirm("alice", "yoga", EventRegistration("sam", "Sam"))
    val viewModel =
        EventDetailViewModel(
            yoga.id,
            FakeEventRepository(listOf(yoga)),
            registrations,
            signedIn(),
            clockAt(beforeYoga),
            careCircleRepository = circle,
        )
    ShadowLooper.idleMainLooper()
    assertEquals("Samuel", viewModel.uiState.value.addedByName)
    assertFalse(viewModel.uiState.value.caregiverCanConfirm)

    viewModel.requestRemoval()
    viewModel.removeRegistration()
    ShadowLooper.idleMainLooper()
    viewModel.confirmRegistration()
    ShadowLooper.idleMainLooper()

    assertEquals(EventRegistration(), registrations.registration("alice", "yoga"))
    assertNull(viewModel.uiState.value.addedByName)
  }
}
