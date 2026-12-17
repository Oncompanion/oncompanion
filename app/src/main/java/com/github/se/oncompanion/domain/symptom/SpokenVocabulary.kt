// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.symptom

import com.github.se.oncompanion.model.symptom.SymptomType

/** A phrase as [spokenWords]; a word ending in `*` matches any word starting with the rest. */
internal typealias Phrase = List<String>

/**
 * The words [parseSpokenSymptom] understands in one language. Phrases are written as spoken and
 * compared after [spokenWords], so accents, case and apostrophes don't matter.
 *
 * @param symptoms phrases for each symptom; [SymptomType.OTHER] is never drafted
 * @property negations words that negate the symptom said soon after them, in the same clause
 * @property negationsAfterNe words that only negate after "ne" ("je n'ai plus de fièvre"), as
 *   "plus" alone also means "more"
 * @param clauseNegations phrases that negate every symptom up to the end of their clause ("I don't
 *   think I have a fever")
 * @property listJoins words that join the last item of a list ("no fever, nausea or pain"): a
 *   negation goes on through the list
 * @property determiners small words a list of symptoms may have before each one ("the", "de")
 * @property clauseBreaks words that end what a negation applies to ("but", "mais")
 * @property groupJoins words that join symptoms said together ("the nausea and pain")
 * @property stateVerbs verbs that say the symptom after them is a state ("I'm tired"), which a
 *   plural ending ("are gone") doesn't say is over
 * @param endings phrases that say the symptom said just before them is over ("the nausea is gone")
 * @param pluralEndings phrases that say the symptoms said together just before them are over ("the
 *   nausea and pain are gone")
 * @param pronounEndings phrases that say the symptoms said before them are over, even in the clause
 *   before ("I had a headache but it's gone")
 * @param ignored phrases that look like a negation or a symptom but are neither
 * @param fillers words that may come between the words of a symptom or ignored phrase ("feel a bit
 *   sick", "pas très faim") without changing what it says
 * @property numbers numbers said as one word; digits are always understood
 * @param numberPhrases numbers said as several words that aren't a tens word and its units
 *   ("dix-sept", "quatre-vingts")
 * @param joinedUnits the units a word joins to a tens word, with that word ("vingt et une",
 *   "soixante et onze")
 * @param joinedNumberEnds what may follow units joined to a tens word, besides the end, a clause
 *   break or [strengthEnds]: the units may also start what is said next ("trente et une migraine")
 * @property teensAfterTens the tens followed by 10 to 19 rather than 1 to 9 ("soixante-dix",
 *   "quatre-vingt-douze")
 * @param outOf what joins an intensity and its scale ("7 out of 10")
 * @param rangeJoins what joins the two ends of a range of intensities, times or durations ("7 or
 *   maybe 8", "de 9h jusqu'à 10h"), after a comma or not; two numbers in a row ("7-8") are one too
 * @param strengthLinks what may come between a symptom and a strength said as a number alone
 *   ("nausea is about 6"); never "at", which says a time ("headache at 6")
 * @param strengthFor what says a strength is for the symptom said after it ("7 out of 10 for the
 *   nausea")
 * @param strengthEnds what may follow a strength said as a number alone ("nausée à 6, voilà"),
 *   besides the end, a clause break or another symptom; never a unit ("à 6 heures", "3 fois")
 * @property articles words that mean "one" before a duration ("an hour ago")
 * @param agoBefore what comes before a duration in the past ("il y a 2 heures")
 * @param agoAfter what comes after a duration in the past ("2 hours ago")
 * @param partsOfAnHour durations shorter than an hour said as one phrase ("half an hour", "un quart
 *   d'heure"), with their minutes
 * @param andAHalf what makes a strength a half ("7 and a half"), which isn't one strength
 * @property minuteUnits the words for minutes in a duration
 * @property hourUnits the words for hours in a duration
 * @param daysAgo days said by name, with how many days ago they are
 * @param otherDays days the parser can't place ("tomorrow", "lundi"): when one is said, the day and
 *   time stay empty rather than default to today
 * @param clockWords what makes a number a time of day ("9 o'clock", "9 heures")
 * @param clockBefore what must come before a time of day said without "am" or "pm" ("à 9h"), where
 *   it could also be a duration ("j'ai dormi 4h"); empty where it never could
 * @param timeRangeStarts what comes before the first end of a range of times joined by a word of
 *   [clockBefore] ("de 9 à 10h"), which tells it apart from a strength followed by a time ("mal à
 *   la tête 7 à 10h")
 * @param minutesAfterHour what adds minutes to, or takes them from, the hour or hours said before
 *   it ("9h et demie", "9h moins le quart", "an hour and a quarter")
 * @param minuteJoins what joins minutes that say their unit to the hours before them ("2 hours and
 *   20 minutes")
 * @property bareMinutes whether a number said right after an hour can be its minutes ("9h 30", "il
 *   y a 2 heures 30")
 * @param minus what takes the minutes said as a number after it from the hour before it ("10h moins
 *   20")
 * @param quantities what says the number before it is a quantity: a count ("3 fois"), a temperature
 *   ("38 degrés") or a dose ("2 comprimés"), so it isn't minutes
 * @param minutesBeforeHour what adds minutes to, or takes them from, the hour said after it ("half
 *   past 9 am", "quarter to 9 am")
 * @param minuteJoinsBeforeHour what joins minutes said as a number to the hour after it, with 1
 *   when they are added to it ("ten past 9 am") and -1 when they are taken from it ("twenty to 10
 *   am")
 * @param morning what says a time is before noon
 * @param afternoon what says a time is after noon
 * @param thisMorning what says, anywhere in what was said, that the times said are before noon ("ce
 *   matin à 1h")
 * @param thisAfternoon what says, anywhere in what was said, that the times said are after noon
 *   ("ce soir à 9h")
 */
