// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.notification

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.notification.CircleItem
import com.github.se.oncompanion.domain.notification.ObserveCircleItems
import com.github.se.oncompanion.domain.notification.UnseenOnScreen
import com.github.se.oncompanion.domain.notification.markSeenWhileShown
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.common.keepUntilExpired
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.ClearedNotifications
import com.github.se.oncompanion.model.notification.ClearedNotificationsProvider
import com.github.se.oncompanion.model.notification.NotificationAction
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import com.github.se.oncompanion.ui.carecircle.CareCircleButtonState
import com.github.se.oncompanion.ui.common.BoatTone
import com.github.se.oncompanion.ui.common.currentDay
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

/**
 * One notification of the "Your circle" sheet, with what it is about as it is now.
 *
 * @property notification the notification itself
 * @property time when it arrived, in the phone's time zone
 * @property item what it is about, as it is now: the prescription, symptom, appointment, event or
 *   note, [CircleItem.NotePending] for a note still on its way. `null` once it is gone: deleted (a
 *   prescription also once rejected and then deleted by the caregiver who added it), an event no
 *   longer in the catalogue, or a note still missing [NOTE_ON_ITS_WAY] after its notification
 */
data class CircleCard(
    val notification: CircleNotification,
    val time: LocalTime,
    val item: CircleItem?,
)

/**
 * How long a note may be missing after its notification before it counts as gone. The sending phone
 * saves the note just before its notification, so it is normally there at once; an hour leaves a
 * wide margin. Firestore deletes a note and its notification up to a day after they expire, each on
 * its own, so a note can be gone while its notification still shows.
 */
val NOTE_ON_ITS_WAY: Duration = Duration.ofHours(1)

/** The notifications that arrived on [date], newest first. */
data class CircleDay(val date: LocalDate, val cards: List<CircleCard>)

/** What the "Your circle" sheet shows (design: M3, "Overview · Patient · Care circle"). */
sealed interface CircleSheetUiState {
  /** Waiting for the first result, from the local cache or the server. */
  data object Loading : CircleSheetUiState

  /**
   * Nobody is signed in, or a read was refused. Being offline is not an error: the cache answers.
   */
  data object Error : CircleSheetUiState

  /** No one in the circle, nobody invited, and nothing received ("No one in your circle yet"). */
  data object NobodyYet : CircleSheetUiState

  /**
   * The circle and what its members did for the patient.
   *
   * @property joined the first names of the members, by name
   * @property invited the first names of the people invited who haven't joined yet
   * @property today the day the sheet calls "Today"
   * @property days the last week's notifications by day, newest first
   */
  data class Circle(
      val joined: List<String>,
      val invited: List<String>,
      val today: LocalDate,
      val days: List<CircleDay>,
  ) : CircleSheetUiState {
    /** Nothing arrived [today]: the sheet says "Nothing new from your circle today". */
    val nothingToday: Boolean
      get() = days.none { it.date == today }

    /** The IDs of the notifications in the sheet that are still unseen. */
    val unseenIds: Set<String>
      get() =
          days
              .flatMap { it.cards }
              .map { it.notification }
              .filterNot { it.seen }
              .map { it.id }
              .toSet()
  }
}

/** Whether something in the sheet is unseen: the care circle button then shows its dot. */
val CircleSheetUiState.hasUnseen: Boolean
  get() = this is CircleSheetUiState.Circle && unseenIds.isNotEmpty()

/**
 * What the care circle button in the Overview header points out in this state: the unseen
 * notifications' IDs as its news, so it glows when one arrives, or a "+" while nobody is in the
 * circle. Nothing while loading or after an error.
 */
val CircleSheetUiState.circleButton: CareCircleButtonState
  get() =
      when {
        this is CircleSheetUiState.NobodyYet -> CareCircleButtonState(nobodyYet = true)
        this is CircleSheetUiState.Circle && hasUnseen ->
            CareCircleButtonState(newsKey = unseenIds.sorted().joinToString(" "))
        else -> CareCircleButtonState()
      }

/**
 * The patient's boat on their lake, a hint of their care circle: warm once someone joined it, grey
 * and dashed while nobody has (people invited but not joined don't count). None while loading or
 * after an error, so it doesn't change color once the circle is read.
 */
