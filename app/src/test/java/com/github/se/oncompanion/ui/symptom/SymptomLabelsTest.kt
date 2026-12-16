// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Tests of how symptoms are named on screen: their labels, the titles of an entry, the strength
 * question and the day labels, in English and French.
 */
@RunWith(AndroidJUnit4::class)
class SymptomLabelsTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val fatigue =
      SymptomEntry(types = listOf(SymptomType.FATIGUE), intensity = 3, occurredAt = Instant.EPOCH)

  @Test
  fun everyTypeHasItsOwnLabel() {
    val labels = SymptomType.entries.map { context.getString(it.label) }

    assertEquals(
        listOf(
            "Fatigue",
            "Nausea",
            "Pain",
            "Fever",
            "Headache",
            "Loss of appetite",
            "Sleep problems",
            "Breathlessness",
            "Other",
        ),
        labels,
    )
  }

  @Test
  fun aLoggedSymptomsIcon_isItsCheckInIcon_butOtherTakesTheGenericOne() {
    assertEquals(R.drawable.ic_symptoms, SymptomType.OTHER.entryIcon)
    assertEquals(R.drawable.ic_symptom_fatigue, SymptomType.FATIGUE.entryIcon)
    for (type in SymptomType.entries - SymptomType.OTHER) {
      assertEquals(type.name, type.icon, type.entryIcon)
    }
  }

  @Test
  fun everySeverityHasItsOwnLabel() {
    assertEquals(
        listOf("Mild", "Moderate", "Severe"),
        Severity.entries.map { context.getString(it.label) },
    )
  }

  @Test
  fun title_ofAListedType_isItsLabel() {
    composeTestRule.setContent { Text(fatigue.title()) }
    composeTestRule.onNodeWithText("Fatigue").assertExists()
  }

  @Test
  fun title_ofSeveralSymptoms_listsTheirLabelsInOrder() {
    composeTestRule.setContent {
      Text(fatigue.copy(types = listOf(SymptomType.HEADACHE, SymptomType.FATIGUE)).title())
    }
    composeTestRule.onNodeWithText("Headache, Fatigue").assertExists()
  }

  @Test
  fun title_ofOther_isItsName_orOtherWithoutOne() {
    val other = fatigue.copy(types = listOf(SymptomType.FATIGUE, SymptomType.OTHER))
    composeTestRule.setContent {
      Column {
        Text(other.copy(otherName = "Hiccups").title())
        Text(other.copy(notes = "Hiccups").title())
      }
    }
    composeTestRule.onNodeWithText("Fatigue, Hiccups").assertExists()
    composeTestRule.onNodeWithText("Fatigue, Other").assertExists()
  }

  /** A symptom, what "Other" is called, the patient a caregiver logs for, and the question. */
  private data class QuestionCase(
      val type: SymptomType,
      val otherName: String?,
      val caregiverOf: String?,
      val question: String,
  )

  @Test
  fun strengthQuestion_namesTheSymptom_withAreForAPlural_andThePatientForTheirCaregiver() {
    val cases =
        listOf(
            QuestionCase(SymptomType.FATIGUE, null, null, "How strong is your fatigue? (optional)"),
            QuestionCase(
                SymptomType.SLEEP_PROBLEMS,
                null,
                null,
                "How strong are your sleep problems? (optional)",
            ),
            QuestionCase(
                SymptomType.OTHER,
                "Hiccups",
                null,
                "How strong is your Hiccups? (optional)",
            ),
            QuestionCase(SymptomType.OTHER, null, null, "How strong is it? (optional)"),
            QuestionCase(
                SymptomType.FATIGUE,
                null,
                "Alex",
                "How strong is Alex's fatigue? (optional)",
            ),
            QuestionCase(
                SymptomType.SLEEP_PROBLEMS,
                null,
                "Alex",
                "How strong are Alex's sleep problems? (optional)",
            ),
            QuestionCase(
                SymptomType.OTHER,
                "Hiccups",
                "Alex",
                "How strong is Alex's Hiccups? (optional)",
            ),
            QuestionCase(SymptomType.OTHER, null, "Alex", "How strong is it? (optional)"),
        )
    var questions = emptyList<String>()
    composeTestRule.setContent {
      questions = cases.map { strengthQuestion(it.type, it.otherName, it.caregiverOf) }
    }
    composeTestRule.waitForIdle()
    assertEquals(cases.map { it.question }, questions)
  }

  @Test
  fun recentDaysUseRelativeLabelsAndOlderDaysShowTheirDate() {
    val today = LocalDate.of(2026, 10, 5)
    val labels = mutableListOf<String>()
    composeTestRule.setContent {
      labels +=
          listOf(today, today.minusDays(1), LocalDate.of(2026, 10, 3), LocalDate.of(2025, 10, 4))
              .map { dayLabel(it, today) }
    }

    composeTestRule.runOnIdle {
      assertEquals(listOf("Today", "Yesterday", "Oct 3, 2026", "Oct 4, 2025"), labels.take(4))
    }
  }

  @Test
  @Config(qualifiers = "fr-rCH")
  fun dateLabelUsesFrenchMonthNames() {
    val saturday = LocalDate.of(2026, 10, 3)
    val today = saturday.plusDays(4)
    composeTestRule.setContent { Text(dayLabel(saturday, today)) }
    composeTestRule.onNodeWithText("3 oct. 2026").assertExists()
  }
}
