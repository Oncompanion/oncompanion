// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.symptom

/**
 * [name] without case or extra spaces, to compare two names of a symptom: "Hiccups" and " hiccups"
 * are the same "Other" symptom.
 */
internal fun sameName(name: String): String =
    name.trim().lowercase().split(SPACES).joinToString(" ")

private val SPACES = Regex("""\s+""")
