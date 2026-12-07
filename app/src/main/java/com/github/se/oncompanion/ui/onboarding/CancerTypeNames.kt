// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.onboarding

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.cancer.CancerType

// A map rather than a `when`: one branch per type would be too many. Every type has an entry,
// checked by the test that reads each type's name
private val labels: Map<CancerType, Int> =
    mapOf(
        CancerType.BLADDER to R.string.cancer_type_bladder,
        CancerType.BONE to R.string.cancer_type_bone,
        CancerType.BRAIN to R.string.cancer_type_brain,
        CancerType.BREAST to R.string.cancer_type_breast,
        CancerType.CERVICAL to R.string.cancer_type_cervical,
        CancerType.COLORECTAL to R.string.cancer_type_colorectal,
        CancerType.ENDOMETRIAL to R.string.cancer_type_endometrial,
        CancerType.ESOPHAGEAL to R.string.cancer_type_esophageal,
        CancerType.GALLBLADDER to R.string.cancer_type_gallbladder,
        CancerType.HEAD_AND_NECK to R.string.cancer_type_head_and_neck,
        CancerType.KIDNEY to R.string.cancer_type_kidney,
        CancerType.LARYNGEAL to R.string.cancer_type_laryngeal,
        CancerType.LEUKEMIA to R.string.cancer_type_leukemia,
        CancerType.LEUKEMIA_ALL to R.string.cancer_type_leukemia_all,
        CancerType.LEUKEMIA_AML to R.string.cancer_type_leukemia_aml,
        CancerType.LEUKEMIA_CLL to R.string.cancer_type_leukemia_cll,
        CancerType.LEUKEMIA_CML to R.string.cancer_type_leukemia_cml,
        CancerType.LIVER to R.string.cancer_type_liver,
        CancerType.LUNG to R.string.cancer_type_lung,
        CancerType.HODGKIN_LYMPHOMA to R.string.cancer_type_hodgkin_lymphoma,
        CancerType.NON_HODGKIN_LYMPHOMA to R.string.cancer_type_non_hodgkin_lymphoma,
        CancerType.MELANOMA to R.string.cancer_type_melanoma,
        CancerType.MESOTHELIOMA to R.string.cancer_type_mesothelioma,
        CancerType.MULTIPLE_MYELOMA to R.string.cancer_type_multiple_myeloma,
        CancerType.MYELODYSPLASTIC_SYNDROME to R.string.cancer_type_myelodysplastic_syndrome,
        CancerType.NEUROENDOCRINE_TUMOR to R.string.cancer_type_neuroendocrine_tumor,
        CancerType.ORAL to R.string.cancer_type_oral,
        CancerType.OVARIAN to R.string.cancer_type_ovarian,
        CancerType.PANCREATIC to R.string.cancer_type_pancreatic,
        CancerType.PROSTATE to R.string.cancer_type_prostate,
        CancerType.SKIN_NON_MELANOMA to R.string.cancer_type_skin_non_melanoma,
        CancerType.SOFT_TISSUE_SARCOMA to R.string.cancer_type_soft_tissue_sarcoma,
        CancerType.STOMACH to R.string.cancer_type_stomach,
        CancerType.TESTICULAR to R.string.cancer_type_testicular,
        CancerType.THYROID to R.string.cancer_type_thyroid,
    )

/** This type's name, in the phone's language. */
@get:StringRes
val CancerType.label: Int
  get() = labels.getValue(this)

/** The name of every [CancerType] in the phone's language, to suggest and recognize them. */
@Composable
fun cancerTypeNames(): Map<CancerType, String> =
    CancerType.entries.associateWith { stringResource(it.label) }

/**
 * The text shown for a profile's saved cancer type [stored]: the type's name in the phone's
 * language when it is one of the [CancerType]s (see [CancerType.fromStored]), otherwise the text
 * the user typed.
 */
@Composable
fun cancerTypeText(stored: String): String =
    CancerType.fromStored(stored)?.let { stringResource(it.label) } ?: stored
