// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleMembership
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.carecircle.LastOpened
import com.github.se.oncompanion.model.carecircle.LastOpenedProvider
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.ui.common.boatInitial
import com.github.se.oncompanion.ui.overview.LatestEntry
import com.github.se.oncompanion.ui.overview.toLatestEntry
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * A patient the caregiver follows.
 *
 * @property uid the patient's uid
 * @property firstName the patient's first name, as copied when the caregiver joined
 * @property sharedSections what the patient lets this caregiver see
 * @property joinedAt when the caregiver joined their circle, by the server's clock; `null` until
 *   the server has the join
 */
data class FollowedPatient(
    val uid: String,
    val firstName: String,
    val sharedSections: Set<CarePermission>,
    val joinedAt: Instant? = null,
)

/** What a followed person did last, as "Whose care?" says it under their name. */
sealed interface LatestNews {
  /** Tells it apart from the person's other news, for [WhoseCareUiState.newsKey]. */
  val id: String
  /** When it was done, by the server's clock, in the caregiver's time zone. */
  val at: LocalDateTime

  /**
   * A journal entry they logged that the caregiver didn't write.
   *
   * @property entry the entry, its [LatestEntry.at] when it was logged
   */
  data class Logged(val entry: LatestEntry) : LatestNews {
    override val id: String
      get() = "entry/${entry.entry.id}"

    override val at: LocalDateTime
      get() = entry.at
  }

  /**
   * Their answer to a prescription the caregiver added.
   *
   * @property prescriptionId the prescription answered
   * @property accepted whether they accepted it; rejected it otherwise
   */
  data class Answered(
      val prescriptionId: String,
      val accepted: Boolean,
      override val at: LocalDateTime,
  ) : LatestNews {
    override val id: String
      get() = "answer/$prescriptionId"
  }
}

/**
 * What a followed person did last, as "Whose care?" says it under their name.
 *
 * @property latest the newer of their latest journal entry that the caregiver didn't write and
 *   their latest answer to a prescription the caregiver added
 * @property isNew whether they did it after the caregiver last had their day open, or, before they
 *   ever had it open, after the caregiver joined their circle
 */
data class PatientNews(val latest: LatestNews, val isNew: Boolean)

/**
 * What "Whose care?" shows.
 *
 * @property patients the patients the caregiver follows, sorted by first name
 * @property isLoading true until the list arrives
 * @property hasError true if it couldn't be loaded; Retry can then work
 * @property isSignedOut true when nobody is signed in anymore (e.g. the session expired): Retry
 *   can't work, the caregiver has to sign in again
 * @property isConfirmed true when the server confirmed whether the caregiver is in each circle. An
 *   empty list only means they follow nobody once it is confirmed: right after joining again, the
 *   device can still remember the removal, a patient who can't be read isn't known either, and an
 *   empty list of circles from the cache may miss one joined on another phone
 * @property news what each person who shares their journal or prescriptions did last, by uid;
 *   nobody else has one
 * @property today the caregiver's day, for "Yesterday" in the news
 */
data class WhoseCareUiState(
    val patients: List<FollowedPatient> = emptyList(),
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val isSignedOut: Boolean = false,
    val isConfirmed: Boolean = false,
    val news: Map<String, PatientNews> = emptyMap(),
    val today: LocalDate? = null,
) {
  /**
   * Which entries are new, as one key that changes when another one arrives, so the header's button
   * glows once for each; `null` when nothing is.
   */
  val newsKey: String?
    get() =
        news
            .filterValues { it.isNew }
            .map { (uid, news) -> "$uid/${news.latest.id}" }
            .sorted()
            .joinToString(" ")
            .ifEmpty { null }

  /** Whether someone logged something since the caregiver last had their day open. */
  val hasNew: Boolean
    get() = newsKey != null

  /**
   * Who sails behind [shownUid] on the caregiver's lake: the one with something new first, then by
   * first name, so the boat behind is the one most worth a tap. Nobody while the list is loading or
   * can't be read: only the person shown sails then.
   */
  fun lakeBoats(shownUid: String): LakeBoats {
    if (isLoading || hasError) return LakeBoats()
    val others =
        patients
            .filter { it.uid != shownUid }
            .sortedByDescending { news[it.uid]?.isNew == true } // stable: by name otherwise
    return LakeBoats(
        back = others.getOrNull(0),
        far = others.getOrNull(1),
        more = (others.size - 1).coerceAtLeast(0),
        letters = sailLetters(),
    )
  }

  /**
   * What each person's sail says, by uid: their initial, or the first two letters of their first
   * name when someone else followed has the same initial (Anne and Alex sail as "AN" and "AL"), so
   * two boats never look alike.
   */
  private fun sailLetters(): Map<String, String> {
    val initials = patients.associate { it.uid to boatInitial(it.firstName) }
    val shared = initials.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    return patients.associate { patient ->
      val initial = initials.getValue(patient.uid)
      patient.uid to
          if (initial in shared) patient.firstName.trim().take(2).uppercase() else initial
    }
  }
}

