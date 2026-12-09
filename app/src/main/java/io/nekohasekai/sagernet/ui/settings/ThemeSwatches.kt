package io.nekohasekai.sagernet.ui.settings

import android.content.Context
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.utils.Theme

/**
 * Colour and label for each of the app's 21 built-in themes.
 *
 * The theme picker used to be a dialog holding a 4-column grid of dots, which asks the user
 * to imagine what "Blue Grey" looks like on their own screen and costs three interactions to
 * open. A swatch row answers that directly and removes the dialog from the D-pad path.
 *
 * The colours come from the same `R.array.material_colors` integer array the old picker used,
 * so the two cannot drift: `ColorPickerPreference` treats array index 0 as theme id 1, and
 * [valueAt] applies the same mapping.
 */
object ThemeSwatches {

    fun colors(context: Context): List<Int> =
        context.resources.getIntArray(R.array.material_colors).toList()

    fun label(context: Context, index: Int): String =
        context.getString(labelRes(valueAt(index)))

    /** The persisted [Theme] constant for a swatch index. */
    fun valueAt(index: Int): Int = index + 1

    /**
     * The swatch index for a persisted [Theme] constant.
     *
     * Theme ids are 1-based while the swatch row is 0-based, so the mapping is id - 1.
     * An unset preference (0) resolves to [Theme.PINK_SSR], which is the app's default
     * theme and sits at index 1 — treating it as id 1 marked "Red" as selected.
     */
    fun indexOf(themeId: Int): Int {
        if (themeId == 0) return Theme.PINK_SSR - 1
        return (themeId - 1).coerceIn(0, COLORS_COUNT - 1)
    }

    /** Kept in sync with `R.array.material_colors`. */
    private const val COLORS_COUNT = 21

    private fun labelRes(themeId: Int): Int = when (themeId) {
        Theme.RED -> R.string.theme_red
        Theme.PINK_SSR -> R.string.theme_pink_ssr
        Theme.PINK -> R.string.theme_pink
        Theme.PURPLE -> R.string.theme_purple
        Theme.DEEP_PURPLE -> R.string.theme_deep_purple
        Theme.INDIGO -> R.string.theme_indigo
        Theme.BLUE -> R.string.theme_blue
        Theme.LIGHT_BLUE -> R.string.theme_light_blue
        Theme.CYAN -> R.string.theme_cyan
        Theme.TEAL -> R.string.theme_teal
        Theme.GREEN -> R.string.theme_green
        Theme.LIGHT_GREEN -> R.string.theme_light_green
        Theme.LIME -> R.string.theme_lime
        Theme.YELLOW -> R.string.theme_yellow
        Theme.AMBER -> R.string.theme_amber
        Theme.ORANGE -> R.string.theme_orange
        Theme.DEEP_ORANGE -> R.string.theme_deep_orange
        Theme.BROWN -> R.string.theme_brown
        Theme.GREY -> R.string.theme_grey
        Theme.BLUE_GREY -> R.string.theme_blue_grey
        Theme.BLACK -> R.string.theme_black
        else -> R.string.theme_pink_ssr
    }
}