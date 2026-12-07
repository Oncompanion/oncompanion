// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.cancer

import java.text.Normalizer

/**
 * Matching of what the user types against the names of the [CancerType]s, ignoring case and
 * accents.
 */
object CancerTypes {

  /** Queries shorter than this give no suggestions, so the list doesn't open after one letter. */
  const val MIN_QUERY_LENGTH = 2

  /**
   * Up to [limit] entries of [catalog] matching [query], ignoring case and accents. An entry
   * matches if the query appears at the start of the entry or at the start of one of its words
   * ("myel" matches "Leukemia – acute myeloid (AML)"). Entries starting with the query come first,
   * then the others, each group in alphabetical order. An entry equal to the query is not suggested
   * (it is already typed).
   */
  fun suggest(query: String, catalog: List<String>, limit: Int = 5): List<String> {
    val needle = fold(query.trim())
    if (needle.length < MIN_QUERY_LENGTH) return emptyList()
    return catalog
        .mapNotNull { entry ->
          val folded = fold(entry)
          val start = matchStart(folded, needle)
          if (start == null || folded == needle) null else Triple(entry, folded, start)
        }
        .sortedWith(compareBy({ if (it.third == 0) 0 else 1 }, { it.second }))
        .take(limit)
        .map { it.first }
  }

  /**
   * The characters of [entry] matched by [query] (see [suggest]), e.g. to show them in bold, or
   * `null` if it doesn't match.
   */
  fun matchRange(entry: String, query: String): IntRange? {
    val needle = fold(query.trim())
    if (needle.isEmpty()) return null
    val start = matchStart(fold(entry), needle) ?: return null
    return start until start + needle.length
  }

  /** Whether [a] and [b] are the same name, ignoring case and accents. */
  fun sameName(a: String, b: String): Boolean = fold(a) == fold(b)

  /** First word start in [text] where [needle] begins, or `null`. */
  private fun matchStart(text: String, needle: String): Int? =
      text.indices.firstOrNull { i ->
        (i == 0 || !text[i - 1].isLetterOrDigit()) && text.startsWith(needle, i)
      }

  /**
   * Lowercase without accents, character by character so indices stay aligned with the original
   * text ("é" → "e").
   */
  private fun fold(text: String): String =
      text
          .map { c -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0].lowercaseChar() }
          .joinToString("")
}