/**
 * Who sails behind the person shown on the caregiver's lake (design: M3, "Overview · Caregiver ·
 * Whose care? · Anne's day · Three people").
 *
 * @property back the next person, on their own boat: tapping it shows their day
 * @property far the one after, on the small far boat that opens "Whose care?", standing for [more]
 *   people: them and everyone without a boat
 * @property letters what each person's sail says, by uid; one letter for anyone missing
 */
data class LakeBoats(
    val back: FollowedPatient? = null,
    val far: FollowedPatient? = null,
    val more: Int = 0,
    val letters: Map<String, String> = emptyMap(),
) {
  /** What the sail of [uid], called [firstName], says. */
  fun lettersOf(uid: String, firstName: String): String = letters[uid] ?: boatInitial(firstName)
}

/**
 * Lists the patients a caregiver follows, with what each one shares with them, so they can choose
 * whose care to look at. The sections come from the caregiver's own member document in each
 * patient's circle, which a caregiver can read; a patient who removed them is left out.
 *
 * For each person who shares their journal, it also follows what they logged last, and for each who
 * shares their prescriptions, when they last accepted or rejected one this caregiver added. The
 * newer of the two is their news, new when done after the caregiver last had their day open
 * ([show]), as [lastOpened] remembers on every phone of theirs, or after they joined the person's
 * circle when they never had it open. Only the server's times are compared, never the phone's
 * clock, which can be behind or ahead.
 */
