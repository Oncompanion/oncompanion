// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests of [paginate]: how the blocks of the summary PDF are shared out on its pages. */
class SummaryPdfPagesTest {

  private fun block(name: String, height: Float = 30f, repeat: String? = null) =
      PdfBlock(name, height, repeat = repeat?.let { PdfBlock(it, 10f) })

  private fun heading(name: String) = PdfBlock(name, 10f, keepWithNext = true)

  @Test
  fun blocksThatFit_areOnOnePage() {
    assertEquals(
        listOf(listOf("a", "b", "c")),
        paginate(listOf(block("a"), block("b"), block("c")), 100f),
    )
  }

  @Test
  fun blocksThatDontFit_continueOnTheNextPages_inTheirOrder_withNothingLost() {
    val blocks = (1..10).map { block("$it") }

    val pages = paginate(blocks, 100f)

    assertEquals(
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("10")),
        pages,
    )
  }

  @Test
  fun aBlockIsNeverCut_itStartsTheNextPage_evenWithRoomLeft() {
    // 60 of 100 used: a block of 50 doesn't fit in the 40 left
    val pages = paginate(listOf(block("a", 60f), block("b", 50f)), 100f)

    assertEquals(listOf(listOf("a"), listOf("b")), pages)
  }

  @Test
  fun aHeading_movesToTheNextPage_withWhatFollowsIt() {
    // The day's heading would fit, but not its first entry: both move
    val pages =
        paginate(
            listOf(block("a", 60f), heading("entries"), heading("5 Nov"), block("entry", 25f)),
            100f,
        )

    assertEquals(listOf(listOf("a"), listOf("entries", "5 Nov", "entry")), pages)
  }

  @Test
  fun aBlockAtTheTopOfANewPage_followsItsRepeatedHeading() {
    val cases =
        listOf(
            // A table row after its header
            listOf(
                block("header", 10f),
                block("row 1", 40f),
                block("row 2", 40f, repeat = "header"),
            ) to listOf(listOf("header", "row 1"), listOf("header", "row 2")),
            // An entry after its day, continued
            listOf(
                block("5 Nov", 10f),
                block("09:00", 40f),
                block("10:00", 40f, repeat = "5 Nov (continued)"),
            ) to listOf(listOf("5 Nov", "09:00"), listOf("5 Nov (continued)", "10:00")),
        )
    for ((blocks, expected) in cases) {
      assertEquals(expected, paginate(blocks, 60f))
    }
  }

  @Test
  fun aHeadingIsntRepeated_whenItsBlockFitsOnItsPage() {
    val pages = paginate(listOf(block("row 1"), block("row 2", repeat = "header")), 100f)

    assertEquals(listOf(listOf("row 1", "row 2")), pages)
  }

  @Test
  fun aBlockTallerThanAPage_isAloneOnItsPage() {
    val cases =
        listOf(
            listOf(block("a"), block("tall", 150f), block("b")) to
                listOf(listOf("a"), listOf("tall"), listOf("b")),
            // First, it doesn't leave an empty page before it
            listOf(block("tall", 150f), block("b")) to listOf(listOf("tall"), listOf("b")),
            // With a heading kept with it, the two can't fit together on any page: the heading
            // stays where it is rather than move to a page of its own
            listOf(block("a"), heading("5 Nov"), block("tall", 150f)) to
                listOf(listOf("a", "5 Nov"), listOf("tall")),
        )
    for ((blocks, expected) in cases) {
      assertEquals(expected, paginate(blocks, 100f))
    }
  }

  @Test
  fun nothing_isOneEmptyPage() {
    assertEquals(listOf(emptyList<String>()), paginate(emptyList<PdfBlock<String>>(), 100f))
  }
}
