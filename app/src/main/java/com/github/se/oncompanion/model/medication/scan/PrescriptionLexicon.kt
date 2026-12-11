// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication.scan

import java.time.DateTimeException
import java.time.LocalDate

/**
 * The words and patterns of a French, German or English prescription, in one place so a new format
 * means a new word here, not new logic. Every function takes text in [comparable] form (lowercase,
 * no accents), after [cleanedOcr].
 */
internal object PrescriptionLexicon {

  /** A label at the top of a block, saying whose lines follow. */
  enum class Label {
    PRESCRIBER,
    FAMILY_DOCTOR,
    PATIENT,
  }

  /**
   * Every date written in [text], read day first as in Switzerland (05/11/2026 is 5 November), with
   * a two-digit year in the 2000s. Impossible dates (31.02) are left out.
   */
  fun datesIn(text: String): List<LocalDate> =
      (NUMERIC_DATE.findAll(text).mapNotNull { it.date(day = 1, month = 3, year = 4) } +
              ISO_DATE.findAll(text).mapNotNull { it.date(day = 3, month = 2, year = 1) } +
              DAY_MONTH_YEAR.findAll(text).mapNotNull { it.date(day = 1, month = 2, year = 3) } +
              MONTH_DAY_YEAR.findAll(text).mapNotNull { it.date(day = 2, month = 1, year = 3) })
          .toList()

  /** Whether [text] says a date is when someone was born ("née le", "date de naissance"). */
  fun hasBirthClue(text: String): Boolean = BIRTH.containsMatchIn(text)

  /**
   * Whether [text] is about something later than the prescription, whose date isn't the
   * prescription's: until when it is valid, the next check-up ("Prochain contrôle le 05.11.2026").
   */
  fun isAboutLater(text: String): Boolean = LATER.containsMatchIn(text)

  /** Whether [text] names a doctor with their title ("Dr", "Dre", "Docteur", "Prof"). */
  fun hasDoctorTitle(text: String): Boolean = DOCTOR_TITLE.containsMatchIn(text)

  /** Where the doctor's title starts in [text] ("Attending: Dr. Priya Shah"), if any. */
  fun doctorTitleStartIn(text: String): Int? = DOCTOR_TITLE.find(text)?.range?.first

  /** Whether [text] is about the patient: "Patient", "Mme", an AVS or insurance number. */
  fun hasPatientClue(text: String): Boolean = PATIENT.containsMatchIn(text)

  /** Whether [text] has a medication's strength ("8 mg", "0,5 mg", "1 g", "30 MU"). */
  fun hasStrength(text: String): Boolean = strengthsIn(text).any()

  /** Whether [text] says how much to take each time ("1 comprimé", "2 cp", "1 injection"). */
  fun hasDoseQuantity(text: String): Boolean = DOSE_QUANTITY.containsMatchIn(text)

  /**
   * Whether [text] says how often ("1-0-1", "2x/jour", "twice a day", "le soir", "si douleurs").
   */
  fun hasFrequency(text: String): Boolean = FREQUENCIES.any { it.containsMatchIn(text) }

  /** Whether [text] says for how long ("pendant 5 jours", "3 days"), but not "dans 10 jours". */
  fun hasDuration(text: String): Boolean = durationsIn(text).any()

  /**
   * Whether [text] still has a day, week or month that isn't part of a frequency ("par jour",
   * "2x/jour") or a cycle ("tous les 21 jours"): a duration that couldn't be read.
   */
  fun hasUnreadDuration(text: String): Boolean {
    val withoutCycles = text.replace(CYCLE, "")
    return TIME_WORD.findAll(withoutCycles).any {
      !PER.containsMatchIn(withoutCycles.substring(0, it.range.first))
    }
  }

  /**
   * Whether [text] is the heading that opens the list of medications ("Rp/", "Rx", "Ordonnance").
   */
  fun isListStart(text: String): Boolean = text.trim(*PUNCTUATION) in LIST_STARTS

