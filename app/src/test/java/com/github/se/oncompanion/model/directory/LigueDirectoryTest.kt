// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.directory

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests of [LigueDirectory]: each entry matches its own row of the verified list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LigueDirectoryTest {
  // Unit tests run from the app module, beside the repository's docs
  private val verified = File("../docs/ligue-directory.md").readText()

  /** The verified list's table rows under each `## ` heading, keyed by the heading. */
  private fun rows(): Map<String, List<String>> {
    val sections = mutableMapOf<String, MutableList<String>>()
    var heading = ""
    for (line in verified.lines()) {
      if (line.startsWith("## ")) heading = line.removePrefix("## ")
      else if (line.startsWith("| ") && !line.startsWith("| Name")) {
        sections.getOrPut(heading) { mutableListOf() }.add(line)
      }
    }
    return sections
  }

  @Test
  fun everyEntryOfTheVerifiedList_isInTheApp_emergenciesFirst() {
    val entries = LigueDirectory.entries
    assertEquals(entries.size, entries.map { it.id }.toSet().size)
    assertEquals(entries.sortedBy { it.group.ordinal }, entries)
    val headings =
        mapOf(
            DirectoryGroup.EMERGENCY to "Emergency contacts",
            DirectoryGroup.LIGUE_GENEVOISE to "Support from the Ligue genevoise contre le cancer",
            DirectoryGroup.LIGUE_SUISSE to "Support from the Ligue suisse contre le cancer",
        )
    val rows = rows()
    for ((group, heading) in headings) {
      assertEquals(heading, rows.getValue(heading).size, entries.count { it.group == group })
    }
  }

  @Test
  fun everyNumberEmailAndAddress_isOnItsOwnRowOfTheVerifiedList_andTheCheckDateMatches() {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val rows = rows().values.flatten()
    // A phone number as the list writes it: **144**, or 0 then groups of digits
    val aNumber = Regex("""\*\*\d{3}\*\*|\b0\d{2,3}( \d{2,3}){2,3}\b""")
    for (entry in LigueDirectory.entries) {
      // The row whose name is the entry's English one, so a detail can't come from another row
      val row = rows.single { it.removePrefix("| ").startsWith(app.getString(entry.name)) }
      val howToReach = row.split(" | ")[2]
      for (detail in listOfNotNull(entry.phone, entry.email, entry.address)) {
        // Whole numbers only, so 022 322 13 3 doesn't pass as 022 322 13 33
        val whole = Regex("""(?<![\d\w])${Regex.escape(detail)}(?![\d\w])""")
        assertTrue("${entry.id}: $detail", whole.containsMatchIn(howToReach))
      }
      // An entry without a number in the app has none in the list either
      assertEquals(entry.id, aNumber.containsMatchIn(howToReach), entry.phone != null)
      // Call dials it: digits, in the groups the list writes them in
      entry.phone?.let { assertTrue(it, Regex("\\d+( \\d+)*").matches(it)) }
    }
    val checked = LigueDirectory.checkedOn.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    val dates = rows().values.flatten().map { it.trimEnd('|', ' ').substringAfterLast("| ") }
    assertEquals(setOf(checked), dates.toSet())
  }

  @Test
  fun everyTimeOfDay_isOnItsOwnRowOfTheVerifiedList() {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val rows = rows().values.flatten()
    // A range as the list writes it: "9 am to 5:30 pm", or "1:30 to 5 pm" when both are pm
    val range = Regex("""\b(\d{1,2})(?::(\d{2}))?(?: (am|pm))? to (\d{1,2})(?::(\d{2}))? (am|pm)""")
    for (entry in LigueDirectory.entries) {
      val row = rows.single { it.removePrefix("| ").startsWith(app.getString(entry.name)) }
      val listed =
          range
              .findAll(row.split(" | ")[3])
              .flatMap {
                val (fromHour, fromMinute, fromHalf, toHour, toMinute, toHalf) = it.destructured
                sequenceOf(
                    timeOf(fromHour, fromMinute, fromHalf.ifEmpty { toHalf }),
                    timeOf(toHour, toMinute, toHalf),
                )
              }
              .toList()
      val inApp = listOfNotNull(entry.phoneNote, entry.hours).flatMap { it.times }
      assertEquals(entry.id, listed, inApp)
    }
  }

  /** The time the list writes as [hour], [minute] (empty for o'clock) and [half], am or pm. */
  private fun timeOf(hour: String, minute: String, half: String): LocalTime =
      LocalTime.of(hour.toInt() % 12 + if (half == "pm") 12 else 0, minute.ifEmpty { "0" }.toInt())

  // Lint's MissingTranslation checks that each text has its French version: Robolectric falls back
  // to English, so this test can't
  @Test
  fun everyEntryHasANameOfItsOwn_inEnglishAndInFrench() {
    val app = ApplicationProvider.getApplicationContext<Context>()
    for (language in listOf("en", "fr")) {
      val config = Configuration(app.resources.configuration).apply { setLocale(Locale(language)) }
      val context = app.createConfigurationContext(config)
      val names = mutableSetOf<String>()
      for (entry in LigueDirectory.entries) {
        val words =
            listOfNotNull(entry.name, entry.purpose, entry.phoneNote?.text, entry.hours?.text)
        for (id in words) assertTrue(entry.id, context.getString(id).isNotBlank())
        names += context.getString(entry.name)
      }
      // Two entries never share a name, so each can be told apart on the page
      assertEquals(language, LigueDirectory.entries.size, names.size)
    }
  }
}
