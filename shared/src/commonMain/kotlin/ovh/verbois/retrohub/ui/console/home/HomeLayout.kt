package ovh.verbois.retrohub.ui.console.home

/**
 * Logical positions of the landscape home, in dp, on one left margin: the category chips on top, the
 * section title, then a row of covers (the selected one bigger, then three more) and one framed panel
 * on the right with the same top and bottom as the selected cover.
 */
internal class HomeLayout private constructor(
    val width: Float,
    val height: Float,
    val categoryTop: Float,
    val categoryBoxSize: Float,
    val gap: Float,
    val inset: Float,
    val titleTop: Float,
    val titleHeight: Float,
    val rowTop: Float,
    val panelStart: Float,
    val coverSize: Float,
) {
    /** The selected chip is bigger than the others. */
    val selectedBoxSize = categoryBoxSize * SELECTED_BOX_RATIO
    val categoryHeight = selectedBoxSize
    val categoryCenter = categoryTop + categoryHeight / 2
    val categoryIconSize = categoryBoxSize * 0.62f
    val categoryPitch = selectedBoxSize + gap
    val panelWidth = width - inset - panelStart
    val panelTop = rowTop
    val panelBottom = rowTop + coverSize
    val panelHeight = coverSize
    val rowStart = inset
    val rowCenter = rowTop + coverSize / 2

    /** The covers after the selected one are smaller. */
    val smallSize = coverSize * SMALL_RATIO

    /** The selected chip never moves: the row slides under it. One chip (Catalogue, for Recent) sits before it, on the margin. */
    val anchor = inset + categoryBoxSize / 2 + categoryPitch

    /** With the Catalogue page open the chips shrink into the header, next to the wordmark. */
    val compactAnchor = inset + COMPACT_START + categoryBoxSize * COMPACT_SCALE / 2
    val compactPitch = categoryPitch * COMPACT_SCALE
    val compactCenter = HEADER_HEIGHT / 2 + 3f

    /** Top of the page that opens under the categories, and its place once the header is compact. */
    private val compactPageTop = HEADER_HEIGHT + gap / 2

    private fun mix(from: Float, to: Float, open: Float) = from + (to - from) * open

    /** Horizontal centre of the category [index] while the selection is at [position]. */
    fun categoryCenterX(index: Int, position: Float, open: Float = 0f): Float =
        mix(anchor, compactAnchor, open) + mix(categoryPitch, compactPitch, open) * (index - position)

    fun categoryCenterY(open: Float = 0f): Float = mix(categoryCenter, compactCenter, open)

    fun chipScale(open: Float): Float = mix(1f, COMPACT_SCALE, open)

    fun pageTop(open: Float): Float = mix(titleTop, compactPageTop, open)

    /** Horizontal centre of the cover at [relative] places from the selected one. */
    fun center(relative: Int): Float = when {
        relative == 0 -> rowStart + coverSize / 2
        relative > 0 -> rowStart + coverSize + gap + smallSize / 2 + (relative - 1) * (smallSize + gap)
        else -> rowStart - gap - smallSize / 2 + (relative + 1) * (smallSize + gap)
    }

    /** One cover before the selection, for the slide, and the four shown plus one coming in. */
    fun visibleIndices(selectedIndex: Int, count: Int): IntRange {
        if (count == 0) return IntRange.EMPTY
        return (selectedIndex - 1).coerceAtLeast(0)..(selectedIndex + SHOWN).coerceAtMost(count - 1)
    }

    /** The covers that stay on screen: the selected one and the next three. */
    fun shown(relative: Int): Boolean = relative in 0 until SHOWN

    /** A category chip fades out as it crosses the side margins, so none is ever cut in half. */
    fun chipAlpha(center: Float, open: Float = 0f): Float {
        val half = categoryBoxSize / 2 * chipScale(open)
        // The clock and the battery sit at the end of the header.
        val end = width - inset - mix(0f, HEADER_END, open)
        val inside = minOf(center + half - inset, end - (center - half)) / (half * 2)
        return ((inside - 0.7f) / 0.3f).coerceIn(0f, 1f)
    }

    fun horizontalEdgeAlpha(center: Float): Float = minOf(center / EDGE, (width - center) / EDGE).coerceIn(0f, 1f)

    companion object {
        const val SHOWN = 4
        const val SMALL_RATIO = 0.73f
        const val SELECTED_BOX_RATIO = 1.14f
        private const val EDGE = 24f
        const val COMPACT_SCALE = 0.62f
        const val HEADER_HEIGHT = 56f
        private const val COMPACT_START = 150f
        private const val HEADER_END = 120f

        /** The shell's header uses the same side margin, so the wordmark lines up with everything below. */
        const val MARGIN = 20f

        fun fit(width: Float, height: Float, titleHeight: Float = 18f): HomeLayout {
            val gap = (height * 0.03f).coerceIn(6f, 16f)
            val inset = MARGIN
            val box = (height * 0.13f).coerceIn(40f, 56f)
            val categoryTop = (height * 0.145f).coerceAtMost((height - box * SELECTED_BOX_RATIO - titleHeight - 96f).coerceAtLeast(8f))
            val titleTop = categoryTop + box * SELECTED_BOX_RATIO + gap
            val rowTop = titleTop + titleHeight + gap
            val rowBottom = (height * 0.87f).coerceAtMost(height - gap).coerceAtLeast(rowTop + 48f)
            val panelWidth = (width * 0.29f).coerceIn(200f, 360f).coerceAtMost(width * 0.5f)
            val panelStart = width - inset - panelWidth
            val rowWidth = (panelStart - gap * 2 - inset).coerceAtLeast(96f)
            val byWidth = (rowWidth - gap * (SHOWN - 1)) / (1f + (SHOWN - 1) * SMALL_RATIO)
            val cover = minOf(byWidth, rowBottom - rowTop, 220f).coerceAtLeast(40f)
            return HomeLayout(
                width = width,
                height = height,
                categoryTop = categoryTop,
                categoryBoxSize = box,
                gap = gap,
                inset = inset,
                titleTop = titleTop,
                titleHeight = titleHeight,
                rowTop = rowTop,
                panelStart = panelStart,
                coverSize = cover,
            )
        }
    }
}
