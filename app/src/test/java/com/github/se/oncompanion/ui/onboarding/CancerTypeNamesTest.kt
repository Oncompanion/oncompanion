// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.onboarding

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.cancer.CancerType
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of the names of the [CancerType]s, through [label]. */
@RunWith(AndroidJUnit4::class)
class CancerTypeNamesTest {

  private fun names(locale: Locale): List<String> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
    val resources = context.createConfigurationContext(config).resources
    return CancerType.entries.map { resources.getString(it.label) }
  }

  @Test
  fun everyType_hasItsOwnName_inEnglishAndFrench() {
    for (locale in listOf(Locale.ENGLISH, Locale.FRENCH)) {
      val names = names(locale)
      names.forEach { assertTrue("$locale: blank name", it.isNotBlank()) }
      // Two types with the same name couldn't be told apart, nor typed in full
      assertEquals("$locale: $names", names.size, names.map { it.lowercase() }.toSet().size)
    }
  }

  @Test
  fun englishNames_areTheNamesSavedBeforeKeys() {
    assertEquals(CancerType.entries.map { it.englishName }, names(Locale.ENGLISH))
  }
}
