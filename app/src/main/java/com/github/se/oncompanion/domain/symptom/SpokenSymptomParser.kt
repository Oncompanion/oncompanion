// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.symptom

import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Drafts the add symptom form from what the patient said ([transcript], in [locale]'s language:
 * French or English), at [now]. Only what was said plainly is filled in: the symptoms named and not
 * negated, the strength said for each of them as a number up to 10, and when it was felt. Anything
 * unclear or contradictory stays empty, and nothing is concluded from what was said ("a lot of
 * pain" isn't turned into a number): the app organizes, it doesn't interpret (see AGENTS.md). The
 * whole transcript goes into the notes.
 */
fun parseSpokenSymptom(transcript: String, locale: Locale, now: ZonedDateTime): SymptomDraft {
  val words = spokenWords(transcript)
  val vocabulary = SpokenVocabulary.of(locale.language)
  val (date, time) = SpokenWhen(words, vocabulary, now).resolve()
  val (types, strengths) = SpokenSymptoms(words, vocabulary).read()
  return SymptomDraft(
      types = types,
      strengths = strengths,
      date = date,
      time = time,
      notes = transcript.trim().take(SymptomEntry.MAX_NOTES_LENGTH),
  )
}

/**
 * [text] as words to compare with a [SpokenVocabulary]: lowercase, without accents or apostrophes,
 * with "3:30" as "3h30", "p.m." as "pm", a decimal ("7.5", "7,5") as "7d5", which is no number, and
 * punctuation that ends a clause kept as ",". The recognizer adds punctuation on some phones and
 * not on others, so it is never required.
 */
internal fun spokenWords(text: String): List<String> {
  val marked =
      text
          .lowercase(Locale.ROOT)
          .replace("œ", "oe")
          .replace(Regex("\\b([ap])\\.\\s?m\\b\\.?"), "$1m")
          .replace(Regex("(\\d)(am|pm)\\b"), "$1 $2")
          .replace(Regex("(\\d{1,2})[:.](\\d{2})"), "$1h$2")
          .replace(Regex("(\\d)[.,](\\d)"), "$1d$2")
  return Normalizer.normalize(marked, Normalizer.Form.NFD)
      .replace(Regex("\\p{Mn}+"), "")
      .replace(Regex("[.,;:!?]+"), " , ")
      .replace("/", " / ")
      .replace(Regex("[^a-z0-9/,*]+"), " ")
      .split(' ')
      .filter { it.isNotEmpty() }
}

/** Whether [said] is the phrase word [word]: equal, or starting with it if it ends with `*`. */
private fun isWord(word: String, said: String?): Boolean =
    said != null && if (word.endsWith('*')) said.startsWith(word.dropLast(1)) else said == word

/**
 * How many words of [phrase] match [words] from [start], or 0 if it doesn't match there. Any of
 * [fillers] may come between two words of the phrase ("feel a bit sick" for "feel sick").
 */
private fun matchAt(
    words: List<String>,
    start: Int,
    phrase: Phrase,
    fillers: List<Phrase> = emptyList(),
): Int {
  var at = start
  for ((k, word) in phrase.withIndex()) {
    // The phrase's own word first, so a filler that is also part of the phrase stays in it
    if (k > 0 && !isWord(word, words.getOrNull(at))) at += fillersAt(words, at, fillers)
    if (!isWord(word, words.getOrNull(at))) return 0
    at++
  }
  return at - start
}

/** How many words of [fillers] follow each other in [words] from [start]. */
private fun fillersAt(words: List<String>, start: Int, fillers: List<Phrase>): Int {
  var at = start
  while (true) {
    val length = anyAt(words, at, fillers)
    if (length == 0) return at - start
    at += length
  }
}

/** The longest of [phrases] that matches [words] at [start], with its length. */
private fun <T> longestAt(
    words: List<String>,
    start: Int,
    phrases: List<Pair<Phrase, T>>,
    fillers: List<Phrase> = emptyList(),
) =
    phrases
        .map { (phrase, value) -> matchAt(words, start, phrase, fillers) to value }
        .filter { it.first > 0 }
        .maxByOrNull { it.first }

/** How many words of any of [phrases] match at [start], or 0. */
private fun anyAt(
    words: List<String>,
    start: Int,
    phrases: List<Phrase>,
    fillers: List<Phrase> = emptyList(),
): Int = phrases.maxOfOrNull { matchAt(words, start, it, fillers) } ?: 0

/**
 * The symptom said at [start] and how many words it takes, or `null`. A symptom that starts inside
 * it and ends after it wins: in "j'ai mal dormi", "mal dormi" is what was said, not "ai mal".
 */
private fun symptomAt(
    words: List<String>,
    start: Int,
    vocabulary: SpokenVocabulary,
): Pair<Int, SymptomType>? {
  val found = longestAt(words, start, vocabulary.symptoms, vocabulary.fillers) ?: return null
  val end = start + found.first
  val overtaken =
      (start + 1 until end).any { later ->
        val other = longestAt(words, later, vocabulary.symptoms, vocabulary.fillers)
        other != null && later + other.first > end
      }
  return found.takeUnless { overtaken }
}

/**
 * A negation reaches a symptom said at most this many words after it ("no nausea or headache"), not
 * counting [SpokenVocabulary.fillers] ("je n'ai pas vraiment eu de fièvre").
 */
private const val NEGATION_REACH = 3

/**
 * "N out of 10" is for a symptom said at most this many words before it ("pain in my back, 8 out of
 * 10"), not counting [SpokenVocabulary.strengthLinks] and fillers.
 */
private const val STRENGTH_REACH = 3

/** Where the word just read stands to the symptoms said together before it. */
private enum class GroupState {
  /** Not right after symptoms: "is gone" says nothing of them. */
  NONE,
  /** Right after a symptom ("the nausea"). */
  AFTER_SYMPTOM,
  /** After a symptom and a word joining another one to it ("the nausea and"). */
  AFTER_JOIN,
  /** After a verb that makes the next symptom a state ("I'm", "je me sens"). */
  AFTER_STATE_VERB,
}

/**
 * A strength said, for the symptoms said together just before it ([before]), or else for those said
 * together first after word [after] ("7 out of 10 for the nausea").
 */
private class SaidStrength(val value: Int, val before: List<SymptomType>, val after: Int? = null)

/**
 * The symptoms in [words], in the order they were first said, without those negated or said to be
 * over, and the strength said for each of them. A symptom both said and negated ("headache this
 * morning, no headache now") is left out: not guessed.
 */
private class SpokenSymptoms(
    private val words: List<String>,
    private val vocabulary: SpokenVocabulary,
) {
  private val said = mutableListOf<SymptomType>()
  private val negated = mutableSetOf<SymptomType>()
  /** How many more words the last negation reaches. */
  private var reach = 0
  /** Whether a negation reaches the end of the clause ("I don't think I have a fever"). */
  private var clauseNegated = false
  /** The symptoms said in the current and previous clauses, which "it's gone" says are over. */
  private var clause = mutableListOf<SymptomType>()
  private var previousClause = listOf<SymptomType>()
  /** The symptoms said together last ("the nausea and pain"), which "are gone" says are over. */
  private var group = mutableListOf<SymptomType>()
  private var groupState = GroupState.NONE
  /**
   * The symptoms of [group] named rather than said as a state ("I'm tired"): those "are gone" says
   * are over.
   */
  private var groupNamed = mutableListOf<SymptomType>()
  /** Every group of symptoms said together, with the word it starts at. */
  private val groups = mutableListOf<Pair<Int, List<SymptomType>>>()
  /** Where the last symptom said ends, or -1: a number alone can only follow a symptom. */
  private var symptomEnd = -1
  private val strengths = mutableListOf<SaidStrength>()

  /** The symptoms said, and the strength said for each of those that have one. */
  fun read(): Pair<List<SymptomType>, Map<SymptomType, Int>> {
    var i = 0
    while (i < words.size) {
      val state = groupState
      groupState = GroupState.NONE
      i +=
          readBreak(i, state).takeIf { it > 0 }
              ?: readIgnored(i).takeIf { it > 0 }
              ?: readClauseNegation(i).takeIf { it > 0 }
              ?: readEnding(i, state).takeIf { it > 0 }
              ?: readStrength(i).takeIf { it > 0 }
              ?: readSymptom(i, state).takeIf { it > 0 }
              ?: readFiller(i, state).takeIf { it > 0 }
              ?: readWord(i, state)
    }
    val types = said.distinct().filter { it !in negated }
    return types to strengthsOf(types)
  }

  /**
   * The strength of each of [types] that was given exactly one. A strength said for several
   * symptoms together ("nausea and headache, 6 out of 10") doesn't say which one it is for, and two
   * strengths said for one symptom contradict each other: neither is guessed.
   */
  private fun strengthsOf(types: List<SymptomType>): Map<SymptomType, Int> {
    val given = strengths.mapNotNull { strength ->
      val symptoms =
          strength.after?.let { after -> groups.firstOrNull { it.first >= after }?.second }
              ?: strength.before
      symptoms.filter { it in types }.distinct().singleOrNull()?.let { it to strength.value }
    }
    val said = given.groupBy({ it.first }, { it.second })
    return types
        .mapNotNull { type -> said[type]?.distinct()?.singleOrNull()?.let { type to it } }
        .toMap()
  }

  private fun negationReaches() = reach > 0 || clauseNegated

  /** A word joining a symptom to the ones before it keeps them together. */
  private fun joined(state: GroupState) =
      if (state == GroupState.AFTER_SYMPTOM || state == GroupState.AFTER_JOIN) GroupState.AFTER_JOIN
      else GroupState.NONE

  /** "," or "but": ends the clause, unless a negated list goes on ("no fever, nausea or pain"). */
  private fun readBreak(i: Int, state: GroupState): Int {
    if (words[i] !in vocabulary.clauseBreaks) return 0
    if (words[i] in vocabulary.groupJoins) groupState = joined(state)
    if (words[i] == "," && negationReaches() && listGoesOn(i + 1)) {
      reach = NEGATION_REACH
    } else {
      reach = 0
      clauseNegated = false
      if (clause.isNotEmpty()) previousClause = clause
      clause = mutableListOf()
    }
    return 1
  }

  /**
   * Whether a list goes on from [start] to "or" or "ni" ("nausea, or pain", "de nausées, ni"),
   * through nothing but symptoms, commas, [SpokenVocabulary.determiners] and fillers. Any other
   * word ends it: in "no fever, but I have nausea", the nausea isn't negated.
   */
  private fun listGoesOn(start: Int): Boolean {
    var at = start
    while (at < words.size) {
      val word = words[at]
      if (word in vocabulary.listJoins) return true
      val skip =
          symptomAt(words, at, vocabulary)?.first
              ?: if (word == "," || word in vocabulary.determiners) 1
              else anyAt(words, at, vocabulary.fillers)
      if (skip == 0) return false
      at += skip
    }
    return false
  }

  private fun readIgnored(i: Int): Int =
      anyAt(words, i, vocabulary.ignored, vocabulary.fillers).also { reach = maxOf(0, reach - it) }

  private fun readClauseNegation(i: Int): Int =
      anyAt(words, i, vocabulary.clauseNegations).also { if (it > 0) clauseNegated = true }

  /**
   * "it's gone" says the symptoms of its clause are over, or else those of the clause before ("I
   * had a headache but it's gone"). Right after symptoms, "are gone" says those named together are
   * over, but not one said as a state ("I'm tired"), and "is gone" only the last one: "le médecin
   * est passé" says nothing of a pain said earlier, and "I'm tired and the nausea is gone" nothing
   * of the fatigue.
   */
  private fun readEnding(i: Int, state: GroupState): Int {
    val pronounEnding = anyAt(words, i, vocabulary.pronounEndings, vocabulary.fillers)
    if (pronounEnding > 0) {
      negated += clause.ifEmpty { previousClause }
      return pronounEnding
    }
    val after = state == GroupState.AFTER_SYMPTOM
    val pluralEnding = anyAt(words, i, vocabulary.pluralEndings, vocabulary.fillers)
    if (pluralEnding > 0) {
      if (after) negated += groupNamed
      return pluralEnding
    }
    return anyAt(words, i, vocabulary.endings, vocabulary.fillers).also {
      if (it > 0 && after) negated += group.last()
    }
  }

  private fun readSymptom(i: Int, state: GroupState): Int {
    val (length, type) = symptomAt(words, i, vocabulary) ?: return 0
    // "pas faim" or "can't sleep" is the symptom itself, not its negation
    val negatesItself = words.subList(i, i + length).any { isNegation(it, vocabulary) }
    val isNegated = !negatesItself && negationReaches()
    if (isNegated) negated += type else said += type
    clause += type
    if (state == GroupState.AFTER_JOIN) {
      group += type
    } else {
      group = mutableListOf(type)
      groups += i to group
      groupNamed = mutableListOf()
    }
    // A state ("I'm tired", "feel sick") is said together with the symptoms after it, but "are
    // gone" is about those named only: "I'm tired and the nausea and pain are gone". The same
    // symptom named after it is over, so it is left out ("I feel sick and the nausea... are gone")
    if (state != GroupState.AFTER_STATE_VERB && words[i] !in vocabulary.stateVerbs) {
      groupNamed += type
    }
    groupState = GroupState.AFTER_SYMPTOM
    symptomEnd = i + length
    // A negated list reaches as far again after each of its symptoms ("no loss of appetite or
    // nausea"), however many words the symptom takes
    reach = if (isNegated && listGoesOn(i + length)) NEGATION_REACH else maxOf(0, reach - length)
    return length
  }

  /**
   * A strength: "N out of 10", or a number alone right after a symptom that ends what is said of it
   * ("nausea is about 6", "nausée à 6"). Elsewhere a number alone could be a time, a temperature or
   * a count ("headache at 6", "threw up 3 times"), so it is never a strength. "N out of 10" is for
   * the symptoms said shortly before it (see [STRENGTH_REACH]), or for those said after it when it
   * comes before any symptom or before "for" ("7 out of 10 for the nausea"). A range or a half ("7
   * or 8", "7 and a half") isn't one strength, so none is drafted. Returns how many words it takes,
   * or 0.
   */
  private fun readStrength(i: Int): Int {
    val value = numberAt(words, i, vocabulary) ?: return 0
    val notOne = notOneStrengthAt(i)
    if (notOne > 0) {
      reach = maxOf(0, reach - notOne)
      return notOne
    }
    val outOf = anyAt(words, i + 1, vocabulary.outOf)
    val sinceSymptom = wordsSinceSymptom(i)
    val length =
        when {
          outOf > 0 && numberAt(words, i + 1 + outOf, vocabulary) == 10 -> 2 + outOf
          sinceSymptom == 0 && endsStrength(i + 1) -> 1
          else -> return 0
        }
    reach = maxOf(0, reach - length)
    if (value !in SymptomEntry.MIN_INTENSITY..SymptomEntry.MAX_INTENSITY) return length
    val end = i + length
    when {
      length > 1 && (group.isEmpty() || anyAt(words, end, vocabulary.strengthFor) > 0) ->
          strengths += SaidStrength(value, emptyList(), after = end)
      // A strength far from the last symptom ("la nausée à 6 sur 10 … la tête à 3 sur 10")
      // may be for something not understood: it isn't given to that symptom
      sinceSymptom != null && sinceSymptom <= STRENGTH_REACH ->
          strengths += SaidStrength(value, group.toList())
    }
    return length
  }

  /**
   * How many words a strength that isn't one number takes from the number at [i], or 0: a range ("7
   * or 8", "7-8", "7 out of 10 or maybe 8", "like a 7 or an 8") or a half ("7 and a half"). The
   * "out of 10" that may follow is too far from the symptom to be read as a strength.
   */
  private fun notOneStrengthAt(i: Int): Int {
    val half = anyAt(words, i + 1, vocabulary.andAHalf)
    if (half > 0) return 1 + half
    val outOf = anyAt(words, i + 1, vocabulary.outOf)
    val scale = if (outOf > 0 && numberAt(words, i + 1 + outOf, vocabulary) == 10) 1 + outOf else 0
    val join = rangeJoinAt(words, i + 1 + scale, vocabulary)
    // After its scale, a strength needs a join to have another end ("7 out of 10, 8 hours ago")
    if (scale > 0 && join == 0) return 0
    val article =
        if (join > 0 && words.getOrNull(i + 1 + scale + join) in vocabulary.articles) 1 else 0
    val other = i + 1 + scale + join + article
    numberAt(words, other, vocabulary) ?: return 0
    // "7 out of 10 and 3 times": the other number must end what is said, or have its own scale
    val endsOther = endsStrength(other + 1) || anyAt(words, other + 1, vocabulary.outOf) > 0
    if (scale > 0 && !endsOther) return 0
    return other + 1 - i
  }

  /**
   * How many words come between the last symptom said and [i], not counting
   * [SpokenVocabulary.strengthLinks] and fillers ("nausea is really about 6" has none), or `null`
   * if no symptom was said before.
   */
  private fun wordsSinceSymptom(i: Int): Int? {
    if (symptomEnd < 0) return null
    var at = symptomEnd
    var count = 0
    while (at < i) {
      val link = anyAt(words, at, vocabulary.strengthLinks + vocabulary.fillers)
      if (link == 0) count++
      at += maxOf(link, 1)
    }
    return count
  }

  /**
   * Whether what is said of a symptom ends at [i]: at the end, a clause break, another symptom or
   * [SpokenVocabulary.strengthEnds] ("ok", "voilà").
   */
  private fun endsStrength(i: Int): Boolean =
      i == words.size ||
          words[i] in vocabulary.clauseBreaks ||
          words[i] in vocabulary.listJoins ||
          anyAt(words, i, vocabulary.strengthEnds) > 0 ||
          symptomAt(words, i, vocabulary) != null

  /** "really", "vraiment": counts for neither a negation's reach nor "is gone". */
  private fun readFiller(i: Int, state: GroupState): Int =
      anyAt(words, i, vocabulary.fillers).also { if (it > 0) groupState = state }

  /**
   * A negation, "or" in a negated list, "the" between symptoms said together, a verb before a state
   * ("I'm"), or any other word.
   */
  private fun readWord(i: Int, state: GroupState): Int {
    val word = words[i]
    if (word in vocabulary.determiners) groupState = joined(state)
    if (word in vocabulary.stateVerbs) groupState = GroupState.AFTER_STATE_VERB
    val negates =
        isNegation(word, vocabulary) &&
            (word !in vocabulary.negationsAfterNe ||
                words.subList(maxOf(0, i - 2), i).any { it == "n" || it == "ne" })
    reach =
        when {
          negates -> NEGATION_REACH
          // "no nausea or headache": the list goes on as far again
          word in vocabulary.listJoins && reach > 0 -> NEGATION_REACH
          else -> maxOf(0, reach - 1)
        }
    return 1
  }
}

private fun isNegation(word: String, vocabulary: SpokenVocabulary) =
    word in vocabulary.negations || word in vocabulary.negationsAfterNe

/**
 * How many words of a [SpokenVocabulary.rangeJoins] start at [i], with the comma that may come
 * before it ("9h, ou peut-être 10h"), or 0.
 */
private fun rangeJoinAt(words: List<String>, i: Int, vocabulary: SpokenVocabulary): Int {
  val comma = if (words.getOrNull(i) == ",") 1 else 0
  val join = anyAt(words, i + comma, vocabulary.rangeJoins)
  return if (join > 0) comma + join else 0
}

/** A number said in digits or in words, or `null`. */
private fun numberAt(words: List<String>, i: Int, vocabulary: SpokenVocabulary): Int? =
    words.getOrNull(i)?.let { it.toIntOrNull() ?: vocabulary.numbers[it] }

/**
 * How many words a number said at [i] takes, and the number. Digits are one word; a number in words
 * may take several ("vingt et une", "soixante-dix-sept", "quatre-vingts", "twenty five"). Returns
 * `null` if no number starts there.
 */
private fun spokenNumberAt(
    words: List<String>,
    i: Int,
    vocabulary: SpokenVocabulary,
): Pair<Int, Int>? {
  words.getOrNull(i)?.toIntOrNull()?.let {
    return 1 to it
  }
  val (length, tens) = longestAt(words, i, vocabulary.numberWords) ?: return null
  // Only a tens word from 20 on takes units after it: "quinze deux fois" is 15 and a count, and
  // "ten five pm" two numbers
  if (tens < 20 || tens % 10 != 0) return length to tens
  // "soixante-dix" and "quatre-vingt-douze" take 10 to 19, other tens 1 to 9 ("vingt dix fois")
  val limit = if (tens in vocabulary.teensAfterTens) 20 else 10
  // "vingt et une": only where the number can end, as "une" may start what is said next ("trente
  // et une migraine", "à 9h trente et une heure après")
  longestAt(words, i + length, vocabulary.joinedUnits)?.let { (joined, units) ->
    val end = i + length + joined
    return if (units < limit && endsNumber(words, end, vocabulary)) end - i to tens + units
    else length to tens
  }
  // Digits never join words: "vingt 2 fois" is 20 and a count
  if (words.getOrNull(i + length)?.toIntOrNull() != null) return length to tens
  val (unitsLength, units) = spokenNumberAt(words, i + length, vocabulary) ?: return length to tens
  return if (units in 1 until limit) length + unitsLength to tens + units else length to tens
}

/**
 * Whether a number may end just before word [i]: at the end, a clause break,
 * [SpokenVocabulary.strengthEnds] ("je", "voilà") or [SpokenVocabulary.joinedNumberEnds]
 * ("minutes", "du soir").
 */
private fun endsNumber(words: List<String>, i: Int, vocabulary: SpokenVocabulary): Boolean =
    i == words.size ||
        words[i] in vocabulary.clauseBreaks ||
        anyAt(words, i, vocabulary.strengthEnds + vocabulary.joinedNumberEnds) > 0

/** [spokenNumberAt], for minutes: `null` above 59. */
private fun minutesNumberAt(words: List<String>, i: Int, vocabulary: SpokenVocabulary) =
    spokenNumberAt(words, i, vocabulary)?.takeIf { it.second <= 59 }

/**
 * When the symptom was felt, from [words] said at [now]: a duration ago ("2 hours ago"), a day
 * ("yesterday"), a time of day ("at 9 am", "à 15h"), or a day and a time. Vague moments ("this
 * morning") are left empty, as are contradicting ones, times that haven't come yet and any other
 * day said ("tomorrow", "lundi"), which a time alone would otherwise place on today.
 */
private class SpokenWhen(
    private val words: List<String>,
    private val vocabulary: SpokenVocabulary,
    private val now: ZonedDateTime,
) {
  private val durationsAgo = mutableListOf<Long>()
  private val daysAgo = mutableListOf<Long>()
  /** The minutes of the day each time of day said could be. */
  private val clockTimes = mutableListOf<List<Int>>()
  /** Whether a day other than today or [SpokenVocabulary.daysAgo] was said. */
  private var otherDay = false
  /** Whether a time of day was said as one end of a range ("de 9h à 10h", "at 9 or 10 am"). */
  private var timeRange = false
  /** Whether a duration ago was said as one end of a range ("2 or 3 hours ago"). */
  private var durationRange = false
  /**
   * The halves of the day said apart from any time ("ce soir"): `true` for the afternoon, `false`
   * for the morning.
   */
  private val halvesSaid = mutableSetOf<Boolean>()

  /** The day and time said, each `null` if not said or unclear. */
  fun resolve(): Pair<LocalDate?, LocalTime?> {
    read()
    val minutesAgo = durationsAgo.distinct()
    val days = daysAgo.distinct()
    // A duration ago already says the day and time: anything else said contradicts it
    val contradicts = minutesAgo.isNotEmpty() && (days.isNotEmpty() || clockTimes.isNotEmpty())
    // Either end of a range of durations could be the time, and the day around midnight
    val unclear = otherDay || durationRange || minutesAgo.size > 1 || days.size > 1
    if (unclear || contradicts) return null to null
    minutesAgo.singleOrNull()?.let {
      val at = now.minusMinutes(it).truncatedTo(ChronoUnit.MINUTES)
      return at.toLocalDate() to at.toLocalTime()
    }
    val date = days.singleOrNull()?.let { now.toLocalDate().minusDays(it) }
    // Either end of a range could be the time: the day is still sure
    if (timeRange) return date to null
    val day = date ?: now.toLocalDate()
    // Only the hours in the half of the day said, that have already come on that day, are possible
    val times =
        clockTimes
            .map { minutesOfDay ->
              minutesOfDay
                  .filter { halvesSaid.isEmpty() || (it >= NOON) in halvesSaid }
                  .map { LocalTime.ofSecondOfDay(it * 60L) }
                  .singleOrNull { !day.atTime(it).atZone(now.zone).isAfter(now) }
            }
            .distinct()
    return date to times.singleOrNull()
  }

  private fun read() {
    var i = 0
    while (i < words.size) {
      i +=
          readDurationAgo(i).takeIf { it > 0 }
              ?: readDay(i).takeIf { it > 0 }
              ?: readOtherDay(i).takeIf { it > 0 }
              ?: readHalfOfDay(i).takeIf { it > 0 }
              ?: readClock(i).takeIf { it > 0 }
              ?: 1
    }
  }

  /** "2 hours ago", "il y a 2 heures": how many words it takes, or 0. */
  private fun readDurationAgo(i: Int): Int {
    val before = anyAt(words, i, vocabulary.agoBefore)
    if (before > 0) {
      val (minutes, length) =
          durationAt(i + before)
              ?: return bareRangeAt(i + before).let { if (it > 0) before + it else 0 }
      if (inDurationRange(i + before, length)) durationRange = true
      durationsAgo += minutes
      return before + length
    }
    val (minutes, length) = durationAt(i) ?: return 0
    val after = anyAt(words, i + length, vocabulary.agoAfter)
    if (after == 0) return 0
    if (inDurationRange(i, length)) durationRange = true
    durationsAgo += minutes
    return length + after
  }

  /**
   * Whether the duration said in the [length] words from [i] is one end of a range: another
   * duration, or a number, joined to it by [SpokenVocabulary.rangeJoins] or said right next to it.
   */
  private fun inDurationRange(i: Int, length: Int): Boolean {
    // "il y a 2h ou 3h", and "il y a 2 heures ou 3", where the other end leaves out its unit
    val after = i + length
    val join = rangeJoinAt(words, after, vocabulary)
    if (durationAt(after + join) != null || join > 0 && endsAsBareNumber(after + join, 59)) {
      return true
    }
    // "2 hours or 3 hours ago", "2 or 3 hours ago", "2-3 hours ago"
    val end = i - rangeJoinEndingAt(i)
    if ((0 until end).any { k -> durationAt(k)?.let { k + it.second == end } == true }) return true
    // The 10 of "7 out of 10, 2 hours ago" is a scale, not the other end
    val scale = vocabulary.outOf.any { lengthEndingAt(end - 1, it) > 0 }
    return numberAt(words, end - 1, vocabulary) != null && !scale
  }

  /**
   * "il y a 2 à 3 heures": a range of durations ago where only the second end says its unit. It
   * isn't read as a duration, and skipping it keeps "à 3 heures" from being read as a time. Returns
   * how many words it takes from [i], or 0.
   */
  private fun bareRangeAt(i: Int): Int {
    val (said, _) = spokenNumberAt(words, i, vocabulary) ?: return 0
    val join = rangeJoinAt(words, i + said, vocabulary)
    if (join == 0) return 0
    val (_, length) = durationAt(i + said + join) ?: return 0
    return said + join + length
  }

  /** Whether a number up to [max] is said at [i] and nothing but a clause break follows it. */
  private fun endsAsBareNumber(i: Int, max: Int): Boolean {
    val (said, number) = spokenNumberAt(words, i, vocabulary) ?: return false
    return number <= max && (i + said == words.size || words[i + said] in vocabulary.clauseBreaks)
  }

  /**
   * The number that ends just before word [end], with the word it starts at, or `null`: in "de
   * dix-sept à", "dix-sept" rather than "sept".
   */
  private fun numberEndingAt(end: Int): Pair<Int, Int>? =
      (0 until end).firstNotNullOfOrNull { start ->
        spokenNumberAt(words, start, vocabulary)
            ?.takeIf { (said, _) -> start + said == end }
            ?.let { (_, number) -> start to number }
      }

  /**
   * How many words of a [SpokenVocabulary.rangeJoins] end just before word [i], with the comma that
   * may come before it, or 0.
   */
  private fun rangeJoinEndingAt(i: Int): Int {
    val join = vocabulary.rangeJoins.maxOf { lengthEndingAt(i, it) }
    return if (join > 0 && words.getOrNull(i - join - 1) == ",") join + 1 else join
  }

  /**
   * A duration in minutes at [i] ("2 hours", "an hour and a half", "3h", "1h30", "half an hour", "a
   * quarter of an hour"), and its length.
   */
  private fun durationAt(i: Int): Pair<Long, Int>? {
    longestAt(words, i, vocabulary.partsOfAnHour)?.let { (length, minutes) ->
      return minutes.toLong() to length
    }
    val word = words.getOrNull(i) ?: return null
    val clock = Regex("(\\d+)h(\\d{2})?").matchEntire(word)
    val (minutes, length) =
        if (clock != null) {
          val hours = clock.groupValues[1].toLong()
          val extra = clock.groupValues[2]
          when {
            extra.isEmpty() -> hoursAt(i, hours, 1)
            extra.toLong() > 59 -> return null
            else -> hours * 60 + extra.toLong() to 1
          }
        } else {
          // "twenty five minutes", "an hour"
          val (said, count) =
              spokenNumberAt(words, i, vocabulary)
                  ?: (if (word in vocabulary.articles) 1 to 1 else return null)
          when (words.getOrNull(i + said)) {
            in vocabulary.minuteUnits -> count.toLong() to said + 1
            in vocabulary.hourUnits -> hoursAt(i, count.toLong(), said + 1)
            else -> return null
          }
        }
    return minutes.takeIf { it > 0 }?.let { it to length }
  }

  /**
   * [hours] said in the [length] words from [i], in minutes, with the minutes that may follow ("2h
   * et demie", "an hour and a quarter", "il y a 2h 30"), and how many words they all take.
   */
  private fun hoursAt(i: Int, hours: Long, length: Int): Pair<Long, Int> {
    val (said, minutes) = minutesAfterHourAt(i + length) ?: (0 to 0)
    return hours * 60 + minutes to length + said
  }

  /**
   * The minutes said at [i] after an hour, or after the hours of a duration: a phrase ("et demie",
   * "moins le quart"), a number with its unit ("2 hours and 20 minutes"), a number alone ("9h 30",
   * "9 heures trente") or a number taken from the hour ("10h moins 20"). Returns how many words
   * they take and the minutes, negative when taken from the hour, or `null`.
   */
  private fun minutesAfterHourAt(i: Int): Pair<Int, Int>? {
    longestAt(words, i, vocabulary.minutesAfterHour)?.let {
      return it
    }
    val join = anyAt(words, i, vocabulary.minuteJoins)
    minutesNumberAt(words, i + join, vocabulary)?.let { (length, minutes) ->
      if (words.getOrNull(i + join + length) in vocabulary.minuteUnits) {
        return join + length + 1 to minutes
      }
    }
    bareMinutesAt(i)?.let {
      return it
    }
    val minus = anyAt(words, i, vocabulary.minus)
    return if (minus > 0)
        bareMinutesAt(i + minus)?.let { (length, minutes) -> minus + length to -minutes }
    else null
  }

  /**
   * The minutes said as a number alone at [i], right after an hour, where
   * [SpokenVocabulary.bareMinutes] says they can be, and how many words they take. A number that
   * says something else isn't minutes: a strength ("à 9h 7 sur 10"), a quantity ("à 9 heures 3
   * fois", "à 9h 38 degrés") or another hour.
   */
  private fun bareMinutesAt(i: Int): Pair<Int, Int>? {
    if (!vocabulary.bareMinutes) return null
    val (length, minutes) = minutesNumberAt(words, i, vocabulary) ?: return null
    val next = i + length
    val saysOther =
        anyAt(words, next, vocabulary.outOf + vocabulary.quantities + vocabulary.clockWords)
    return if (saysOther > 0) null else length to minutes
  }

  /** "yesterday", "avant-hier": how many words it takes, or 0. */
  private fun readDay(i: Int): Int {
    val (length, days) = longestAt(words, i, vocabulary.daysAgo) ?: return 0
    daysAgo += days
    return length
  }

  /** "ce soir", "this morning": how many words it takes, or 0. */
  private fun readHalfOfDay(i: Int): Int {
    val morning = anyAt(words, i, vocabulary.thisMorning)
    if (morning > 0) halvesSaid += false
    val afternoon = anyAt(words, i, vocabulary.thisAfternoon)
    if (afternoon > 0) halvesSaid += true
    return morning + afternoon
  }

  /** "tomorrow", "lundi": a day that can't be placed. How many words it takes, or 0. */
  private fun readOtherDay(i: Int): Int =
      anyAt(words, i, vocabulary.otherDays).also { if (it > 0) otherDay = true }

  /**
   * A time of day: "15h30", "9h 30", "3:30 pm", "9 o'clock", "à 8 heures du soir". A number alone
   * isn't one, and neither is one said without [SpokenVocabulary.clockBefore] or "am" or "pm",
   * which could be a duration ("j'ai dormi 4 heures"). Returns how many words it takes, or 0.
   */
  private fun readClock(i: Int): Int {
    val clock = clockAt(i) ?: return 0
    if (!clock.saysHalfOfDay && !saysClock(i)) return 0
    if (inTimeRange(i - clock.wordsBefore, clock.wordsBefore + clock.length)) timeRange = true
    clockTimes += clock.minutesOfDay
    return clock.length
  }

  /**
   * A time of day said at word [i], whatever comes before it, or `null`. Without "am" or "pm", an
   * hour up to 12 could be morning or evening.
   */
  private fun clockAt(i: Int): Clock? {
    val word = words.getOrNull(i) ?: return null
    val clock = Regex("(\\d{1,2})h(\\d{2})?").matchEntire(word)
    var length: Int
    val hour: Int
    var minutes: Int
    // How many words the hour takes: "vingt-deux heures" takes two before "heures"
    var hourLength = 1
    if (clock != null) {
      hour = clock.groupValues[1].toInt()
      minutes = clock.groupValues[2].ifEmpty { "0" }.toInt()
      length = 1
    } else {
      val (said, number) = spokenNumberAt(words, i, vocabulary) ?: return null
      hour = number
      hourLength = said
      minutes = 0
      length = said + anyAt(words, i + said, vocabulary.clockWords)
    }
    // "9h et demie", "9 heures 30": only after an hour said as one
    if (clock?.groupValues?.get(2).isNullOrEmpty() && (clock != null || length > hourLength)) {
      minutesAfterHourAt(i + length)?.let { (said, more) ->
        minutes += more
        length += said
      }
    }
    // "nine fifteen am": minutes in words right after a bare hour
    if (clock == null && length == hourLength) {
      spokenMinutesAt(i, i + length)?.let { (said, more) ->
        minutes += more
        length += said
      }
    }
    // "half past 9 am", "twenty to 10 am"
    val (wordsBefore, minutesBefore) = minutesBeforeHourEndingAt(i) ?: (0 to 0)
    minutes += minutesBefore
    val morning = anyAt(words, i + length, vocabulary.morning)
    val afternoon = anyAt(words, i + length, vocabulary.afternoon)
    // A number needs "o'clock", "heures", "am" or "pm" to be a time
    if (length == hourLength && clock == null && morning + afternoon == 0) return null
    if (hour > 23 || minutes > 59) return null
    length += morning + afternoon
    val hours =
        when {
          hour > 12 || hour == 0 -> listOf(hour)
          morning > 0 -> listOf(hour % 12)
          afternoon > 0 -> listOf(hour % 12 + 12)
          else -> listOf(hour % 12, hour % 12 + 12)
        }
    // "moins le quart" takes the time back into the hour before
    val minutesOfDay = hours.map { Math.floorMod(it * 60 + minutes, MINUTES_PER_DAY) }
    return Clock(minutesOfDay, wordsBefore, length, morning + afternoon > 0)
  }

  /**
   * The minutes said at [at] right after an hour said in words at [hourAt], as in "nine fifteen
   * am", and how many words they take, or `null`. Only minutes in words from 10 on, followed by
   * "am" or "pm", are read: a transcript writes "9:15", and "6 10 am" or "nine five am" can be two
   * numbers. "pain eight ten am" is read as 8:10 on purpose, although it could be a strength of 8
   * at 10 am: said in words, these two numbers are most often a time.
   */
  private fun spokenMinutesAt(hourAt: Int, at: Int): Pair<Int, Int>? {
    if (words[hourAt].toIntOrNull() != null || words.getOrNull(at)?.toIntOrNull() != null) {
      return null
    }
    val (said, minutes) = minutesNumberAt(words, at, vocabulary) ?: return null
    val halfOfDay =
        anyAt(words, at + said, vocabulary.morning) + anyAt(words, at + said, vocabulary.afternoon)
    return if (minutes >= 10 && halfOfDay > 0) said to minutes else null
  }

  /**
   * The minutes said just before the hour at [i]: a phrase ("half past", "quarter to") or a number
   * and a join ("ten past", "twenty five to"). Returns how many words they take and the minutes,
   * negative when taken from the hour, or `null`. A join that also joins a range ("to") only takes
   * minutes over 12: "5 to 10 am" could be from 5 to 10, so it says no time.
   */
  private fun minutesBeforeHourEndingAt(i: Int): Pair<Int, Int>? {
    vocabulary.minutesBeforeHour
        .firstOrNull { lengthEndingAt(i, it.first) > 0 }
        ?.let { (phrase, minutes) ->
          return phrase.size to minutes
        }
    val (join, sign) =
        vocabulary.minuteJoinsBeforeHour.firstOrNull { lengthEndingAt(i, it.first) > 0 }
            ?: return null
    val end = i - join.size
    // "twenty five past": the two words of the number, or else its last one
    val (length, minutes) =
        minutesNumberAt(words, end - 2, vocabulary)?.takeIf { it.first == 2 }
            ?: minutesNumberAt(words, end - 1, vocabulary)
            ?: return null
    if (join in vocabulary.rangeJoins && minutes <= 12) return null
    return length + join.size to sign * minutes
  }

  /**
   * Whether the time of day said in the [length] words from [i] is one end of a range: another
   * time, or a number, joined to it by [SpokenVocabulary.rangeJoins] or said right next to it.
   */
  private fun inTimeRange(i: Int, length: Int): Boolean {
    // "à 9h, ou peut-être 10h", and "at 9 am or 10", where the other end leaves out its "am"
    val after = i + length
    val join = rangeJoinAt(words, after, vocabulary)
    if (clockAt(after + join) != null || join > 0 && endsAsBareNumber(after + join, 23)) {
      return true
    }
    // "de 9h jusqu'à 10h": the first end needs no "à" to be a time
    val end = i - rangeJoinEndingAt(i)
    if ((0 until end).any { k -> clockAt(k)?.let { k + it.length == end } == true }) return true
    // "at 9 or 10 am", "de 9 à 10h", "de dix-sept à dix-huit heures", but not "mal à la tête 7 à
    // 10h", where "à" says the time and 7 the strength
    val (start, before) = numberEndingAt(end) ?: return false
    val startsRange = vocabulary.timeRangeStarts.any { lengthEndingAt(start, it) > 0 }
    return before <= 23 && (startsRange || words.subList(end, i) !in vocabulary.clockBefore)
  }

  /** Whether [SpokenVocabulary.clockBefore] is said just before word [i], or isn't needed. */
  private fun saysClock(i: Int): Boolean =
      vocabulary.clockBefore.isEmpty() || vocabulary.clockBefore.any { lengthEndingAt(i, it) > 0 }

  /** How many words [phrase] takes if it ends just before word [i], or 0. */
  private fun lengthEndingAt(i: Int, phrase: Phrase): Int =
      if (i >= phrase.size && matchAt(words, i - phrase.size, phrase) == phrase.size) phrase.size
      else 0

  /**
   * A time of day read at a word.
   *
   * @property minutesOfDay the minutes of the day it could be: one, or one in the morning and one
   *   in the evening
   * @property wordsBefore how many words said before it give its minutes ("half past")
   * @property length how many words it takes from its hour on
   * @property saysHalfOfDay whether "am", "pm", "du matin" or "du soir" was said with it
   */
  private class Clock(
      val minutesOfDay: List<Int>,
      val wordsBefore: Int,
      val length: Int,
      val saysHalfOfDay: Boolean,
  )

  private companion object {
    const val MINUTES_PER_DAY = 24 * 60
    const val NOON = 12 * 60
  }
}
