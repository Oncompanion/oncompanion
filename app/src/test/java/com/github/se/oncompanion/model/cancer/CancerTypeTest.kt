// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.cancer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tests of [CancerType]. */
class CancerTypeTest {

  @Test
  fun keys_areTheOnesSavedInProfiles() {
    // Profiles store these names: renaming one would lose the type of every profile saved with it
    assertEquals(
        listOf(
            "BLADDER",
            "BONE",
            "BRAIN",
            "BREAST",
            "CERVICAL",
            "COLORECTAL",
            "ENDOMETRIAL",
            "ESOPHAGEAL",
            "GALLBLADDER",
            "HEAD_AND_NECK",
            "KIDNEY",
            "LARYNGEAL",
            "LEUKEMIA",
            "LEUKEMIA_ALL",
            "LEUKEMIA_AML",
            "LEUKEMIA_CLL",
            "LEUKEMIA_CML",
            "LIVER",
            "LUNG",
            "HODGKIN_LYMPHOMA",
            "NON_HODGKIN_LYMPHOMA",
            "MELANOMA",
            "MESOTHELIOMA",
            "MULTIPLE_MYELOMA",
            "MYELODYSPLASTIC_SYNDROME",
            "NEUROENDOCRINE_TUMOR",
            "ORAL",
            "OVARIAN",
            "PANCREATIC",
            "PROSTATE",
            "SKIN_NON_MELANOMA",
            "SOFT_TISSUE_SARCOMA",
            "STOMACH",
            "TESTICULAR",
            "THYROID",
        ),
        CancerType.entries.map { it.name },
    )
  }

  @Test
  fun fromStored_readsKeysAndTheEnglishNamesSavedBeforeKeys() {
    for (type in CancerType.entries) {
      assertEquals(type, CancerType.fromStored(type.name))
      assertEquals(type, CancerType.fromStored(type.englishName))
    }
  }

  @Test
  fun fromStored_textTheUserTyped_isNoType() {
    for (typed in listOf("Rare cancer XYZ", "", "breast", "Breast", "Cancer du sein")) {
      assertNull(typed, CancerType.fromStored(typed))
    }
  }

  @Test
  fun fromName_recognizesANameTypedInFull_ignoringCaseAndAccents() {
    val names =
        mapOf(
            CancerType.BREAST to "Cancer du sein",
            CancerType.LEUKEMIA to "Leucémie",
            CancerType.LEUKEMIA_AML to "Leucémie aiguë myéloïde (LAM)",
        )
    val cases =
        listOf(
            "Cancer du sein" to CancerType.BREAST,
            "cancer du sein" to CancerType.BREAST,
            "leucemie" to CancerType.LEUKEMIA,
            "LEUCÉMIE AIGUË MYÉLOÏDE (LAM)" to CancerType.LEUKEMIA_AML,
            "Leucémie " to null,
            "Cancer du se" to null,
            "Breast cancer" to null,
            "" to null,
        )
    for ((typed, expected) in cases) {
      assertEquals(typed, expected, CancerType.fromName(typed, names))
    }
  }
}
