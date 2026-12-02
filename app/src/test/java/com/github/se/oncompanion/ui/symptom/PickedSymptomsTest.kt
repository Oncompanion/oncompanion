// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType.FATIGUE
import com.github.se.oncompanion.model.symptom.SymptomType.NAUSEA
import com.github.se.oncompanion.model.symptom.SymptomType.OTHER
import java.time.LocalDate
import java.time.LocalTime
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

  @Test
  fun theTimeAndTexts_areReadFromTheirArgs_andWhatCantBeReadIsLeftOut() {
    val note = "b".repeat(SymptomEntry.MAX_NOTES_LENGTH + 1)
    val name = "c".repeat(SymptomEntry.MAX_OTHER_NAME_LENGTH + 1)
    // The day, time, note and name to (what is filled in from them)
    val cases =
        listOf(
            listOf("2026-12-01", "21:00", "After lunch", "Hiccups") to
                PickedSymptoms(
                    listOf(NAUSEA),
                    date = LocalDate.of(2026, 12, 1),
                    time = LocalTime.of(21, 0),
                    notes = "After lunch",
                    otherName = "Hiccups",
                ),
            listOf(null, null, null, null) to PickedSymptoms(listOf(NAUSEA)),
            listOf("yesterday", "25:00", null, null) to PickedSymptoms(listOf(NAUSEA)),
            listOf(null, null, note, name) to
                PickedSymptoms(
                    listOf(NAUSEA),
                    notes = note.dropLast(1),
                    otherName = name.dropLast(1),
                ),
        )
    for ((args, expected) in cases) {
      val (date, time, notes, otherName) = args
      assertEquals(
          "$args",
          expected,
          PickedSymptoms.fromArgs("NAUSEA", date, time, notes, otherName),
      )
    }
  }
}
