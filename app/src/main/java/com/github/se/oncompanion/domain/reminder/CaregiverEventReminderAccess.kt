// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.domain.carecircle.*
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*
import java.time.Clock
import java.time.LocalDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

/**
 * Resolves confirmed shared event identities without retaining patient content in a tap request.
 *
 * @property auth identifies the signed-in caregiver
 * @param profiles supplies the account role
 * @param circle verifies membership and Events sharing
 * @property circles supplies the followed patient's recorded name
 * @property preferences supplies per-patient Events choices
 * @property registrations verifies the patient's registration confirmation
 * @property events checks that an event still exists and has not started before delivery
 * @property clock supplies device-local time for delivery eligibility
 */
class CaregiverEventReminderAccess(
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    circle: CareCircleRepository = CareCircleRepositoryProvider.repository,
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val registrations: EventRegistrationRepository =
        EventRegistrationRepositoryProvider.repository,
    private val events: EventRepository = EventRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
  private val access = ResolveSectionAccess(ResolveCareCircleAccess(auth, circle, profiles), auth)

  /** Checks [owner]'s [item]; [delivery] also requires preferences and an upcoming event. */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun observe(owner: String, item: String, delivery: Boolean = false): Flow<JoinedCareCircle?> {
    val patient = patientOf(item) ?: return flowOf(null)
    if (patient == owner) return flowOf(null)
    return combine(
            access(CarePermission.EVENTS, patient),
            circles.observeJoinedCircles(owner),
            if (delivery) preferences.observeFollowed(owner) else flowOf(emptyMap()),
        ) { grant, followed, choices ->
          followed.circles
              .find { it.patientUid == patient }
              ?.takeIf {
                auth.currentUser?.uid == owner &&
                    grant is SectionAccess.Readable &&
                    (!delivery || choices[patient]?.events == true)
              }
        }
        .flatMapLatest { followed ->
          // Registration data is private: read it only after Events access is confirmed.
          if (followed == null) flowOf(null)
          else
              combine(
                  registrations.observeRegistration(patient, item.substringAfter('/')),
                  if (delivery)
                      events.observeEvent(item.substringAfter('/')).map { lookup ->
                        lookup is EventLookup.Found &&
                            lookup.event.startDateTime > LocalDateTime.now(clock)
                      }
                  else flowOf(true),
              ) { registration, eligible ->
                followed.takeIf {
                  registration != null && eligible && auth.currentUser?.uid == owner
                }
              }
        }
        .distinctUntilChanged()
  }

  companion object {
    /** Returns the patient in a well-formed [item] encoded as patient/event. */
    fun patientOf(item: String): String? =
        item.split('/').takeIf { it.size == 2 && it.none(String::isBlank) }?.first()
  }
}
