package io.nekohasekai.sagernet.utils

import android.content.Context
import android.content.res.Configuration
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore

/**
 * Density override for TV panels.
 *
 * A TV reports the density of a monitor, not of a screen watched from three metres. A 1080p
 * panel typically reports 320 dpi, which makes 14sp body text about 4 mm tall — comfortable at
 * arm's length, uncomfortably small across a living room. Android's own TV guidelines solve
 * this with a larger type scale, but this app carries a lot of layout that assumes phone
 * metrics (list rows, switches, the stats bar), so scaling the density itself is both simpler
 * and more uniform: every dp and sp grows together and nothing needs a TV-specific layout.
 *
 * The override is applied by wrapping the activity's base context, because that is the only
 * place a modified [Configuration] survives long enough for the whole view hierarchy to be
 * inflated against it.
 */
object TvScale {

    /** Index into `R.array.tv_interface_scale_values`; 2 is "Comfortable" (115%). */
    const val DEFAULT_INDEX = 2

    private val FACTORS = floatArrayOf(
        0.85f, // compact
        1.00f, // default
        1.15f, // comfortable
        1.30f, // large
        1.50f, // largest
    )

    /** The multiplier for the current setting, or 1.0 when the override does not apply. */
    fun factor(): Float {
        if (!SagerNet.isTv) return 1f
        val index = DataStore.tvInterfaceScale
        return FACTORS.getOrElse(index) { FACTORS[DEFAULT_INDEX] }
    }

    /**
     * A copy of [base] with the TV scale folded into its density, or [base] itself when the
     * scale is 1.0.
     *
     * Both `density` and `scaledDensity` are scaled. Scaling only `density` would enlarge
     * every layout dimension while leaving text at its original size, which is exactly the
     * combination that makes a TV interface look broken.
     *
     * The scaled density is derived from the *original* one rather than from the already
     * scaled value, so applying this twice cannot compound the user's system font scale.
     */
    fun apply(base: Context): Context {
        val scale = factor()
        if (scale == 1f) return base

        val configuration = Configuration(base.resources.configuration)
        val metrics = base.resources.displayMetrics
        configuration.densityDpi = (metrics.densityDpi * scale).toInt().coerceAtLeast(1)

        return base.createConfigurationContext(configuration).also { scaled ->
            // `createConfigurationContext` recomputes density from densityDpi, but
            // scaledDensity keeps the *user's* font scale on top of the derived density, so
            // the two stay consistent without reading any private field. On API 34+ the
            // metrics object may be marked immutable, in which case the text simply keeps
            // the density-derived size instead of taking the accessibility font scale.
            try {
                scaled.resources.displayMetrics.scaledDensity =
                    scaled.resources.displayMetrics.density *
                            (metrics.scaledDensity / metrics.density)
            } catch (_: UnsupportedOperationException) {
            }
        }
    }

    /** Human-readable scale for the settings summary. */
    fun describe(context: Context): String =
        context.getString(R.string.interface_scale, (factor() * 100).toInt().toString())

    /** The default value, resolved without a Context so it can be used during inflation. */
    fun defaultFactor(): Float = FACTORS[DEFAULT_INDEX]
}