class WhoseCareViewModel(
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val inviteRepository: CareCircleInviteRepository =
        CareCircleInviteRepositoryProvider.repository,
    private val circleRepository: CareCircleRepository = CareCircleRepositoryProvider.repository,
    private val symptomRepository: SymptomRepository = SymptomRepositoryProvider.repository,
    private val medicationRepository: MedicationRepository =
        MedicationRepositoryProvider.repository,
    private val lastOpened: LastOpened = LastOpenedProvider.store,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {

  private val _uiState = MutableStateFlow(WhoseCareUiState())
  val uiState: StateFlow<WhoseCareUiState> = _uiState.asStateFlow()

  private var observation: Job? = null
  private var newsObservation: Job? = null

  /** The person whose day the caregiver has open, if any: what they log is seen at once. */
  private val shown = MutableStateFlow<String?>(null)

  /** When each person's news was done, by the server's clock. */
  @Volatile private var latestLogged: Map<String, Instant> = emptyMap()

  init {
    load()
  }

  /** Starts (or, after an error, restarts) observing the followed patients. */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun load() {
    observation?.cancel()
    newsObservation?.cancel()
    _uiState.update { it.copy(isLoading = true, hasError = false, isSignedOut = false) }
    val uid = authRepository.currentUser?.uid
    if (uid == null) {
      // Still loading on screen until the caregiver is sent to sign in
      _uiState.update { it.copy(isSignedOut = true) }
      return
    }
    observation = viewModelScope.launch {
      inviteRepository
          .observeJoinedCircles(uid)
          // An empty list from the cache only: maybe a circle this phone doesn't know about yet.
          // Otherwise where the list came from doesn't matter: each patient answers for itself
          .map { it.circles to (it.circles.isEmpty() && it.isFromCache) }
          .distinctUntilChanged()
          .flatMapLatest { (circles, emptyFromCache) ->
            followed(circles, uid).map { answers -> answers to emptyFromCache }
          }
          .catch { e ->
            if (e is CancellationException) throw e
            Log.e(TAG, "Failed to load the followed patients", e)
            _uiState.update { it.copy(isLoading = false, hasError = true) }
          }
          .collect { (answers, emptyFromCache) ->
            _uiState.update {
              it.copy(
                  patients =
                      answers
                          .filterIsInstance<Answer.Followed>()
                          .map { answer -> answer.patient }
                          .sortedBy { patient -> patient.firstName.lowercase() },
                  isLoading = false,
                  isConfirmed =
                      !emptyFromCache && answers.none { answer -> answer == Answer.Unknown },
              )
            }
          }
    }
    newsObservation = viewModelScope.launch { observeNews(uid) }
  }

  /**
   * The caregiver now has [patientUid]'s day open, or none with `null`: what that person did until
   * now is seen. What they do while it stays open is seen as it arrives.
   */
  fun show(patientUid: String?) {
    shown.value = patientUid
    val caregiverUid = authRepository.currentUser?.uid ?: return
    val loggedAt = patientUid?.let { latestLogged[it] } ?: return
    lastOpened.markOpened(caregiverUid, patientUid, loggedAt)
  }

  /** Follows what each person did last that the caregiver may not have seen, and if it is new. */
  @OptIn(ExperimentalCoroutinesApi::class)
  private suspend fun observeNews(caregiverUid: String) {
    val latest =
        _uiState
            .map { state ->
              state.patients.filter { it.sharedSections.any(NEWS_SECTIONS::contains) }
            }
            .distinctUntilChanged()
            .flatMapLatest { sharing ->
              if (sharing.isEmpty()) flowOf(emptyMap())
              else
                  combine(
                      sharing.map { p ->
                        latestOf(p, caregiverUid).map {
                          p.uid to it?.let { item -> Latest(item, p) }
                        }
                      }
                  ) {
                    it.mapNotNull { (uid, latest) -> latest?.let { uid to latest } }.toMap()
                  }
            }
    val opened: Flow<Map<String, Instant>?> =
        lastOpened
            .observe(caregiverUid)
            .map<Map<String, Instant>, Map<String, Instant>?> { it }
            .catch { e ->
              if (e is CancellationException) throw e
              // Unknown: nothing shows as new rather than everything
              Log.w(TAG, "Couldn't read when the days were last opened", e)
              emit(null)
            }
    combine(latest, opened, shown) { news, openedAt, shownUid ->
          latestLogged = news.mapValues { (_, latest) -> latest.item.at }
          seeNews(caregiverUid, news, openedAt, shownUid)
          news.mapValues { (uid, latest) ->
            // Before their day was ever open: what they did since the caregiver joined
            val since = openedAt?.let { it[uid] ?: latest.patient.joinedAt }
            PatientNews(
                latest.item.toNews(zoneId),
                isNew = uid != shownUid && since != null && latest.item.at.isAfter(since),
            )
          }
        }
        .collect { news ->
          _uiState.update { it.copy(news = news, today = LocalDate.now(clock.withZone(zoneId))) }
        }
  }

  /**
   * Remembers as seen, at the server's time of the entry, what the caregiver didn't miss: what the
   * person whose day is open logs, and, while the server doesn't have the join yet, what someone
   * logged before the phone first heard of them, so following someone doesn't start with a dot.
   */
  private fun seeNews(
      caregiverUid: String,
      news: Map<String, Latest>,
      openedAt: Map<String, Instant>?,
      shownUid: String?,
  ) {
    if (openedAt == null) return
    news.forEach { (uid, latest) ->
      val since = openedAt[uid]
      val loggedAt = latest.item.at
      val firstHeardOf = since == null && latest.patient.joinedAt == null
      if (firstHeardOf || (uid == shownUid && (since == null || loggedAt.isAfter(since)))) {
        lastOpened.markOpened(caregiverUid, uid, loggedAt)
      }
    }
  }

  /** A person's news, with who they are. */
  private data class Latest(val item: NewsItem, val patient: FollowedPatient)

  /**
   * The newer of what [patient] logged and answered that [caregiverUid] may not have seen, from the
   * sections they share, live.
   */
  private fun latestOf(patient: FollowedPatient, caregiverUid: String): Flow<NewsItem?> {
    val shares = patient.sharedSections
    val logged =
        if (CarePermission.SYMPTOMS in shares) loggedBy(patient.uid, caregiverUid) else flowOf(null)
    val answered =
        if (CarePermission.PRESCRIPTIONS in shares) answeredBy(patient.uid, caregiverUid)
        else flowOf(null)
    return combine(logged, answered, ::newer).distinctUntilChanged()
  }

  /** [patientUid]'s newest entry that [caregiverUid] didn't write, live; none if unreadable. */
  private fun loggedBy(patientUid: String, caregiverUid: String): Flow<NewsItem?> =
      symptomRepository
          .observeSymptoms(patientUid)
          .map { entries ->
            entries
                .filter { it.addedBy != caregiverUid }
                .maxByOrNull { it.loggedAt }
                ?.let(NewsItem::Entry)
          }
          .catch { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "Couldn't read what $patientUid logged; no news", e)
            emit(null)
          }

  /**
   * [patientUid]'s newest answer to a prescription [caregiverUid] added, accepted or rejected,
   * live; none if unreadable, or answered before answers were timed. The kept and the rejected
   * prescriptions are read apart, so one that can't be read leaves the other's answers.
   */
  private fun answeredBy(patientUid: String, caregiverUid: String): Flow<NewsItem?> =
      combine(
          medicationRepository.observePrescriptions(patientUid).orNoneIfUnreadable(),
          medicationRepository
              .observeRejectedPrescriptions(patientUid, caregiverUid)
              .orNoneIfUnreadable(),
      ) { kept, rejected ->
        (kept + rejected)
            .filter { it.addedBy == caregiverUid }
            .mapNotNull(::answerTo)
            .maxByOrNull { it.at }
      }

  /** These prescriptions, or none once they can't be read. */
  private fun Flow<List<Prescription>>.orNoneIfUnreadable(): Flow<List<Prescription>> = catch { e ->
    if (e is CancellationException) throw e
    // The type only: a Firestore error's message can name the document path (AGENTS.md)
    Log.w(TAG, "Couldn't read some prescriptions; no answer from them: ${e.javaClass.simpleName}")
    emit(emptyList())
  }

  /** What each circle's patient answers about [caregiverUid], live. */
  private fun followed(circles: List<JoinedCareCircle>, caregiverUid: String): Flow<List<Answer>> =
      if (circles.isEmpty()) flowOf(emptyList())
      else combine(circles.map { patientOf(it, caregiverUid) }) { it.toList() }

  /**
   * Whether [circle]'s patient still has the caregiver in their circle, with what they share. A
   * patient whose answer isn't known (not confirmed by the server, or unreadable) is left out of
   * the list, but doesn't count as a removal.
   */
  private fun patientOf(circle: JoinedCareCircle, caregiverUid: String): Flow<Answer> =
      circleRepository
          .observeMembership(circle.patientUid, caregiverUid)
          .map { membership ->
            when (membership) {
              is CareCircleMembership.Member ->
                  Answer.Followed(
                      FollowedPatient(
                          circle.patientUid,
                          circle.patientFirstName,
                          membership.member.permissions,
                          circle.joinedAt,
                      )
                  )
              CareCircleMembership.NotMember -> Answer.Removed
              CareCircleMembership.Unconfirmed -> Answer.Unknown
            }
          }
          .catch { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "Couldn't read the access to ${circle.patientUid}; left out", e)
            emit(Answer.Unknown)
          }

  /** What one patient answers: still followed, removed the caregiver, or not known yet. */
  private sealed interface Answer {
    data class Followed(val patient: FollowedPatient) : Answer

    data object Removed : Answer

    data object Unknown : Answer
  }

  private companion object {
    const val TAG = "WhoseCareViewModel"
    /** The sections whose news "Whose care?" says. */
    val NEWS_SECTIONS = setOf(CarePermission.SYMPTOMS, CarePermission.PRESCRIPTIONS)
  }
}