val CircleSheetUiState.lakeBoat: BoatTone?
  get() =
      when (this) {
        is CircleSheetUiState.Circle -> if (joined.isEmpty()) BoatTone.PENDING else BoatTone.DAWN
        CircleSheetUiState.NobodyYet -> BoatTone.PENDING
        CircleSheetUiState.Loading,
        CircleSheetUiState.Error -> null
      }

/**
 * Tells the patient what their care circle did for them: the "Your circle" sheet and the dot on the
 * care circle button that opens it. It follows the signed-in account, so another account never sees
 * the previous one's circle.
 *
 * Reading the circle marks nothing seen: the Overview reads it for the button while the sheet is
 * closed. The open sheet marks what it shows seen with [markSeenWhileShown].
 *
 * @param clock the time zone the days and times are shown in, and the day the sheet calls "Today"
 * @param cleared the notifications each account cleared from the sheet, which it no longer shows
 */
class CircleSheetViewModel(
    private val notificationRepository: NotificationRepository =
        NotificationRepositoryProvider.repository,
    private val careCircleRepository: CareCircleRepository =
        CareCircleRepositoryProvider.repository,
    private val inviteRepository: CareCircleInviteRepository =
        CareCircleInviteRepositoryProvider.repository,
    private val items: ObserveCircleItems = ObserveCircleItems(),
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val cleared: ClearedNotifications = ClearedNotificationsProvider.store,
) : ViewModel() {

  private val _uiState = MutableStateFlow<CircleSheetUiState>(CircleSheetUiState.Loading)
  /**
   * What the sheet shows: [CircleSheetUiState.Loading] until every read answers, then the circle of
   * the signed-in account ([CircleSheetUiState.Circle] or [CircleSheetUiState.NobodyYet]), or
   * [CircleSheetUiState.Error] when a read fails or nobody is signed in.
   */
  val uiState: StateFlow<CircleSheetUiState> = _uiState.asStateFlow()

  private var observeJob: Job? = null

  /** What the sheet shows that is still unseen, and whose it is; `null` when it shows none. */
  private val unseenOnScreen = MutableStateFlow<UnseenOnScreen?>(null)

  /** Whose circle the sheet shows; `null` while it shows none. */
  private var shownUid: String? = null

  /** The day the sheet calls "Today", kept right by [followToday]. */
  private val today = MutableStateFlow(LocalDate.now(clock))

  init {
    observe()
  }

  /**
   * Keeps "Today" and "Yesterday" right while the sheet is shown: updates the date now, then at
   * each midnight, until the returned job is cancelled. The sheet runs it each time it comes back,
   * so a phone that slept past midnight (where a waiting timer stops) is right at once.
   */
  fun followToday(): Job = viewModelScope.launch { currentDay(clock).collect { today.value = it } }

  /**
   * Marks as seen everything the sheet shows, then each notification that arrives while it is open,
   * until the returned job is cancelled: the dot then goes. The sheet runs it while it is on
   * screen, so a notification that arrives once it is closed brings the dot back. Nothing is marked
   * while it loads or shows an error, and only the signed-in account's notifications are.
   */
  fun markSeenWhileShown(): Job = viewModelScope.launch {
    notificationRepository.markSeenWhileShown(unseenOnScreen)
  }

  /**
   * Clears [notifications] from the sheet, for the account whose circle it shows: they leave it,
   * and the dot with them. Clearing marks nothing seen: the tab that lists their item still does.
   * Does nothing while it shows no circle.
   */
  fun clear(notifications: List<CircleNotification>) {
    val uid = shownUid ?: return
    cleared.clear(uid, notifications)
  }

  /** Reads everything again after an [CircleSheetUiState.Error]. */
  fun retry() {
    observe()
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observe() {
    observeJob?.cancel()
    _uiState.value = CircleSheetUiState.Loading
    observeJob = viewModelScope.launch {
      try {
        // A new account starts again from its own data; signed out, nothing of the last one stays
        authRepository
            .observeCurrentUser()
            .map { it?.uid }
            .distinctUntilChanged()
            // Until the new account's circle is read, nothing on screen is theirs
            .onEach {
              unseenOnScreen.value = null
              shownUid = null
            }
            .flatMapLatest { uid ->
              if (uid == null) flowOf(CircleSheetUiState.Error)
              // Caught for this account only: the next one signed in still reads its own circle
              else
                  circleOf(uid)
                      .catch { emit(failed("Couldn't read the circle", it)) }
                      .onEach {
                        unseenOnScreen.value = it.unseenOf(uid)
                        shownUid = uid.takeIf { _ -> it is CircleSheetUiState.Circle }
                      }
            }
            .collect { _uiState.value = it }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _uiState.value = failed("Couldn't follow the signed-in user", e)
      }
    }
  }

  /** What of [uid]'s circle the sheet shows unseen in this state: nothing unless it shows it. */
  private fun CircleSheetUiState.unseenOf(uid: String): UnseenOnScreen? =
      (this as? CircleSheetUiState.Circle)?.let { UnseenOnScreen(uid, it.unseenIds) }

  /** A refused read: showing part of the circle would hide what failed. */
  private fun failed(message: String, e: Throwable): CircleSheetUiState {
    // The type only: a Firestore error's message can name the document path (AGENTS.md)
    Log.w(TAG, "$message: ${e.javaClass.simpleName}")
    return CircleSheetUiState.Error
  }

  private fun circleOf(uid: String): Flow<CircleSheetUiState> =
      combine(
          items(uid, notificationRepository.observeRecent(uid)).withNotesOnTheirWay(),
          careCircleRepository.observeMembers(uid),
          // An expired invitation can't be used anymore: that person isn't coming. It leaves the
          // moment it expires, even while the sheet stays open
          inviteRepository.observePendingInvites(uid).keepUntilExpired(clock::instant) {
            it.expiresAt
          },
          today,
          cleared.observe(uid),
      ) { (notifications, items), members, invites, today, cleared ->
        toUiState(
            notifications.filterNot { ClearedNotifications.key(it) in cleared },
            members,
            invites,
            items,
            today,
        )
      }

  /**
   * Marks the notes still on their way [CircleItem.NotePending]: missing, but less than
   * [NOTE_ON_ITS_WAY] after their notification; the others stay `null`, gone. Recounted the moment
   * one turns gone, so the card changes while the sheet stays open; the database sends nothing
   * then.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun Flow<Pair<List<CircleNotification>, Map<String, CircleItem?>>>.withNotesOnTheirWay():
      Flow<Pair<List<CircleNotification>, Map<String, CircleItem?>>> =
      transformLatest { (notifications, items) ->
        val missing = notifications.filter {
          it.kind == NotificationKind.NOTE_SENT && items[it.id] == null
        }
        while (true) {
          val now = clock.instant()
          val onTheirWay = missing.filter { it.createdAt + NOTE_ON_ITS_WAY > now }
          emit(notifications to items + onTheirWay.associate { it.id to CircleItem.NotePending })
          val next = onTheirWay.minOfOrNull { it.createdAt + NOTE_ON_ITS_WAY } ?: break
          delay(Duration.between(now, next).toMillis().coerceAtLeast(1))
        }
      }

  private fun toUiState(
      notifications: List<CircleNotification>,
      members: List<CareCircleMember>,
      invites: List<CareCircleInvite>,
      items: Map<String, CircleItem?>,
      today: LocalDate,
  ): CircleSheetUiState {
    // A deletion shows once its item is gone from the phone: until then, the phone hasn't
    // received the deletion yet
    val shown = notifications.filter {
      it.kind.action != NotificationAction.DELETED || items[it.id] == null
    }
    if (members.isEmpty() && invites.isEmpty() && shown.isEmpty()) {
      return CircleSheetUiState.NobodyYet
    }
    val days =
        shown
            .groupBy { it.createdAt.atZone(clock.zone).toLocalDate() }
            .map { (date, sameDay) ->
              CircleDay(
                  date,
                  sameDay.map {
                    CircleCard(it, it.createdAt.atZone(clock.zone).toLocalTime(), items[it.id])
                  },
              )
            }
    return CircleSheetUiState.Circle(
        joined = members.map { it.firstName },
        invited = invites.map { it.details.firstName },
        today = today,
        days = days,
    )
  }

  private companion object {
    const val TAG = "CircleSheetViewModel"
  }
}