  /** Whether [text] is a column heading of a table of medications ("Médicament", "Posologie"). */
  fun isTableHeading(text: String): Boolean = text.trim(*PUNCTUATION) in TABLE_HEADINGS

  /** The label [text] is, if it is only a label ("PATIENT", "Médecin traitant :"). */
  fun labelOf(text: String): Label? = LABELS[text.trim(*PUNCTUATION)]

  /** Whether [text] starts by naming the family doctor ("Médecin traitant : Dr Perret"). */
  fun startsWithFamilyDoctor(text: String): Boolean = FAMILY_DOCTOR.containsMatchIn(text)

  /**
   * Whether [text] is a contact detail or an identifier, never part of the prescription itself: a
   * phone number, a street or postcode and town, an AVS or insurance number, the signature line.
   */
  fun isContactOrIdentifier(text: String): Boolean = CONTACTS.any { it.containsMatchIn(text) }

  /**
   * A duration read in a prescription.
   *
   * @property days how many days, weeks and months counted as 7 and 30 days
   * @property exact whether it is exactly what was written: in days, and not a maximum
   * @property range where it is in the text, with "pendant" or "au maximum" before it
   */
  data class Duration(val days: Int, val exact: Boolean, val range: IntRange)

  /** Where the first strength is in [text] ("8 mg"), if any. */
  fun strengthIn(text: String): IntRange? = strengthsIn(text).firstOrNull()?.range

  /**
   * Where a box's size is at the start of [text], right after a strength ("2,5 mg, 30 comprimés"):
   * how many come in the box, not how many to take.
   */
  fun packSizeIn(text: String): IntRange? = PACK_SIZE.find(text)?.range

  /** Where the first form is in [text] ("comprimés", "Tabl."), if any. */
  fun formIn(text: String): IntRange? = FORM_WORD.find(text)?.range

  /** Where the first dose quantity is in [text] ("1 comprimé"), if any. */
  fun doseQuantityIn(text: String): IntRange? = DOSE_QUANTITY.find(text)?.range

  /** The first duration in [text] ("pendant 6 mois" is 180 days, not exact), if any. */
  fun durationIn(text: String): Duration? {
    val match = durationsIn(text).firstOrNull() ?: return null
    val (number, word) = match.destructured
    val days = TimeUnit.entries.first { word in it.words || word in it.shortWords }.days
    // The words before it that go with it: "pendant", and before that "au maximum"
    var start = match.range.first
    DURATION_FOR.find(text.substring(0, start))?.let { start = it.range.first }
    val maximum = DURATION_MAXIMUM.find(text.substring(0, start))?.also { start = it.range.first }
    // Or "au maximum" after it: "pendant 7 jours au maximum"
    val maximumAfter = DURATION_MAXIMUM_AFTER.find(text.substring(match.range.last + 1))
    val end = match.range.last + (maximumAfter?.range?.last?.plus(1) ?: 0)
    return Duration(
        number.toInt() * days,
        exact = days == 1 && maximum == null && maximumAfter == null,
        start..end,
    )
  }

  /**
   * Where the words saying how to take a medication start in [text]: its first dose quantity,
   * frequency or duration. What comes before is part of the medication's name ("comprimés", "cp
   * orodispersible").
   */
  fun dosingStartIn(text: String): Int? =
      (FREQUENCIES.map { it.find(text)?.range } +
              DOSE_QUANTITY.find(text)?.range +
              durationIn(text)?.range)
          .mapNotNull { it?.first }
          .minOrNull()

  private const val DAYS_IN_A_WEEK = 7
  private const val DAYS_IN_A_MONTH = 30

