// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.user

import com.github.se.oncompanion.model.cancer.CancerType
import java.time.Instant
import java.time.LocalDate

/** What the user chose during onboarding: a patient, or a caregiver who supports one. */
enum class Role {
  PATIENT,
  CAREGIVER,
}

/**
 * A user's profile, stored at `/users/{uid}`. It is created at the end of onboarding, so a user
 * without a profile hasn't finished onboarding yet.
 *
 * @property uid the Firebase Auth user ID, also the document ID
 * @property role chosen during onboarding; it can't change afterwards
 * @property firstName required, see [isValid]
 * @property familyName optional
 * @property cancerType optional: a picked [CancerType]'s key (its constant name), or the text the
 *   user typed
 * @property hospital optional hospital name, including manually entered text
 * @property createdAt set by the server when the profile is created; `null` before that
 * @property dateOfBirth optional calendar day, never in the future, see [isValid]
 */
data class UserProfile(
    val uid: String,
    val role: Role,
    val firstName: String,
    val familyName: String? = null,
    val cancerType: String? = null,
    val createdAt: Instant? = null,
    val hospital: String? = null,
    val dateOfBirth: LocalDate? = null,
) {
  /**
   * Whether the profile satisfies the same constraints as the Firestore security rules.
   *
   * @param today the current day where the phone is: a date of birth after it is refused. The rules
   *   accept any day already started somewhere on Earth, so they never refuse what this accepts.
   */
  fun isValid(today: LocalDate = LocalDate.now()): Boolean =
      uid.isNotBlank() &&
          firstName.isNotBlank() &&
          firstName.length <= MAX_NAME_LENGTH &&
          (familyName == null || familyName.length <= MAX_NAME_LENGTH) &&
          (cancerType == null || cancerType.length <= MAX_CANCER_TYPE_LENGTH) &&
          (hospital == null || hospital.length <= MAX_HOSPITAL_LENGTH) &&
          (dateOfBirth == null || !dateOfBirth.isAfter(today))

  companion object {
    /** Keep in sync with `firestore.rules`. */
    const val MAX_NAME_LENGTH = 50
    /** Keep in sync with `firestore.rules`. */
    const val MAX_CANCER_TYPE_LENGTH = 100
    /** Keep in sync with `firestore.rules`; hospital is optional. */
    const val MAX_HOSPITAL_LENGTH = 100
  }
}
