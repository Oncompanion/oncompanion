// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

/**
 * A block of the PDF, as tall as it is drawn, that is never cut in two by a page break.
 *
 * @property content what it draws
 * @property height how much of a page it takes
 * @property keepWithNext whether it moves to the next page with the block after it, so a heading
 *   never ends a page
 * @property repeat what a page starts with when a break puts this block at its top: the table's
 *   header before a row, a day's heading before its entry
 */
internal data class PdfBlock<T>(
    val content: T,
    val height: Float,
    val keepWithNext: Boolean = false,
    val repeat: PdfBlock<T>? = null,
)

/**
 * [blocks] in their order on pages [pageHeight] tall, so nothing is cut or lost: a block that
 * doesn't fit starts the next page, with the heading it [PdfBlock.repeat]s, and takes the blocks
 * that [PdfBlock.keepWithNext] it along. A block taller than a page is alone on its page.
 */
internal fun <T> paginate(blocks: List<PdfBlock<T>>, pageHeight: Float): List<List<T>> {
  val pages = mutableListOf(mutableListOf<T>())
  var used = 0f
  fun place(block: PdfBlock<T>) {
    if (used > 0 && used + block.height > pageHeight) {
      pages += mutableListOf<T>()
      used = 0f
      block.repeat?.let { place(it) }
    }
    pages.last() += block.content
    used += block.height
  }
  var start = 0
  while (start < blocks.size) {
    // A block and those it keeps with move together, when they fit on one page
    var end = start
    while (end < blocks.lastIndex && blocks[end].keepWithNext) end++
    val group = blocks.subList(start, end + 1)
    val height = group.sumOf { it.height.toDouble() }.toFloat()
    if (used > 0 && used + height > pageHeight && height <= pageHeight) {
      pages += mutableListOf<T>()
      used = 0f
      group.first().repeat?.let { place(it) }
    }
    group.forEach { place(it) }
    start = end + 1
  }
  return pages
}
