// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.cancer

/**
 * A common cancer type, in plain language, suggested while the user types their cancer type. The
 * user can also keep their own text, so the list only needs the common cases.
 *
 * A picked type is saved as its constant's [name] (e.g. `BREAST`), not as its displayed name, so it
 * shows in the phone's language even after the language changes. These names are stored in
 * profiles: never rename one.
 *
 * @property englishName the name profiles stored before types were saved by key, read back as this
 *   type (see [fromStored])
 */
enum class CancerType(val englishName: String) {
  BLADDER("Bladder cancer"),
  BONE("Bone cancer"),
  BRAIN("Brain tumor"),
  BREAST("Breast cancer"),
  CERVICAL("Cervical cancer"),
  COLORECTAL("Colorectal cancer"),
  ENDOMETRIAL("Endometrial (uterine) cancer"),
  ESOPHAGEAL("Esophageal cancer"),
  GALLBLADDER("Gallbladder cancer"),
  HEAD_AND_NECK("Head and neck cancer"),
  KIDNEY("Kidney cancer"),
  LARYNGEAL("Laryngeal cancer"),
  LEUKEMIA("Leukemia"),
  LEUKEMIA_ALL("Leukemia – acute lymphoblastic (ALL)"),
  LEUKEMIA_AML("Leukemia – acute myeloid (AML)"),
  LEUKEMIA_CLL("Leukemia – chronic lymphocytic (CLL)"),
  LEUKEMIA_CML("Leukemia – chronic myeloid (CML)"),
  LIVER("Liver cancer"),
  LUNG("Lung cancer"),
  HODGKIN_LYMPHOMA("Lymphoma – Hodgkin"),
  NON_HODGKIN_LYMPHOMA("Lymphoma – non-Hodgkin"),
  MELANOMA("Melanoma"),
  MESOTHELIOMA("Mesothelioma"),
  MULTIPLE_MYELOMA("Multiple myeloma"),
  MYELODYSPLASTIC_SYNDROME("Myelodysplastic syndrome (MDS)"),
  NEUROENDOCRINE_TUMOR("Neuroendocrine tumor"),
  ORAL("Oral cancer"),
  OVARIAN("Ovarian cancer"),
  PANCREATIC("Pancreatic cancer"),
  PROSTATE("Prostate cancer"),
  SKIN_NON_MELANOMA("Skin cancer (non-melanoma)"),
  SOFT_TISSUE_SARCOMA("Soft tissue sarcoma"),
  STOMACH("Stomach cancer"),
  TESTICULAR("Testicular cancer"),
  THYROID("Thyroid cancer");

  /** Reading a saved cancer type, and recognizing a typed one. */
  companion object {

    /**
     * The type a profile's saved cancer type [value] stands for: its key, or the English name it
     * was saved with before keys. `null` for text the user typed themselves, shown as typed.
     */
    fun fromStored(value: String): CancerType? = entries.firstOrNull {
      it.name == value || it.englishName == value
    }

    /**
     * The type whose name in [names] (the names in the phone's language) is [text], ignoring case
     * and accents, so a name typed in full is saved like a picked one; `null` if none is.
     */
    fun fromName(text: String, names: Map<CancerType, String>): CancerType? =
        names.entries.firstOrNull { (_, name) -> CancerTypes.sameName(name, text) }?.key
  }
}
