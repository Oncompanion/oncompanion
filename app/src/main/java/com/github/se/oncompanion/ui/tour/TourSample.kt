// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.medication.DailyDoses
import com.github.se.oncompanion.ui.common.TodayMedication
import com.github.se.oncompanion.ui.overview.NextUp
import com.github.se.oncompanion.ui.overview.TodayItemKind
import java.time.LocalDate
import java.time.LocalTime

// The sample day both tours show, Alex's: the patient sees it as theirs, a caregiver as the day of
// someone they follow. Names read the same in every language.

/** The patient of the sample day. */
internal const val SAMPLE_PATIENT = "Alex"

/** The members of Alex's circle; the first is the caregiver taking the tour. */
internal val SAMPLE_MEMBERS = listOf("Marc", "Sophie")

/** The ID of everything sample: never a real document's. */
internal const val SAMPLE = "tour-sample"

/** The time of the sample day, which sets the Overview's light. */
internal val MORNING: LocalTime = LocalTime.of(9, 30)

/** A yoga class at 10:00, the sample day's next up. */
@Composable
internal fun sampleNextUp(today: LocalDate) =
    NextUp(
        TodayItemKind.EVENT,
        SAMPLE,
        stringResource(R.string.tour_sample_event),
        today.atTime(MORNING.plusMinutes(30)),
        stringResource(R.string.tour_sample_place),
    )

/** Two medications, one taken. Drug names and doses read the same in every language. */
internal val SAMPLE_MEDICATIONS =
    listOf(
        TodayMedication(
            "$SAMPLE-1",
            "$SAMPLE-1",
            "Ondansetron 8 mg",
            dailyDoses = DailyDoses(2, null),
            dosesPerDay = 2,
        ),
        TodayMedication(
            "$SAMPLE-2",
            "$SAMPLE-2",
            "Dexamethasone 4 mg",
            dailyDoses = DailyDoses(1, null),
            dosesPerDay = 1,
            taken = 1,
        ),
    )