  /**
   * A unit a duration or a cycle is counted in, with its words in French, English and German: the
   * one list durations, cycles and unread durations all read, so a new word is added once.
   * [shortWords] count only after a number ("3 j", "toutes les 3 sem"): alone, "j" is any letter.
   */
  private enum class TimeUnit(
      val days: Int,
      val words: List<String>,
      val shortWords: List<String> = emptyList(),
  ) {
    DAY(1, listOf("jour", "day", "tag", "tage", "tagen"), shortWords = listOf("j")),
    WEEK(DAYS_IN_A_WEEK, listOf("semaine", "week", "woche", "wochen"), shortWords = listOf("sem")),
    MONTH(DAYS_IN_A_MONTH, listOf("mois", "month", "monat", "monate", "monaten")),
  }

  /** [words] as the alternatives of a regex; the word boundary after them keeps "tagen" whole. */
  private fun alternativesOf(words: List<String>): String = words.joinToString("|")

  // Not when the words before say when something happens ("dans 10 jours", "in 2 weeks") or how
  // often ("tous les 21 jours")
  private fun durationsIn(text: String): Sequence<MatchResult> =
      DURATION.findAll(text).filterNot {
        WHEN_OR_HOW_OFTEN.containsMatchIn(text.substring(0, it.range.first))
      }

  private fun MatchResult.date(day: Int, month: Int, year: Int): LocalDate? {
    val y = groupValues[year].toInt().let { if (it < 100) 2000 + it else it }
    val m = groupValues[month].toIntOrNull() ?: MONTHS.getValue(groupValues[month])
    if (y !in 1900..2100) return null
    return try {
      LocalDate.of(y, m, groupValues[day].toInt())
    } catch (e: DateTimeException) {
      null
    }
  }

  // The names of each month, January first, in French, English and German, full and abbreviated
  private val MONTHS: Map<String, Int> =
      listOf(
              "janvier janv jan january januar",
              "fevrier fevr fev feb february februar",
              "mars mar march marz",
              "avril avr apr april",
              "mai may",
              "juin jun june juni",
              "juillet juil jul july juli",
              "aout aug august",
              "septembre sept sep september",
              "octobre oct october oktober okt",
              "novembre nov november",
              "decembre dec december dezember dez",
          )
          .flatMapIndexed { i, names -> names.split(" ").map { it to i + 1 } }
          .toMap()

  // Longest names first, so "sept" isn't read as "sep" followed by "t"
  private val MONTH = MONTHS.keys.sortedByDescending { it.length }.joinToString("|")

  // A full stop may end the sentence after it ("le 14.10.2026."), but not go on with a number
  private val NUMERIC_DATE =
      Regex("""(?<![\d.])(\d{1,2})([./-])(\d{1,2})\2(\d{4}|\d{2})(?!\d|\.\d)""")
  private val ISO_DATE = Regex("""(?<!\d)(\d{4})-(\d{2})-(\d{2})(?!\d)""")
  private val DAY_MONTH_YEAR =
      Regex("""(?<!\d)(\d{1,2})(?:er)?\.?\s+($MONTH)\.?,?\s+(\d{4})(?!\d)""")
  private val MONTH_DAY_YEAR =
      Regex("""\b($MONTH)\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})(?!\d)""")

  private val BIRTH =
      Regex(
          """\bnee?\s+le\b|\bne\(e\)|date de naissance|\bnaissance\b|date of birth|\bdob\b|\bborn\b""" +
              """|\bgeb\.|\bgeboren\b|geburtsdatum"""
      )
  private val LATER =
      Regex(
          """\b(?:valable|valid|jusqu'au|until|prochaine?|next|controle|follow-up|rendez-vous|""" +
              """appointment|gultig|bis zum|nachste)\b"""
      )
  private val DOCTOR_TITLE = Regex("""(?<![a-z])(?:dr|dre|docteur|doctoresse|prof)\.?\s+[a-z]""")
  private val PATIENT =
      Regex(
          """\bpatient(?:e|in)?\b|^(?:mme|mlle|m\.|mr|mrs|ms|monsieur|madame)\s|\bavs\b|\bassurance\b|d'assure"""
      )
  private val FAMILY_DOCTOR = Regex("""^(?:medecin traitant|medecin de famille|family doctor)\b""")