internal class SpokenVocabulary(
    symptoms: Map<SymptomType, List<String>>,
    val negations: Set<String>,
    val negationsAfterNe: Set<String> = emptySet(),
    clauseNegations: List<String>,
    val listJoins: Set<String>,
    val determiners: Set<String>,
    val clauseBreaks: Set<String>,
    val groupJoins: Set<String>,
    val stateVerbs: Set<String>,
    endings: List<String>,
    pluralEndings: List<String>,
    pronounEndings: List<String>,
    ignored: List<String>,
    fillers: List<String>,
    val numbers: Map<String, Int>,
    numberPhrases: Map<String, Int>,
    joinedUnits: Map<String, Int>,
    joinedNumberEnds: List<String>,
    val teensAfterTens: Set<Int>,
    outOf: List<String>,
    rangeJoins: List<String>,
    strengthLinks: List<String>,
    strengthFor: List<String>,
    strengthEnds: List<String>,
    val articles: Set<String>,
    agoBefore: List<String>,
    agoAfter: List<String>,
    partsOfAnHour: Map<String, Int>,
    andAHalf: List<String>,
    val minuteUnits: Set<String>,
    val hourUnits: Set<String>,
    daysAgo: Map<String, Long>,
    otherDays: List<String>,
    clockWords: List<String>,
    clockBefore: List<String>,
    timeRangeStarts: List<String>,
    minutesAfterHour: Map<String, Int>,
    minuteJoins: List<String>,
    val bareMinutes: Boolean,
    minus: List<String>,
    quantities: List<String>,
    minutesBeforeHour: Map<String, Int>,
    minuteJoinsBeforeHour: Map<String, Int>,
    morning: List<String>,
    afternoon: List<String>,
    thisMorning: List<String>,
    thisAfternoon: List<String>,
) {
  val symptoms: List<Pair<Phrase, SymptomType>> = symptoms.flatMap { (type, phrases) ->
    phrases.map { spokenWords(it) to type }
  }
  val ignored: List<Phrase> = phrases(ignored)
  val clauseNegations: List<Phrase> = phrases(clauseNegations)
  val endings: List<Phrase> = phrases(endings)
  val pluralEndings: List<Phrase> = phrases(pluralEndings)
  val pronounEndings: List<Phrase> = phrases(pronounEndings)
  val fillers: List<Phrase> = phrases(fillers)
  /** [numbers] and [numberPhrases], for reading a number that may take several words. */
  val numberWords: List<Pair<Phrase, Int>> = withValues(numbers + numberPhrases)
  val joinedUnits: List<Pair<Phrase, Int>> = withValues(joinedUnits)
  val joinedNumberEnds: List<Phrase> = phrases(joinedNumberEnds)
  val outOf: List<Phrase> = phrases(outOf)
  val rangeJoins: List<Phrase> = phrases(rangeJoins)
  val strengthLinks: List<Phrase> = phrases(strengthLinks)
  val strengthFor: List<Phrase> = phrases(strengthFor)
  val strengthEnds: List<Phrase> = phrases(strengthEnds)
  val agoBefore: List<Phrase> = phrases(agoBefore)
  val agoAfter: List<Phrase> = phrases(agoAfter)
  val partsOfAnHour: List<Pair<Phrase, Int>> = withValues(partsOfAnHour)
  val andAHalf: List<Phrase> = phrases(andAHalf)
  /** Longest first, so "avant-hier" isn't read as "hier". */
  val daysAgo: List<Pair<Phrase, Long>> =
      daysAgo
          .map { (phrase, days) -> spokenWords(phrase) to days }
          .sortedByDescending { it.first.size }
  val otherDays: List<Phrase> = phrases(otherDays)
  val clockWords: List<Phrase> = phrases(clockWords)
  val clockBefore: List<Phrase> = phrases(clockBefore)
  val timeRangeStarts: List<Phrase> = phrases(timeRangeStarts)
  val minutesAfterHour: List<Pair<Phrase, Int>> = withValues(minutesAfterHour)
  val minuteJoins: List<Phrase> = phrases(minuteJoins)
  val minus: List<Phrase> = phrases(minus)
  val quantities: List<Phrase> = phrases(quantities)
  val minutesBeforeHour: List<Pair<Phrase, Int>> = withValues(minutesBeforeHour)
  val minuteJoinsBeforeHour: List<Pair<Phrase, Int>> = withValues(minuteJoinsBeforeHour)
  val morning: List<Phrase> = phrases(morning)
  val afternoon: List<Phrase> = phrases(afternoon)
  val thisMorning: List<Phrase> = phrases(thisMorning)
  val thisAfternoon: List<Phrase> = phrases(thisAfternoon)

  private fun phrases(list: List<String>): List<Phrase> = list.map(::spokenWords)

  private fun withValues(map: Map<String, Int>): List<Pair<Phrase, Int>> =
      map.map { (phrase, value) ->
        spokenWords(phrase) to value
      }

  companion object {
    /** The vocabulary for [language] (an ISO 639 code): French for "fr", English otherwise. */
    fun of(language: String): SpokenVocabulary = if (language == "fr") FRENCH else ENGLISH

    /** [text] without its lines starting with `//`, so the phrase lists can explain themselves. */
    private fun withoutComments(text: String): String =
        text.lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")

    /** The phrases in [text], separated by commas or new lines. */
    private fun phraseList(text: String): List<String> =
        withoutComments(text).split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * The phrases of each symptom in [text]: a symptom's name and a colon ("FATIGUE: tired,
     * exhausted"), then its phrases, on as many lines as needed.
     */
    private fun symptomTable(text: String): Map<SymptomType, List<String>> =
        withoutComments(text)
            .split(Regex("(?=\\b[A-Z_]+:)"))
            .filter { it.isNotBlank() }
            .associate {
              SymptomType.valueOf(it.substringBefore(':').trim()) to
                  phraseList(it.substringAfter(':'))
            }

    private val ENGLISH =
        SpokenVocabulary(
            symptoms =
                symptomTable(
                    """
                FATIGUE: tired, exhausted, fatigue*, worn out, wiped out, exhaustion,
                  feel drained, feeling drained, felt drained, no energy, low energy, zero energy,
                  out of energy, run down, knackered
                NAUSEA: nause*, queasy, feel sick, feeling sick, felt sick, sick to my stomach,
                  throw up, threw up, throwing up, vomit*, retch*, dry heav*, puke*, puking
                PAIN: pain, pains, painful, hurt*, ache*, aching, achy, sore*, backache*,
                  stomachache*, toothache*, earache*, bellyache*, cramp*, throbbing
                FEVER: fever*, a temperature, high temperature
                // The recognizer sometimes writes "head ache" in two words
                HEADACHE: headache*, head ache*, migraine*, head hurts, my head hurts,
                  head is pounding, pounding head*, head is killing me, head's killing me,
                  head is splitting, splitting head*
                APPETITE_LOSS: no appetite, lost my appetite, lost appetite, appetite is gone,
                  appetite has gone, appetite's gone, appetite is low, appetite is poor,
                  loss of appetite, not hungry, poor appetite, don't want to eat,
                  don't feel like eating, didn't feel like eating
                SLEEP_PROBLEMS: can't sleep, couldn't sleep, didn't sleep, haven't slept,
                  hardly slept, barely slept, slept badly, slept poorly, trouble sleeping,
                  awake all night, keep waking up, kept waking up, tossing and turning, insomni*,
                  sleep problem*, sleeping problem*, problem* sleeping, sleep issue*,
                  sleep trouble*, difficulty sleeping, hard to sleep, struggl* to sleep,
                  can't fall asleep, couldn't fall asleep, trouble falling asleep,
                  can't get to sleep, couldn't get to sleep, woke up several times,
                  woke up many times, woke up a lot, restless night, sleepless, up all night
                BREATHLESSNESS: short of breath, shortness of breath, out of breath, breathless*,
                  // The recognizer sometimes writes "breath" for "breathe"
                  can't breath*, hard to breath*, difficult to breath*, struggl* to breath*,
                  trouble breathing, difficulty breathing, problem* breathing,
                  hard time breathing, breathing problem*, breathing difficult*,
                  can't catch my breath, couldn't catch my breath, can't get my breath, winded
                """
                ),
            // "t" is what is left of "n't" ("don't" → "don t")
            negations =
                phraseList("no, not, t, without, never, nor, neither, none, nothing").toSet(),
            clauseNegations = phraseList("don't think, do not think, don't believe"),
            listJoins = setOf("or", "nor"),
            determiners = setOf("the", "a", "an", "any", "my", "some"),
            clauseBreaks =
                phraseList("but, and, though, although, however, except, then, otherwise, just")
                    .toSet() + ",",
            groupJoins = setOf(",", "and"),
            // "m" is what is left of "I'm"
            stateVerbs = setOf("m", "am", "was", "been", "feel", "feeling", "felt"),
            // "went away" and "disappeared" could be either: only the last symptom is over
            endings =
                phraseList(
                    """
                is gone, has gone, 's gone, went away, has gone away, is over, has passed,
                has stopped, disappeared, has disappeared
                """
                ),
            pluralEndings =
                phraseList(
                    "are gone, have gone, are over, have passed, have stopped, have disappeared"
                ),
            pronounEndings =
                phraseList(
                    """
                it's gone, it is gone, it has gone, it went away, it's over, it is over,
                it has passed, it stopped, it has stopped
                """
                ),
            ignored =
                phraseList(
                    """
                don't know, not sure
                // Not a symptom: "tired of waiting", "pain-free", "a drain was drained"...
                tired of, sick and tired, feel sick and tired, feeling sick and tired, pain free,
                fever free, hurt my feelings, no appetite problem*, no appetite issue*,
                no appetite loss, no energy problem*
                // "can't stop throwing up" negates nothing
                can't stop, couldn't stop
                // A good night, said with a negation
                didn't sleep badly
                """
                ),
            fillers =
                phraseList(
                    """
                really, very, so, quite, too, pretty, extremely, totally, completely, even, all,
                a bit, a little, kind of
                """
                ),
            numbers =
                mapOf(
                    "zero" to 0,
                    "one" to 1,
                    "two" to 2,
                    "three" to 3,
                    "four" to 4,
                    "five" to 5,
                    "six" to 6,
                    "seven" to 7,
                    "eight" to 8,
                    "nine" to 9,
                    "ten" to 10,
                    // For minutes and durations ("twenty past 9 am"), and too high to be a strength
                    "eleven" to 11,
                    "twelve" to 12,
                    "thirteen" to 13,
                    "fourteen" to 14,
                    "fifteen" to 15,
                    "sixteen" to 16,
                    "seventeen" to 17,
                    "eighteen" to 18,
                    "nineteen" to 19,
                    "twenty" to 20,
                    "thirty" to 30,
                    "forty" to 40,
                    "fifty" to 50,
                    "sixty" to 60,
                    "seventy" to 70,
                    "eighty" to 80,
                    "ninety" to 90,
                ),
            numberPhrases = emptyMap(),
            joinedUnits = emptyMap(),
            joinedNumberEnds = emptyList(),
            teensAfterTens = emptySet(),
            outOf = listOf("out of", "on", "over", "/"),
            // "and" for "between 7 and 8"
            rangeJoins = listOf("or", "to", "and", "till", "until", "or maybe", "maybe"),
            strengthLinks =
                phraseList(
                    """
                // "s" is what is left of "'s" ("nausea's about 6")
                is, s, was, about, around, roughly, approximately, maybe, like, a, at a, level
                // Where it hurts ("pain in my back 8")
                in, my, the, back, stomach, belly, head, leg, legs, arm, arms, knee, knees, foot,
                feet, neck, shoulder, shoulders, chest, throat, joints, muscles, hip, hips, hand,
                hands, tooth, teeth, ear, ears
                """
                ),
            strengthFor = listOf("for"),
            // A new sentence ("I", "it's") ends it too. Not "this morning": "headache 6 this
            // morning" could be a time
            strengthEnds =
                phraseList(
                    """
                ok, okay, now, right, thanks, thank you, i think, i guess, i, it, it's, my
                """
                ),
            articles = setOf("a", "an"),
            agoBefore = emptyList(),
            agoAfter = listOf("ago"),
            partsOfAnHour =
                mapOf(
                    "half an hour" to 30,
                    "a quarter of an hour" to 15,
                    "three quarters of an hour" to 45,
                    "3 quarters of an hour" to 45,
                ),
            andAHalf = listOf("and a half"),
            minuteUnits = setOf("minute", "minutes", "min", "mins"),
            hourUnits = setOf("hour", "hours", "hr", "hrs"),
            daysAgo = mapOf("yesterday" to 1, "day before yesterday" to 2),
            otherDays =
                phraseList(
                    """
                tomorrow, monday, tuesday, wednesday, thursday, friday, saturday, sunday,
                next week, last week
                """
                ),
            clockWords = listOf("o'clock"),
            // "o'clock", "am" and "pm" never say a duration
            clockBefore = emptyList(),
            // No word must come before a time, so a number before "to" is always a range
            timeRangeStarts = emptyList(),
            // For durations ("an hour and a quarter"): no one says them after "o'clock"
            minutesAfterHour =
                mapOf("and a half" to 30, "and a quarter" to 15, "and three quarters" to 45),
            minuteJoins = listOf("and"),
            // "9 o'clock 30" isn't said: minutes come before the hour ("half past 9")
            bareMinutes = false,
            minus = emptyList(),
            quantities = emptyList(),
            minutesBeforeHour = mapOf("half past" to 30, "quarter past" to 15, "quarter to" to -15),
            minuteJoinsBeforeHour = mapOf("past" to 1, "to" to -1),
            morning = listOf("am", "in the morning"),
            afternoon = listOf("pm", "in the afternoon", "in the evening", "at night"),
            thisMorning = listOf("this morning"),
            thisAfternoon = listOf("this afternoon", "this evening", "tonight"),
        )

    private val FRENCH =
        SpokenVocabulary(
            symptoms =
                symptomTable(
                    """
                FATIGUE: fatigu*, épuis*, suis crevé, suis crevée, sens crevé, sens crevée,
                  suis à plat, sens à plat, pas d'énergie, n'ai plus d'énergie, aucune énergie,
                  sans énergie, suis naze, sens naze, suis lessivé*, sens lessivé*
                NAUSEA: nausé*, envie de vomir, vomi*, mal au cœur, barbouill*, haut-le-cœur,
                  tout rendu, envie de gerber
                // "mal" alone isn't pain: "je me sens mal", "pas mal". "j'ai mal" is, unless it
                // starts a longer phrase ("j'ai mal dormi")
                PAIN: douleur*, ai mal, mal au, mal aux, mal à la, mal à l', mal partout, fait mal,
                  mal de dos, mal de ventre, mal de gorge, maux de ventre, douloureu*, crampe*,
                  courbatu*, élancement*
                FEVER: fièvre*, de la température
                HEADACHE: mal à la tête, mal de tête, maux de tête, mal au crâne, mal de crâne,
                  fait mal à la tête, fait mal au crâne, migraine*, céphalée*
                APPETITE_LOSS: pas faim, plus faim, pas d'appétit, n'ai plus d'appétit,
                  aucun appétit, perte d'appétit, manque d'appétit, pas envie de manger,
                  plus envie de manger, aucune envie de manger, perdu l'appétit, peu d'appétit,
                  appétit coupé, coupé l'appétit
                SLEEP_PROBLEMS: mal dormi, pas dormi, peu dormi, pas pu dormir, mal à dormir,
                  peux pas dormir, arrive pas à dormir, insomnie*, mauvaise nuit, nuit blanche,
                  dors mal, pas fermé l'œil, trouble* du sommeil, problème* de sommeil,
                  problème* du sommeil, mal à m'endormir, pas à m'endormir, pas pu m'endormir,
                  réveillé* plusieurs fois, réveillé* toute la nuit, me réveille la nuit,
                  sommeil agité, nuit agitée
                BREATHLESSNESS: essouffl*, souffle court, manque de souffle, mal à respirer,
                  respire mal, manque d'air, peine à respirer,
                  // Not "étouff*": "il fait étouffant" is the weather
                  j'étouffe, sens étouffé*, suffoqu*, difficulté* à respirer,
                  difficulté* respiratoire*, difficile de respirer, dur de respirer,
                  respire difficilement, respirer difficilement, bout de souffle, souffle coupé
                """
                ),
            negations = phraseList("pas, sans, aucun, aucune, jamais, ni, rien").toSet(),
            negationsAfterNe = setOf("plus"),
            clauseNegations = phraseList("crois pas, pense pas"),
            listJoins = setOf("ou", "ni"),
            // After spokenWords, "d'" and "l'" are "d" and "l"
            determiners = setOf("de", "des", "du", "d", "la", "le", "les", "l", "mes", "ma", "mon"),
            clauseBreaks =
                phraseList("mais, et, cependant, pourtant, sauf, puis, sinon, juste").toSet() + ",",
            groupJoins = setOf(",", "et"),
            stateVerbs = setOf("suis", "sens", "sentais", "etais", "ete"),
            endings =
                phraseList(
                    "est passé*, est parti*, a disparu, est tombé*, s'est arrêté*, est fini*"
                ),
            pluralEndings =
                phraseList(
                    """
                sont passé*, sont parti*, ont disparu, sont tombé*, se sont arrêté*, sont fini*
                """
                ),
            pronounEndings =
                phraseList("c'est passé, c'est parti, c'est fini, ça a disparu, ça s'est arrêté"),
            ignored =
                phraseList(
                    """
                // "pas mal de" is "quite a lot of"; "je ne sais pas" negates nothing
                pas mal de, sais pas
                // Not a symptom: out of stock, uneasy, "I struggle to", a nap, it saddens me
                est épuisé*, sont épuisé*, mal à l'aise, du mal à la, du mal à l', sen* mal au,
                sen* mal aux, sen* mal à la, sen* mal à l', un peu dormi, fait mal au cœur
                // Hungrier than usual
                plus faim que
                """
                ),
            fillers =
                phraseList(
                    "très, vraiment, trop, complètement, tellement, super, si, assez, encore, un peu"
                ),
            numbers =
                mapOf(
                    "zéro" to 0,
                    "un" to 1,
                    "une" to 1,
                    "deux" to 2,
                    "trois" to 3,
                    "quatre" to 4,
                    "cinq" to 5,
                    "six" to 6,
                    "sept" to 7,
                    "huit" to 8,
                    "neuf" to 9,
                    "dix" to 10,
                    // For minutes and durations ("9 heures trente"), and too high to be a strength
                    "onze" to 11,
                    "douze" to 12,
                    "treize" to 13,
                    "quatorze" to 14,
                    "quinze" to 15,
                    "seize" to 16,
                    "vingt" to 20,
                    "trente" to 30,
                    "quarante" to 40,
                    "cinquante" to 50,
                    "soixante" to 60,
                    // Said in Switzerland, and "septante" and "nonante" in Belgium
                    "septante" to 70,
                    "huitante" to 80,
                    "nonante" to 90,
                ),
            // "dix" takes no units: "dix-sept" to "dix-neuf" are numbers of their own
            numberPhrases =
                mapOf(
                    "dix-sept" to 17,
                    "dix-huit" to 18,
                    "dix-neuf" to 19,
                    "quatre-vingt" to 80,
                    "quatre-vingts" to 80,
                ),
            joinedUnits = mapOf("et un" to 1, "et une" to 1, "et onze" to 11),
            // A unit, the other end of a range, a half of the day or a day. Not "heure": in "à 9h
            // trente et une heure après", "une heure" is a duration
            joinedNumberEnds =
                phraseList(
                    """
                minutes, min, heures, h, à, ou, jusqu'à, du matin, de l'après-midi, du soir,
                ce matin, cet après-midi, ce soir, hier, avant-hier
                """
                ),
            teensAfterTens = setOf(60, 80),
            outOf = listOf("sur", "/"),
            // "et" for "entre 7 et 8"
            rangeJoins =
                listOf(
                    "ou",
                    "à",
                    "et",
                    "jusqu'à",
                    "ou peut-être",
                    "peut-être",
                    "voire",
                    "ou plutôt",
                ),
            // "à 6" says a strength, but "à 6 heures" a time: a strength ends what is said of it
            strengthLinks =
                phraseList(
                    """
                est, était, à, de, environ, à peu près, autour de, genre, peut-être
                // Where it hurts ("mal au dos à 9")
                dos, ventre, bras, jambe, jambes, genou, genoux, pied, pieds, cou, nuque, épaule,
                épaules, poitrine, gorge, estomac, hanche, hanches, main, mains, dent, dents,
                oreille, oreilles, articulations, muscles
                """
                ),
            strengthFor = listOf("pour"),
            // A new sentence ("j'ai", "c'est") ends it too. Not "ce matin": "mal à la tête à 6 ce
            // matin" is a time
            strengthEnds =
                phraseList(
                    """
                ok, d'accord, voilà, quoi, hein, bon, merci, maintenant, je pense, je crois, j', je,
                c'est, ça, il, elle
                """
                ),
            articles = emptySet(),
            agoBefore = listOf("il y a"),
            agoAfter = emptyList(),
            partsOfAnHour =
                mapOf(
                    "une demi-heure" to 30,
                    "une demie heure" to 30,
                    "un quart d'heure" to 15,
                    "trois quarts d'heure" to 45,
                    "3 quarts d'heure" to 45,
                ),
            andAHalf = listOf("et demie", "et demi"),
            minuteUnits = setOf("minute", "minutes", "min"),
            hourUnits = setOf("heure", "heures", "h"),
            daysAgo = mapOf("hier" to 1, "avant-hier" to 2),
            otherDays =
                phraseList(
                    """
                demain, lundi, mardi, mercredi, jeudi, vendredi, samedi, dimanche,
                semaine prochaine, semaine dernière
                """
                ),
            clockWords = listOf("h", "heure", "heures"),
            clockBefore = listOf("à", "vers"),
            // "entre 9 et 10h" needs none: "et" never says the time
            timeRangeStarts = listOf("de"),
            minutesAfterHour =
                mapOf(
                    "et demie" to 30,
                    "et demi" to 30,
                    "et quart" to 15,
                    "et trois quarts" to 45,
                    "moins le quart" to -15,
                    "moins quart" to -15,
                ),
            minuteJoins = listOf("et"),
            bareMinutes = true,
            minus = listOf("moins"),
            quantities = listOf("fois", "degré*", "de fièvre", "de température", "comprimé*"),
            minutesBeforeHour = emptyMap(),
            minuteJoinsBeforeHour = emptyMap(),
            morning = listOf("du matin"),
            afternoon = listOf("de l'après-midi", "du soir"),
            thisMorning = listOf("ce matin"),
            thisAfternoon = listOf("cet après-midi", "ce soir"),
        )
  }
}