/** Something a followed person did, at the server's time. */
private sealed interface NewsItem {
  val at: Instant

  data class Entry(val entry: SymptomEntry) : NewsItem {
    override val at: Instant
      get() = entry.loggedAt
  }

  data class Answer(val prescriptionId: String, val accepted: Boolean, override val at: Instant) :
      NewsItem
}

/** The newer of [logged] and [answered]. */
private fun newer(logged: NewsItem?, answered: NewsItem?): NewsItem? =
    listOfNotNull(logged, answered).maxByOrNull { it.at }

/** The patient's answer to [prescription], once the server timed it. */
private fun answerTo(prescription: Prescription): NewsItem.Answer? =
    prescription.answeredAt?.let { NewsItem.Answer(prescription.id, !prescription.isRejected, it) }

/** This news as "Whose care?" says it, in [zoneId]. */
private fun NewsItem.toNews(zoneId: ZoneId): LatestNews =
    when (this) {
      is NewsItem.Entry ->
          LatestNews.Logged(
              entry.toLatestEntry(zoneId).copy(at = LocalDateTime.ofInstant(entry.loggedAt, zoneId))
          )
      is NewsItem.Answer ->
          LatestNews.Answered(prescriptionId, accepted, LocalDateTime.ofInstant(at, zoneId))
    }

/** When it was logged: the server's time once it has it, when it was felt until then. */
private val SymptomEntry.loggedAt: Instant
  get() = createdAt ?: occurredAt