  private const val UNIT = """(?:mg|g|µg|mcg|ug|ml|mu|ui|iu|mmol|%)"""
  // Any spaces before the unit: the classifier sees them collapsed, the reader as ML Kit kept them.
  // "%" can't start a word, so it may touch the next one ("2 %application"). Not a share in
  // brackets ("orange juice (35%)") nor an amount per serving ("per 100 ml"), as on a food label;
  // a strength in brackets ("Paracétamol (500 mg)") still is one
  // A number with a word or "%" after it, kept when the word is a unit. In parts, so each pattern
  // stays simple
  private val NUMBER_AND_UNIT = Regex("""(?<![\d.,])\d+(?:[.,]\d+)?\s*(%|[a-zµ]+)""")
  private val UNITS = setOf("mg", "g", "µg", "mcg", "ug", "ml", "mu", "ui", "iu", "mmol")
  private val PER_SERVING = Regex("""\b(?:per|pour|pro)\s$""")

  private fun strengthsIn(text: String): Sequence<MatchResult> =
      NUMBER_AND_UNIT.findAll(text).filter { match ->
        val before = text.substring(0, match.range.first)
        when (match.groupValues[1]) {
          "%" -> !before.endsWith("(")
          in UNITS -> !PER_SERVING.containsMatchIn(before)
          else -> false
        }
      }

  private const val FORM =
      """(?:comprimes?|cp|gelules?|capsules?|tablets?|pills?|injections?|seringues?|ampoules?|""" +
          """gouttes?|drops?|sachets?|suppositoires?|patchs?|bouffees?|puffs?|doses?|""" +
          """applications?|""" +
          // German: "1 Tabl.", "2 Tabletten", "1 Beutel"
          """filmtabl|tabl|tabletten?|kapseln?|beutel|tropfen|zapfchen|spritzen?)"""
  private val FORM_WORD = Regex("""(?<![\p{L}])$FORM\b""")
  private val PACK_SIZE = Regex("""^[\s,]*\d{2,}\s*$FORM\b""")
  // Starting a word, so the end of "prednisone tablets" isn't "one tablets"
  private val DOSE_QUANTITY =
      Regex("""(?<![\p{L}\d.,])(?:\d+(?:[.,]\d+)?|1/2|½|une?|deux|trois|one|two)\s*$FORM\b""")

  private const val EVERY = """tous les|toutes les|every|alle"""
  /** A cycle, which says how often and not for how long: "tous les 21 jours", "alle 2 Wochen". */
  private val CYCLE =
      Regex(
          """\b(?:$EVERY)\s+\d+\s*(?:""" +
              alternativesOf(
                  listOf("h", "heure", "hour") +
                      listOf(TimeUnit.DAY, TimeUnit.WEEK).flatMap { it.words + it.shortWords }
              ) +
              """)s?\b"""
      )
  /** A day, week or month without its number: unread if it isn't "par jour" or "2x/jour". */
  private val TIME_WORD =
      Regex("""\b(?:""" + alternativesOf(TimeUnit.entries.flatMap { it.words }) + """)s?\b""")
  private val PER = Regex("""(?:\b(?:par|a|per|every|chaque|each|pro|je|alle) |/)$""")

