// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull

/**
 * Fails unless [actual] was found and holds the same content as [expected], once
 * [withoutServerFields] has cleared what the server or the repository sets on saving (its
 * `createdAt`, a generated ID).
 */
fun <T : Any> assertSameContent(expected: T, actual: T?, withoutServerFields: (T) -> T) {
  assertNotNull(actual)
  assertEquals(withoutServerFields(expected), withoutServerFields(actual!!))
}
