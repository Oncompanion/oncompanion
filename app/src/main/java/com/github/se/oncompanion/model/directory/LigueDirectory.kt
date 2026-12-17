// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.directory

import com.github.se.oncompanion.R
import java.time.LocalDate
import java.time.LocalTime

/**
 * The Ligue's emergency contacts and support programs, shipped with the app so the Help & contacts
 * page works offline from its first visit. It copies `docs/ligue-directory.md`, the list checked on
 * each service's official page: a change starts there, then reaches this list in the same pull
 * request, and phones get it with the next release.
 */
object LigueDirectory {
  /** The day every entry was last checked on its official page. */
  val checkedOn: LocalDate = LocalDate.of(2026, 12, 12)

  private const val LIGUE_PHONE = "022 322 13 33"
  private const val LIGUE_EMAIL = "info@lgc.ch"
  private const val LIGUE_ADDRESS = "Rue Sautter 29, 1205 Genève"
  private val LIGUE_HOURS = listOf(at(9), at(17, 30))

  private fun at(hour: Int, minute: Int = 0): LocalTime = LocalTime.of(hour, minute)

  /** Every entry, emergencies first, in the order the page shows them. */
  val entries: List<DirectoryEntry> =
      listOf(
          // Emergencies
          DirectoryEntry(
              "ambulance",
              DirectoryGroup.EMERGENCY,
              R.string.directory_ambulance,
              R.string.directory_ambulance_purpose,
              phone = "144",
              hours = DirectoryText(R.string.directory_hours_always),
              callStandsOut = true,
          ),
          DirectoryEntry(
              "tox-info",
              DirectoryGroup.EMERGENCY,
              R.string.directory_tox_info,
              R.string.directory_tox_info_purpose,
              phone = "145",
              hours = DirectoryText(R.string.directory_hours_always),
              callStandsOut = true,
          ),
          DirectoryEntry(
              "main-tendue",
              DirectoryGroup.EMERGENCY,
              R.string.directory_main_tendue,
              R.string.directory_main_tendue_purpose,
              phone = "143",
              phoneNote =
                  DirectoryText(R.string.directory_main_tendue_english, listOf(at(18), at(23))),
              hours = DirectoryText(R.string.directory_hours_always),
              callStandsOut = true,
          ),
          DirectoryEntry(
              "hug-emergencies",
              DirectoryGroup.EMERGENCY,
              R.string.directory_hug_emergencies,
              R.string.directory_hug_emergencies_purpose,
              phone = "022 372 81 20",
              phoneNote = DirectoryText(R.string.directory_hug_emergencies_call_144),
              address = "Rue Gabrielle-Perret-Gentil 2, 1205 Genève",
              hours = DirectoryText(R.string.directory_hours_always),
          ),
          // Ligue genevoise contre le cancer
          DirectoryEntry(
              "ligue-genevoise",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_ligue_genevoise,
              R.string.directory_ligue_genevoise_purpose,
              phone = LIGUE_PHONE,
              email = LIGUE_EMAIL,
              address = LIGUE_ADDRESS,
              hours = DirectoryText(R.string.directory_hours_ligue_phone, LIGUE_HOURS),
          ),
          DirectoryEntry(
              "drop-in",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_drop_in,
              R.string.directory_drop_in_purpose,
              address = LIGUE_ADDRESS,
              hours = DirectoryText(R.string.directory_drop_in_hours, listOf(at(13, 30), at(17))),
          ),
          DirectoryEntry(
              "nurse-consultation",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_nurse_consultation,
              R.string.directory_nurse_consultation_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_by_appointment),
              hours = DirectoryText(R.string.directory_hours_ligue, LIGUE_HOURS),
          ),
          DirectoryEntry(
              "after-cancer",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_after_cancer,
              R.string.directory_after_cancer_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_by_appointment),
          ),
          DirectoryEntry(
              "intimacy",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_intimacy,
              R.string.directory_intimacy_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_by_appointment),
          ),
          DirectoryEntry(
              "social-support",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_social_support,
              R.string.directory_social_support_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_social_support_when),
          ),
          DirectoryEntry(
              "financial-support",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_financial_support,
              R.string.directory_financial_support_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_by_appointment),
          ),
          DirectoryEntry(
              "family-mediation",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_family_mediation,
              R.string.directory_family_mediation_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_family_mediation_where),
          ),
          DirectoryEntry(
              "domilys",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_domilys,
              R.string.directory_domilys_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_domilys_who),
          ),
          DirectoryEntry(
              "talking-groups",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_talking_groups,
              R.string.directory_talking_groups_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_talking_groups_sign_up),
              email = LIGUE_EMAIL,
              hours = DirectoryText(R.string.directory_talking_groups_hours),
          ),
          DirectoryEntry(
              "relatives-group",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_relatives_group,
              R.string.directory_relatives_group_purpose,
              phone = LIGUE_PHONE,
              phoneNote = DirectoryText(R.string.directory_relatives_group_where),
              email = LIGUE_EMAIL,
              address = LIGUE_ADDRESS,
              hours =
                  DirectoryText(
                      R.string.directory_relatives_group_hours,
                      listOf(at(13, 30), at(15)),
                  ),
          ),
          DirectoryEntry(
              "hospital-nurses",
              DirectoryGroup.LIGUE_GENEVOISE,
              R.string.directory_hospital_nurses,
              R.string.directory_hospital_nurses_purpose,
              phone = LIGUE_PHONE,
              email = LIGUE_EMAIL,
              hours = DirectoryText(R.string.directory_hospital_nurses_hours),
          ),
          // Ligue suisse contre le cancer
          DirectoryEntry(
              "infocancer",
              DirectoryGroup.LIGUE_SUISSE,
              R.string.directory_infocancer,
              R.string.directory_infocancer_purpose,
              phone = "0800 11 88 11",
              phoneNote = DirectoryText(R.string.directory_infocancer_free),
              email = "infocancer@liguecancer.ch",
              hours = DirectoryText(R.string.directory_infocancer_hours, listOf(at(10), at(18))),
          ),
      )
}
