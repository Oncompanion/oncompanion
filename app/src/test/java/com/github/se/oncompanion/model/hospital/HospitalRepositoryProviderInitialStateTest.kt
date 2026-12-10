// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.hospital

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** Checks untouched provider initialization without Android, Firebase or HTTP adapters. */
class HospitalRepositoryProviderInitialStateTest {
  @Test
  fun initialProviderIsManualOnlyBeforeAnyConfigurationOrReset() = runTest {
    val (type, provider) = freshProvider()
    assertFalse(type.getMethod("isConfigured").invoke(provider) as Boolean)
    val repository = type.getMethod("getRepository").invoke(provider) as HospitalRepository
    for ((query, expected) in
        listOf(
            "" to HospitalSearchResult.Success(emptyList()),
            "  " to HospitalSearchResult.Success(emptyList()),
            "Geneva" to HospitalSearchResult.Error(HospitalSearchError.SERVICE),
        )) assertEquals("Initial search: '$query'", expected, repository.searchHospitals(query))
  }

  @Test
  fun earlierOverridesCannotContaminateAnotherInitialProvider() {
    val (firstType, first) = freshProvider()
    val fake = FakeHospitalRepository()
    firstType.getMethod("setRepository", HospitalRepository::class.java).invoke(first, fake)
    val (secondType, second) = freshProvider()
    assertNotSame(firstType, secondType)
    assertSame(fake, firstType.getMethod("getRepository").invoke(first))
    assertNotSame(fake, secondType.getMethod("getRepository").invoke(second))
    assertFalse(secondType.getMethod("isConfigured").invoke(second) as Boolean)
  }

  private fun freshProvider(): Pair<Class<*>, Any> {
    // Loading a new copy avoids resetting the singleton before checking its actual initializer.
    val type = InitialProviderLoader().loadClass("$PACKAGE.HospitalRepositoryProvider")
    return type to type.getField("INSTANCE").get(null)
  }

  private class InitialProviderLoader : ClassLoader(HospitalRepository::class.java.classLoader) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> =
        synchronized(this) {
          // A changed default must fail before creating Firebase credentials or real HTTP adapters.
          if (
              name.startsWith("com.google.firebase.") ||
                  name.startsWith("$PACKAGE.FirebaseHospitalProxyTokens") ||
                  name.startsWith("$PACKAGE.UrlConnectionHospital")
          ) {
            throw AssertionError(
                "Provider initialization must not require Firebase or HTTP adapters: $name"
            )
          }
          // Share API/result types so callers can use the reloaded implementation normally.
          val sharedContract = CONTRACTS.any { name == it || name.startsWith("$it$") }
          val type =
              if (name.startsWith("$PACKAGE.") && !sharedContract) {
                findLoadedClass(name)
                    ?: run {
                      val path = name.replace('.', '/') + ".class"
                      val bytes =
                          checkNotNull(parent.getResourceAsStream(path)) { "Missing class: $name" }
                              .use { it.readBytes() }
                      defineClass(name, bytes, 0, bytes.size)
                    }
              } else super.loadClass(name, false)
          if (resolve) resolveClass(type)
          type
        }
  }

  private companion object {
    const val PACKAGE = "com.github.se.oncompanion.model.hospital"
    val CONTRACTS =
        setOf(
            HospitalRepository::class.java.name,
            HospitalSearchResult::class.java.name,
            HospitalSearchError::class.java.name,
            Hospital::class.java.name,
        )
  }
}
