// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.directory

import androidx.annotation.StringRes

/**
 * One contact or support program of the Help & contacts page: what it is for and how to reach it.
 * The words are string resources, so they show in the phone's language; the phone number, email and
 * address are the same in every language.
 *
 * @property id identifies the entry, the same in every language
 * @property group the part of the page it belongs to
 * @property name what the service is called
 * @property purpose what it is for, in a sentence
 * @property phone the number Call dials, as written in the verified list, or `null` when it has
 *   none
 * @property phoneNote what to know before calling, e.g. that it is by appointment, or `null`
 * @property email the address to write to, or `null`
 * @property address where to go, or `null`
 * @property hours when it can be reached, or `null`
 */
data class DirectoryEntry(
    val id: String,
    val group: DirectoryGroup,
    @StringRes val name: Int,
    @StringRes val purpose: Int,
    val phone: String? = null,
    @StringRes val phoneNote: Int? = null,
    val email: String? = null,
    val address: String? = null,
    @StringRes val hours: Int? = null,
)

/** The parts of the Help & contacts page, in the order it shows them: emergencies first. */
enum class DirectoryGroup {
  /** A danger to life or health, right now. */
  EMERGENCY,
  /** The Ligue genevoise contre le cancer's support for people with cancer and their relatives. */
  LIGUE_GENEVOISE,
  /** The Ligue suisse contre le cancer's support, for the whole country. */
  LIGUE_SUISSE,
}
