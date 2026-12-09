package io.nekohasekai.sagernet.ui.settings

import androidx.annotation.DrawableRes

/**
 * One row of the settings screen.
 *
 * The screen used to be a single 315-line preference XML plus a 300-line fragment that
 * mixed inflation, listener wiring and cross-setting dependencies. Modelling a row as data
 * rather than as an inflated `Preference` keeps three concerns apart:
 *
 * - [SettingsCatalog] declares *what* exists, grouped by feature domain.
 * - [SettingsController] decides *what happens* when a row is touched.
 * - `SettingsAdapter` decides *how it looks*, and nothing else.
 *
 * Adding a setting is therefore one entry plus one branch in the controller, instead of an
 * XML edit, a `findPreference` lookup and a listener in a 300-line `onCreatePreferences`.
 */
sealed interface SettingsItem {

    /** Stable identity, used for DiffUtil, for persisting collapsed state and for testing. */
    val key: String

    /** Leading icon. */
    @get:DrawableRes
    val icon: Int

    /** Main label. */
    val title: CharSequence

    /**
     * Secondary line. For a [Toggle] this explains what the switch does; for a [Navigation]
     * it shows the current effective value, which is what the old settings screen did with
     * `useSimpleSummaryProvider`.
     */
    val summary: CharSequence?

    /** False for rows that do not apply to the current mode; they are shown dimmed. */
    val enabled: Boolean

    /**
     * A row that opens another screen or a dialog.
     *
     * @param value the current effective value, rendered on the right when it is short
     *   enough to be useful (a theme name, "1080p", a port number).
     */
    data class Navigation(
        override val key: String,
        @DrawableRes override val icon: Int,
        override val title: CharSequence,
        override val summary: CharSequence? = null,
        override val enabled: Boolean = true,
        val value: CharSequence? = null,
        val requiresReload: Boolean = false,
    ) : SettingsItem

    /** An on/off row. */
    data class Toggle(
        override val key: String,
        @DrawableRes override val icon: Int,
        override val title: CharSequence,
        override val summary: CharSequence? = null,
        override val enabled: Boolean = true,
        val checked: Boolean,
        /**
         * True while this setting can only take effect after the service reloads. The row
         * shows a trailing marker so the requirement is visible before the user flips it,
         * not as a snackbar afterwards.
         */
        val requiresReload: Boolean = false,
    ) : SettingsItem

    /**
     * A row with a small set of choices, rendered inline rather than in a dialog.
     *
     * Inline chips remove a whole class of navigation: picking a theme used to be
     * row → dialog → tap → dismiss. On a TV remote that is four D-pad presses with focus
     * moving between two surfaces.
     *
     * @param options display labels
     * @param values the persisted value for each option, parallel to [options]
     * @param selected index of the current option
     */
    data class Choice(
        override val key: String,
        @DrawableRes override val icon: Int,
        override val title: CharSequence,
        override val summary: CharSequence? = null,
        override val enabled: Boolean = true,
        val options: List<CharSequence>,
        val values: List<String>,
        val selected: Int,
        val requiresReload: Boolean = false,
    ) : SettingsItem

    /**
     * A large coloured swatch row for the theme picker, where a chip row would be too wide
     * and a plain list of colour names tells the user nothing.
     */
    data class Swatch(
        override val key: String,
        @DrawableRes override val icon: Int,
        override val title: CharSequence,
        override val summary: CharSequence? = null,
        override val enabled: Boolean = true,
        val selected: Int,
    ) : SettingsItem
}

/**
 * A titled section of the settings screen.
 *
 * [collapsible] sections start closed and remember their state, which is how the old
 * `CollapsiblePreferenceCategory` behaved; the difference is that the section is now a real
 * model object rather than a `PreferenceCategory` subclass reaching into its own children.
 */
data class SettingsSection(
    val key: String,
    val title: CharSequence,
    val items: List<SettingsItem>,
    val collapsible: Boolean = false,
    val collapsedByDefault: Boolean = false,
)

/**
 * One adapter row: either a section header or one of its items.
 *
 * Flattening here rather than nesting recycler views keeps every row the same height class
 * and lets the group position (first / middle / last) be computed per section without the
 * adapter knowing anything about groups.
 */
sealed interface SettingsRow {

    /** Stable identity for DiffUtil. */
    val key: String

    data class Header(
        val section: SettingsSection,
        val collapsed: Boolean,
    ) : SettingsRow {
        override val key: String get() = "header:${section.key}"
    }

    data class Content(
        val item: SettingsItem,
        val sectionKey: String,
        /** Position within the section, used to round only the group's outer corners. */
        val isFirst: Boolean,
        val isLast: Boolean,
    ) : SettingsRow {
        override val key: String get() = "item:${item.key}"
    }
}