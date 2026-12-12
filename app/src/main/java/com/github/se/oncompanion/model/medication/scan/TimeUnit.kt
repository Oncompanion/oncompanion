// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication.scan

private const val DAYS_IN_A_WEEK = 7
private const val DAYS_IN_A_MONTH = 30

/**
 * A unit a duration or a cycle is counted in, with its words in French, English and German, in
 * lowercase without accents: the one list the scan and the dose count both read, so a new word is
 * added once. [shortWords] count only after a number ("3 j", "toutes les 3 sem"): alone, "j" is any
 * letter.
 */
internal enum class TimeUnit(
    val days: Int,
    val words: List<String>,
    val shortWords: List<String> = emptyList(),
) {
  DAY(1, listOf("jour", "day", "tag", "tage", "tagen"), shortWords = listOf("j")),
  WEEK(DAYS_IN_A_WEEK, listOf("semaine", "week", "woche", "wochen"), shortWords = listOf("sem")),
  MONTH(DAYS_IN_A_MONTH, listOf("mois", "month", "monat", "monate", "monaten"));

  companion object {
    /**
     * The words before a cycle's number: "tous les 21 jours", "every 3 months", "alle 2 Wochen".
     */
    const val EVERY = """tous les|toutes les|every|alle"""

    /** [words] as the alternatives of a regex; the word boundary after them keeps "tagen" whole. */
    fun alternativesOf(words: List<String>): String = words.joinToString("|")

    /**
     * A cycle of days, weeks or months, which says how often and not for how long: "tous les 21
     * jours", "toutes les 3 sem", "alle 3 Monate".
     */
    val CYCLE =
        Regex(
            """\b(?:$EVERY)\s+\d+\s*(?:""" +
                alternativesOf(entries.flatMap { it.words + it.shortWords }) +
                """)s?\b"""
        )
  }
}
