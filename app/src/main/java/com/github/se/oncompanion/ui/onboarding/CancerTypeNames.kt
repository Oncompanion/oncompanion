// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.onboarding

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.cancer.CancerType

/** This type's name, in the phone's language. */
@get:StringRes
val CancerType.label: Int
  get() =
      when (this) {
        CancerType.BLADDER -> R.string.cancer_type_bladder
        CancerType.BONE -> R.string.cancer_type_bone
        CancerType.BRAIN -> R.string.cancer_type_brain
        CancerType.BREAST -> R.string.cancer_type_breast
        CancerType.CERVICAL -> R.string.cancer_type_cervical
        CancerType.COLORECTAL -> R.string.cancer_type_colorectal
        CancerType.ENDOMETRIAL -> R.string.cancer_type_endometrial
        CancerType.ESOPHAGEAL -> R.string.cancer_type_esophageal
        CancerType.GALLBLADDER -> R.string.cancer_type_gallbladder
        CancerType.HEAD_AND_NECK -> R.string.cancer_type_head_and_neck
        CancerType.KIDNEY -> R.string.cancer_type_kidney
        CancerType.LARYNGEAL -> R.string.cancer_type_laryngeal
        CancerType.LEUKEMIA -> R.string.cancer_type_leukemia
        CancerType.LEUKEMIA_ALL -> R.string.cancer_type_leukemia_all
        CancerType.LEUKEMIA_AML -> R.string.cancer_type_leukemia_aml
        CancerType.LEUKEMIA_CLL -> R.string.cancer_type_leukemia_cll
        CancerType.LEUKEMIA_CML -> R.string.cancer_type_leukemia_cml
        CancerType.LIVER -> R.string.cancer_type_liver
        CancerType.LUNG -> R.string.cancer_type_lung
        CancerType.HODGKIN_LYMPHOMA -> R.string.cancer_type_hodgkin_lymphoma
        CancerType.NON_HODGKIN_LYMPHOMA -> R.string.cancer_type_non_hodgkin_lymphoma
        CancerType.MELANOMA -> R.string.cancer_type_melanoma
        CancerType.MESOTHELIOMA -> R.string.cancer_type_mesothelioma
        CancerType.MULTIPLE_MYELOMA -> R.string.cancer_type_multiple_myeloma
        CancerType.MYELODYSPLASTIC_SYNDROME -> R.string.cancer_type_myelodysplastic_syndrome
        CancerType.NEUROENDOCRINE_TUMOR -> R.string.cancer_type_neuroendocrine_tumor
        CancerType.ORAL -> R.string.cancer_type_oral
        CancerType.OVARIAN -> R.string.cancer_type_ovarian
        CancerType.PANCREATIC -> R.string.cancer_type_pancreatic
        CancerType.PROSTATE -> R.string.cancer_type_prostate
        CancerType.SKIN_NON_MELANOMA -> R.string.cancer_type_skin_non_melanoma
        CancerType.SOFT_TISSUE_SARCOMA -> R.string.cancer_type_soft_tissue_sarcoma
        CancerType.STOMACH -> R.string.cancer_type_stomach
        CancerType.TESTICULAR -> R.string.cancer_type_testicular
        CancerType.THYROID -> R.string.cancer_type_thyroid
      }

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
