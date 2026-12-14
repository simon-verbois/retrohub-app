package ovh.verbois.retrohub.emulation

import kotlin.math.min

/** Where to place the game image and the touch controls, depending on the screen and the console. */
data class GameLayout(val game: NormRect, val controls: ControlsPlacement)

enum class ControlsPlacement {
    /** No on-screen controls (controller connected). */
    NONE,

    /** The game uses the full viewport; controls float above its lower corners. */
    OVERLAY,

    /** Portrait: the controls fill the bottom of the screen, below the game. */
    BELOW,

    /** Landscape: controls on both sides of the game. */
    SIDES,

    /** Landscape with a very wide image (DS side by side): controls in the bottom corners. */
    BOTTOM_CORNERS,
}

object GameLayouts {
    /**
     * [aspect] is the width/height ratio of the image the core produces (for the DS, that of the
     * chosen layout). Sizes are in pixels, the result in normalized coordinates.
     */
    fun compute(
        width: Float,
        height: Float,
        aspect: Float,
        touchControls: Boolean,
        topInset: Float = 0f,
        /** Native size (square pixels): the image is enlarged by a whole number of times. */
        native: Pair<Int, Int>? = null,
        portraitCentered: Boolean = false,
        /** Real button size in pixels, including the player's control scale. */
        controlsUnit: Float = min(width, height) / 8f,
        portraitControlRows: Float = 5.5f,
        preset: TouchPreset = TouchPreset.COMFORT,
    ): GameLayout {
        val layout = place(width, height, aspect, touchControls, topInset, portraitCentered, controlsUnit, portraitControlRows, preset)
        if (native == null) return layout
        val (nw, nh) = native
        val gw = layout.game.width * width
        val gh = layout.game.height * height
        val factor = minOf(gw / nw, gh / nh).toInt()
        if (factor < 1) return layout
        val w = nw * factor / width
        val h = nh * factor / height
        val left = layout.game.left + (layout.game.width - w) / 2
        val top = if (layout.controls == ControlsPlacement.SIDES ||
            layout.controls == ControlsPlacement.NONE || layout.controls == ControlsPlacement.OVERLAY
        ) {
            layout.game.top + (layout.game.height - h) / 2
        } else {
            layout.game.top
        }
        return layout.copy(game = NormRect(left, top, w, h))
    }

    private fun place(
        width: Float,
        height: Float,
        aspect: Float,
        touchControls: Boolean,
        topInset: Float,
        portraitCentered: Boolean,
        unit: Float,
        portraitControlRows: Float,
        preset: TouchPreset,
    ): GameLayout {
        val portrait = height > width
        if (!touchControls) return GameLayout(fit(width, height, 0f, 0f, width, height, aspect, center = true), ControlsPlacement.NONE)
        if (preset == TouchPreset.OVERLAY) return GameLayout(fit(width, height, 0f, 0f, width, height, aspect, center = true), ControlsPlacement.OVERLAY)
        if (portrait) {
            val rows = portraitControlRows * if (preset == TouchPreset.COMPACT) 0.85f else 0.92f
            val areaHeight = (height - unit * rows - topInset).coerceAtLeast(1f)
            return GameLayout(fit(width, height, 0f, topInset, width, areaHeight, aspect, center = portraitCentered), ControlsPlacement.BELOW)
        }
        // Landscape: keep side columns for the thumbs if the image stays large enough.
        val side = (unit * if (preset == TouchPreset.COMPACT) 2.8f else 3.1f).coerceAtMost(width * 0.4f)
        val sides = fit(width, height, side, 0f, width - 2 * side, height, aspect, center = true)
        if (preset == TouchPreset.COMPACT) return GameLayout(sides, ControlsPlacement.SIDES)
        val shoulder = (unit * 2.1f).coerceAtMost(width * 0.4f)
        val corners = fit(width, height, shoulder, 0f, width - 2 * shoulder, (height - unit * 3.1f).coerceAtLeast(1f), aspect, center = false)
        return if (sides.width * sides.height >= corners.width * corners.height) {
            GameLayout(sides, ControlsPlacement.SIDES)
        } else {
            GameLayout(corners, ControlsPlacement.BOTTOM_CORNERS)
        }
    }

    /** The largest rectangle of ratio [aspect] in the given area, horizontally centered. */
    private fun fit(screenW: Float, screenH: Float, x: Float, y: Float, w: Float, h: Float, aspect: Float, center: Boolean): NormRect {
        var gw = w
        var gh = w / aspect
        if (gh > h) {
            gh = h
            gw = h * aspect
        }
        val left = x + (w - gw) / 2
        val top = if (center) y + (h - gh) / 2 else y
        return NormRect(left / screenW, top / screenH, gw / screenW, gh / screenH)
    }

    /** Width/height ratio of the DS image depending on the screen layout. */
    fun dsAspect(layout: DsLayout, console: String = "nds", swap: Boolean = false): Float = if (console == "3ds") {
        when (layout) {
            DsLayout.STACKED -> 400f / 480f
            DsLayout.SIDE_BY_SIDE -> 720f / 240f
            DsLayout.MAIN_LARGE -> if (swap) (320f * 4 + 400) / (240 * 4) else (400f * 4 + 320) / (240 * 4)
            DsLayout.TOP_ONLY -> if (swap) 320f / 240f else 400f / 240f
        }
    } else {
        when (layout) {
            DsLayout.STACKED -> 256f / 384f

            DsLayout.SIDE_BY_SIDE -> 512f / 192f

            // Hybrid (melonDS on Android: ratio 2): main screen ×2 and the other as a thumbnail beside it.
            DsLayout.MAIN_LARGE -> (256f * 2 + 256f) / (192f * 2)

            DsLayout.TOP_ONLY -> 256f / 192f
        }
    }

    /** Recommended layout: stacked in portrait, side by side in landscape. */
    fun defaultDsLayout(portrait: Boolean): DsLayout = if (portrait) DsLayout.STACKED else DsLayout.SIDE_BY_SIDE
}
