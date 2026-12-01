// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import com.github.se.oncompanion.model.symptom.SymptomType.FATIGUE
import com.github.se.oncompanion.model.symptom.SymptomType.NAUSEA
import com.github.se.oncompanion.model.symptom.SymptomType.OTHER
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests of [PickedSymptoms]. */
class PickedSymptomsTest {

  @Test
  fun picks_goThroughTheRouteUnchanged() {
    // The picks to (their route argument)
    val cases =
        listOf(
            PickedSymptoms() to "",
            PickedSymptoms(listOf(NAUSEA)) to "NAUSEA",
            PickedSymptoms(listOf(NAUSEA, FATIGUE), mapOf(NAUSEA to 4)) to "NAUSEA:4,FATIGUE",
            PickedSymptoms(listOf(OTHER, NAUSEA), mapOf(OTHER to 10, NAUSEA to 1)) to
                "OTHER:10,NAUSEA:1",
        )
    for ((picked, arg) in cases) {
      assertEquals(arg, picked.toArg())
      assertEquals(picked, PickedSymptoms.fromArg(arg))
    }
  }

  @Test
  fun whatCantBeRead_isLeftOut() {
    // A route argument to (what is picked from it)
    val cases =
        listOf(
            null to PickedSymptoms(),
            " " to PickedSymptoms(),
            "SNEEZING" to PickedSymptoms(),
            "nausea" to PickedSymptoms(),
            "SNEEZING:3,FATIGUE" to PickedSymptoms(listOf(FATIGUE)),
            "NAUSEA:4,NAUSEA:6" to PickedSymptoms(listOf(NAUSEA), mapOf(NAUSEA to 4)),
            "NAUSEA:0" to PickedSymptoms(listOf(NAUSEA)),
            "NAUSEA:11" to PickedSymptoms(listOf(NAUSEA)),
            "NAUSEA:high" to PickedSymptoms(listOf(NAUSEA)),
            "NAUSEA:" to PickedSymptoms(listOf(NAUSEA)),
            "NAUSEA,,FATIGUE" to PickedSymptoms(listOf(NAUSEA, FATIGUE)),
        )
    for ((arg, expected) in cases) {
      assertEquals("$arg", expected, PickedSymptoms.fromArg(arg))
    }
  }
}
