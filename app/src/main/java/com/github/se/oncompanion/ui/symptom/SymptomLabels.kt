// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.symptom

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import java.time.LocalDate
import java.util.Locale

/** The label of a symptom type, as shown in the app. */
@get:StringRes
val SymptomType.label: Int
  get() =
      when (this) {
        SymptomType.FATIGUE -> R.string.symptom_type_fatigue
        SymptomType.NAUSEA -> R.string.symptom_type_nausea
        SymptomType.PAIN -> R.string.symptom_type_pain
        SymptomType.FEVER -> R.string.symptom_type_fever
        SymptomType.HEADACHE -> R.string.symptom_type_headache
        SymptomType.APPETITE_LOSS -> R.string.symptom_type_appetite_loss
        SymptomType.SLEEP_PROBLEMS -> R.string.symptom_type_sleep_problems
        SymptomType.BREATHLESSNESS -> R.string.symptom_type_breathlessness
        SymptomType.OTHER -> R.string.symptom_type_other
      }

/** The icon of a symptom type, as on the check-in tiles; "Other" has the dots of "More…". */
@get:DrawableRes
val SymptomType.icon: Int
  get() =
      when (this) {
        SymptomType.FATIGUE -> R.drawable.ic_symptom_fatigue
        SymptomType.NAUSEA -> R.drawable.ic_symptom_nausea
        SymptomType.PAIN -> R.drawable.ic_symptom_pain
        SymptomType.FEVER -> R.drawable.ic_symptom_fever
        SymptomType.HEADACHE -> R.drawable.ic_symptom_headache
        SymptomType.APPETITE_LOSS -> R.drawable.ic_symptom_appetite
        SymptomType.SLEEP_PROBLEMS -> R.drawable.ic_symptom_sleep
        SymptomType.BREATHLESSNESS -> R.drawable.ic_symptom_breathlessness
        SymptomType.OTHER -> R.drawable.ic_symptom_more
      }

/**
 * The icon of a logged symptom, in its journal row and on its detail (design: M3, "Journal · Icon
 * per symptom"): its check-in tile's, except "Other", which takes the generic symptoms icon. Its
 * dots mean "More…" on the tiles, and beside the "+2" of a row with several symptoms they would
 * read as more of them.
 */
@get:DrawableRes
val SymptomType.entryIcon: Int
  get() = if (this == SymptomType.OTHER) R.drawable.ic_symptoms else icon

/** The label of a severity level, as shown in the journal (design: M3, "Journal · My symptoms"). */
@get:StringRes
val Severity.label: Int
  get() =
      when (this) {
        Severity.MILD -> R.string.symptom_severity_mild
        Severity.MODERATE -> R.string.symptom_severity_moderate
        Severity.SEVERE -> R.string.symptom_severity_severe
      }

/**
 * The heading of a day in the journal, showing Today, Yesterday, or the date in the chosen format.
 */
@Composable
fun dayLabel(date: LocalDate, today: LocalDate): String =
    when (date) {
      today -> stringResource(R.string.symptom_journal_today)
      today.minusDays(1) -> stringResource(R.string.symptom_journal_yesterday)
      else -> displayDateTimeFormats().date(date)
    }

/**
 * What [type] is called in this entry: for "Other", the name the user gave it ("Hiccups"), or
 * "Other" in entries saved before it could be named; otherwise its label.
 */
@Composable fun SymptomEntry.nameOf(type: SymptomType): String = symptomName(type, otherName)

/** What [type] is called: for "Other", the name the user gave it, if any; otherwise its label. */
@Composable
fun symptomName(type: SymptomType, otherName: String?): String =
    symptomName(type, otherName, LocalResources.current)

/**
 * What [type] is called, read from [resources]: for text made outside a composable, such as the
 * summary PDF.
 */
fun symptomName(type: SymptomType, otherName: String?, resources: Resources): String =
    otherName?.takeIf { type == SymptomType.OTHER } ?: resources.getString(type.label)

/**
 * What [type] is called inside a sentence: the label in lower case ("fatigue"), but the name of
 * "Other" kept as the user typed it ("Hiccups").
 */
@Composable
fun nameInSentence(type: SymptomType, otherName: String?): String =
    nameInSentence(type, otherName, LocalResources.current)

/** What [type] is called inside a sentence, read from [resources]. */
private fun nameInSentence(type: SymptomType, otherName: String?, resources: Resources): String =
    otherName?.takeIf { type == SymptomType.OTHER }
        ?: resources.getString(type.label).lowercase(Locale.ENGLISH)

/**
 * The question over the slider for [type]: "How strong is your fatigue? (optional)", "How strong
 * are your sleep problems? (optional)", or "How strong is it? (optional)" for "Other" not named yet
 * (design: M3, "Check-in · Other, not named yet"). A name the user gave "Other" takes "is". When a
 * caregiver logs for the patient [caregiverOf], it names them: "How strong is Alex's nausea?"
 * (design: M3, "Log for Alex").
 */
@Composable
fun strengthQuestion(type: SymptomType, otherName: String?, caregiverOf: String? = null): String {
  if (type == SymptomType.OTHER && otherName == null) {
    return stringResource(R.string.symptom_add_strength_question_other)
  }
  val name = nameInSentence(type, otherName)
  val plural = type in PLURAL_LABELS
  return when {
    caregiverOf == null && plural ->
        stringResource(R.string.symptom_add_strength_question_plural, name)
    caregiverOf == null -> stringResource(R.string.symptom_add_strength_question, name)
    plural -> stringResource(R.string.symptom_add_strength_question_plural_for, caregiverOf, name)
    else -> stringResource(R.string.symptom_add_strength_question_for, caregiverOf, name)
  }
}

/** The symptoms whose label is a plural ("Sleep problems"), so a sentence says "are" about them. */
private val PLURAL_LABELS = setOf(SymptomType.SLEEP_PROBLEMS)

/** What the entry is about: the names of its symptoms, e.g. "Fatigue, Hiccups". */
@Composable fun SymptomEntry.title(): String = title(LocalResources.current)

/** What the entry is about, read from [resources]: for text made outside a composable. */
fun SymptomEntry.title(resources: Resources): String =
    types.joinToString(", ") { symptomName(it, otherName, resources) }

/**
 * The symptoms given a strength, said in words in the order they were picked: "Moderate fatigue ·
 * mild nausea" (design: M3, "Journal · My symptoms"). The name of "Other" is kept as the user typed
 * it. `null` for an entry without strengths, as one saved before them.
 */
@Composable fun SymptomEntry.strengthsInWords(): String? = strengthsInWords(LocalResources.current)

/**
 * The symptoms given a strength, said in words, read from [resources] and in their language: for
 * text made outside a composable.
 */
fun SymptomEntry.strengthsInWords(resources: Resources): String? {
  // French begins with the symptom label, which may be a name entered by the user.
  val symptomFirst = resources.configuration.locales[0].language == Locale.FRENCH.language
  val phrases =
      strengthsInOrder().map { (type, strength) ->
        val name =
            if (symptomFirst) symptomName(type, otherName, resources)
            else nameInSentence(type, otherName, resources)
        val severity = resources.getString(Severity.of(strength).label).lowercase(Locale.ENGLISH)
        resources.getString(R.string.symptom_strength_in_words, severity, name)
      }
  if (phrases.isEmpty()) return null
  val joined = phrases.reduce { all, phrase ->
    resources.getString(R.string.symptom_journal_summary, all, phrase)
  }
  if (symptomFirst) return joined
  return joined.replaceFirstChar { it.titlecase(Locale.ENGLISH) }
}
