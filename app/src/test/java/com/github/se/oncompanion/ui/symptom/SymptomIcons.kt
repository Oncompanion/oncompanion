// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import com.github.se.oncompanion.R

/**
 * Every icon a logged symptom could draw: one per symptom, the check-in's "More…" dots, and the
 * generic heart. A screen's icon is checked against all of them, so drawing the wrong one fails.
 */
val everySymptomIcon =
    listOf(
        R.drawable.ic_symptom_fatigue,
        R.drawable.ic_symptom_nausea,
        R.drawable.ic_symptom_pain,
        R.drawable.ic_symptom_fever,
        R.drawable.ic_symptom_headache,
        R.drawable.ic_symptom_appetite,
        R.drawable.ic_symptom_sleep,
        R.drawable.ic_symptom_breathlessness,
        R.drawable.ic_symptom_more,
        R.drawable.ic_symptoms,
    )