  private val FREQUENCIES =
      listOf(
          Regex("""(?<![\d-])\d\s*-\s*\d\s*-\s*\d(?:\s*-\s*\d)?(?![\d-])"""),
          Regex("""\b\d+\s*(?:x|fois)\s*/?\s*(?:par\s+)?(?:jour|j|day|d|semaine|week)\b"""),
          // Abbreviated: "x 2/j" or "2/j" (twice a day), "bid", "tid", "q8h"
          Regex("""(?:\bx\s*)?\b\d+\s*/\s*(?:jour|j|day|d)\b"""),
          Regex("""\b(?:bid|tid|qid|qd|q\d+h)\b"""),
          Regex("""\b(?:once|twice|three times|\d+ times)\s+(?:a|per)\s+(?:day|week)\b"""),
          // Also days and weeks: chemotherapy cycles ("tous les 21 jours", "toutes les 3 semaines")
          CYCLE,
          Regex("""\b(?:matin|midi|soir|coucher|morning|noon|evening|night|bedtime)\b"""),
          Regex("""\b(?:par jour|a day|per day|daily|taglich|pro tag)\b"""),
          Regex("""\b(?:morgens|mittags|abends|zur nacht|bei bedarf)\b"""),
          Regex(
              """\bsi (?:nausees|douleurs?|fievre|besoin|anxiete)\b|\bas needed\b|\bapres chaque\b"""
          ),
      )

  private val DURATION =
      Regex(
          """(?<!\d)(\d+)\s*(""" +
              alternativesOf(TimeUnit.entries.flatMap { it.words + it.shortWords }) +
              """)s?\b"""
      )
  // As whole words, so "le matin 3 jours" is a duration
  private val WHEN_OR_HOW_OFTEN = Regex("""\b(?:dans|in|$EVERY)\s$""")
  private val DURATION_FOR = Regex("""\b(?:pendant|pdt|durant|for|sur|x|wahrend|fur)\s+$""")
  private val DURATION_MAXIMUM_AFTER =
      Regex("""^\s*(?:au maximum|maximum|max\.?|at most|maximal|hochstens)(?![a-z])""")
  private val DURATION_MAXIMUM =
      Regex("""\b(?:au maximum|maximum|max\.?|jusqu'a|up to|maximal|hochstens)\s+$""")

  private val PUNCTUATION = charArrayOf(' ', '/', ':', '.', '-', '·', '*')
  private val LIST_STARTS =
      setOf("rp", "rx", "ordonnance", "ordonnance medicale", "prescription", "rezept")
  private val TABLE_HEADINGS =
      setOf(
          "medicament",
          "medicaments",
          "medication",
          "medicine",
          "posologie",
          "dosage",
          "dose",
          "duree",
          "duration",
          "quantite",
          "quantity",
          "medikament",
          "medikamente",
          "dosierung",
          "dauer",
          "menge",
      )
  private val LABELS =
      mapOf(
          "prescripteur" to Label.PRESCRIBER,
          "medecin prescripteur" to Label.PRESCRIBER,
          "prescriber" to Label.PRESCRIBER,
          "medecin traitant" to Label.FAMILY_DOCTOR,
          "medecin de famille" to Label.FAMILY_DOCTOR,
          "family doctor" to Label.FAMILY_DOCTOR,
          "patient" to Label.PATIENT,
          "patiente" to Label.PATIENT,
      )

  private val CONTACTS =
      listOf(
          Regex(
              """\b(?:tel|telephone|phone|fax|natel|mobile)\b|\+41|\b0\d{2}\s\d{3}\s\d{2}\s\d{2}\b"""
          ),
          Regex(
              // The word boundary goes before an abbreviation's dot: "av. de la gare 5". The number
              // comes before any comma or colon, so "route: oral, 1 tablet" or "à la place de
              // Primpéran, 1 cp" stay part of the prescription
              """\b(?:rue|avenue|av|quai|chemin|ch|route|rte|boulevard|bd|place|street|road)\b""" +
                  """\.?[^,:\d]*\d"""
          ),
          Regex("""(?:^|,\s*)\d{4}\s+(?!$UNIT\b)[a-z]{3,}"""),
          Regex("""\b756[.\s]?\d{4}[.\s]?\d{4}[.\s]?\d{2}\b|\b\d{10,}\b|\bgln\b|\bzsr\b"""),
          Regex("""^signature\b"""),
      )
}
