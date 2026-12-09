package io.nekohasekai.sagernet.ui.settings

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet

/**
 * Renders [SettingsRow]s.
 *
 * The adapter owns presentation only: it never reads or writes a preference. A row that is
 * touched reports the [SettingsItem] back through [Listener], and the controller decides what
 * that means. That split is what lets the same row definition be rendered as a grouped
 * Material surface on a phone and with a focus frame on a TV, without two copies of the
 * layout.
 */
class SettingsAdapter(
    private val listener: Listener,
) : ListAdapter<SettingsRow, RecyclerView.ViewHolder>(DIFF) {

    interface Listener {
        /** A section header was tapped; its collapsed state should be toggled. */
        fun onSectionToggled(section: SettingsSection)

        /** A row was activated (touch tap or D-pad centre). */
        fun onItemActivated(item: SettingsItem)

        /** A [SettingsItem.Toggle] was flipped to [checked]. */
        fun onToggleChanged(item: SettingsItem.Toggle, checked: Boolean)

        /** An inline [SettingsItem.Choice] option was picked. */
        fun onChoiceSelected(item: SettingsItem.Choice, index: Int)

        /** A [SettingsItem.Swatch] colour was picked. */
        fun onSwatchSelected(item: SettingsItem.Swatch, index: Int)
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is SettingsRow.Header -> TYPE_HEADER
        is SettingsRow.Content -> TYPE_ROW
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderHolder(
                inflater.inflate(R.layout.item_settings_header, parent, false)
            )

            else -> RowHolder(
                inflater.inflate(R.layout.item_settings_row, parent, false)
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is SettingsRow.Header -> (holder as HeaderHolder).bind(row)
            is SettingsRow.Content -> (holder as RowHolder).bind(row)
        }
    }

    // ---------------------------------------------------------------- header

    private inner class HeaderHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.header_title)
        private val chevron: ImageView = itemView.findViewById(R.id.header_chevron)
        private val accent: View = itemView.findViewById(R.id.header_accent)

        fun bind(row: SettingsRow.Header) {
            val section = row.section
            title.text = section.title
            chevron.isVisible = section.collapsible
            // Collapsed points right, expanded points down.
            chevron.rotation = if (row.collapsed) -90f else 0f
            // Each section carries its own tonal accent, so the screen reads as a set of
            // chapters instead of one flat list.
            accent.backgroundTintList = ColorStateList.valueOf(
                MaterialColors.getColor(itemView, accentFor(section.key).bar)
            )
            // Only a collapsible header is a control; giving a plain section title a
            // capsule would promise a press target that does not exist.
            itemView.setBackgroundResource(
                if (section.collapsible) R.drawable.bg_settings_header else 0
            )

            // A non-collapsible header is decoration, not a control: it must not take focus
            // on a TV, or the D-pad gets stuck one press before the first real setting.
            itemView.isFocusable = section.collapsible
            itemView.isClickable = section.collapsible
            itemView.setOnClickListener(
                if (section.collapsible) {
                    View.OnClickListener { listener.onSectionToggled(section) }
                } else {
                    null
                }
            )
        }
    }

    // ---------------------------------------------------------------- row

    private inner class RowHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val icon: AppCompatImageView = itemView.findViewById(R.id.row_icon)
        private val iconContainer: View = itemView.findViewById(R.id.row_icon_container)
        private val title: TextView = itemView.findViewById(R.id.row_title)
        private val summary: TextView = itemView.findViewById(R.id.row_summary)
        private val value: TextView = itemView.findViewById(R.id.row_value)
        private val chevron: AppCompatImageView = itemView.findViewById(R.id.row_chevron)
        private val switch: MaterialSwitch = itemView.findViewById(R.id.row_switch)
        private val choices: ChipGroup = itemView.findViewById(R.id.row_choices)

        /** The row currently bound, so the listeners never call back with a stale item. */
        private var current: SettingsRow.Content? = null

        init {
            itemView.setOnClickListener { activate() }
            // The switch is deliberately not clickable, so a press anywhere on the row
            // lands here and the row stays the single touch target.
            switch.setOnClickListener { activate() }
        }

        private fun activate() {
            val item = current?.item ?: return
            when (item) {
                is SettingsItem.Toggle -> listener.onToggleChanged(item, !item.checked)
                else -> listener.onItemActivated(item)
            }
        }

        fun bind(row: SettingsRow.Content) {
            current = row
            val item = row.item

            // Shape: only the outer edges of a group are rounded, so consecutive rows read as
            // one panel. Doing it per row keeps the section list flat instead of nesting a
            // RecyclerView per section.
            applyRowShape(row)
            applySectionAccent(row.sectionKey)

            icon.setImageResource(item.icon)
            title.text = item.title

            summary.text = item.summary
            summary.isVisible = !item.summary.isNullOrEmpty()

            // Exactly one trailing control is visible per row type.
            value.isVisible = false
            chevron.isVisible = false
            switch.isVisible = false
            choices.isVisible = false

            when (item) {
                is SettingsItem.Navigation -> {
                    value.text = item.value
                    value.isVisible = !item.value.isNullOrEmpty()
                    chevron.isVisible = true
                }

                is SettingsItem.Toggle -> {
                    switch.isChecked = item.checked
                    switch.isVisible = true
                }

                is SettingsItem.Choice -> bindChoices(item)

                is SettingsItem.Swatch -> bindSwatch(item)
            }

            // Dim, but keep the row passable with the D-pad on a TV: a disabled row that
            // drops out of the focus order makes navigation look broken.
            val alpha = if (item.enabled) 1f else DISABLED_ALPHA
            title.alpha = alpha
            summary.alpha = alpha
            iconContainer.alpha = alpha
            value.alpha = alpha
            chevron.alpha = alpha * CHEVRON_ALPHA
            switch.alpha = alpha

            itemView.isFocusable = SagerNet.isTv
            itemView.isClickable = item.enabled
            itemView.setOnClickListener(if (item.enabled) View.OnClickListener { activate() } else null)
        }

        /**
         * Paint the grouped surface. Only the outer edges of a group are rounded and the
         * fill is the same for every row of the group, so consecutive rows read as one
         * panel without nesting a list per section.
         */
        private fun applyRowShape(row: SettingsRow.Content) {
            val radius = itemView.resources.getDimension(R.dimen.settings_corner_radius)
            itemView.background = GradientDrawable().apply {
                // One step above the page's darkest wash, so a group reads as a raised panel
                // instead of dissolving into the background at the bottom of the screen.
                setColor(MaterialColors.getColor(itemView, R.attr.colorSurfaceContainer))
                cornerRadii = floatArrayOf(
                    if (row.isFirst) radius else 0f, if (row.isFirst) radius else 0f,
                    if (row.isFirst) radius else 0f, if (row.isFirst) radius else 0f,
                    if (row.isLast) radius else 0f, if (row.isLast) radius else 0f,
                    if (row.isLast) radius else 0f, if (row.isLast) radius else 0f,
                )
            }
        }

        /** Colour the icon tile and its glyph from the section's tonal role. */
        private fun applySectionAccent(sectionKey: String) {
            val accent = accentFor(sectionKey)
            iconContainer.backgroundTintList = ColorStateList.valueOf(
                MaterialColors.getColor(itemView, accent.container)
            )
            icon.imageTintList = ColorStateList.valueOf(
                MaterialColors.getColor(itemView, accent.onContainer)
            )
        }

        private fun bindChoices(item: SettingsItem.Choice) {
            val context = itemView.context
            choices.removeAllViews()
            choices.isVisible = true
            item.options.forEachIndexed { index, label ->
                val chip = Chip(context).apply {
                    text = label
                    isCheckable = true
                    isChecked = index == item.selected
                    setTextSize(13f)
                    // Chips are focusable so a TV user can change the value without leaving
                    // the row; the row itself stays the D-pad entry point.
                    isFocusable = SagerNet.isTv
                    if (!item.enabled) {
                        isEnabled = false
                        alpha = DISABLED_ALPHA
                    }
                    setOnClickListener {
                        if (item.enabled) listener.onChoiceSelected(item, index)
                    }
                }
                choices.addView(chip)
            }
        }

        private fun bindSwatch(item: SettingsItem.Swatch) {
            val context = itemView.context
            choices.removeAllViews()
            choices.isVisible = true
            // One chip per theme, filled with that theme's colour, so the choice is made by
            // sight rather than by reading a colour name.
            ThemeSwatches.colors(context).forEachIndexed { index, color ->
                val selected = index == item.selected
                // A selected swatch must stay visible even when its colour matches the
                // current primary; use black/white against the swatch itself, not the theme.
                val contrast = if (ColorUtils.calculateLuminance(color) > 0.45) {
                    Color.BLACK
                } else {
                    Color.WHITE
                }
                val chip = Chip(context).apply {
                    text = ""
                    isCheckable = true
                    isChecked = selected
                    // Fill the whole chip with the theme colour; a tinted icon would be
                    // recoloured by the chip's default icon tint and lose the swatch.
                    chipBackgroundColor = ColorStateList.valueOf(color)
                    if (selected) {
                        chipStrokeWidth = 2f * resources.displayMetrics.density
                        chipStrokeColor = ColorStateList.valueOf(contrast)
                        chipIcon = ContextCompat.getDrawable(context, R.drawable.ic_action_done)
                        chipIconTint = ColorStateList.valueOf(contrast)
                        chipIconSize = 18f * resources.displayMetrics.density
                        isChipIconVisible = true
                    }
                    isFocusable = SagerNet.isTv
                    contentDescription = ThemeSwatches.label(context, index)
                    setOnClickListener {
                        if (item.enabled) listener.onSwatchSelected(item, index)
                    }
                }
                choices.addView(chip)
            }
        }
    }

    /** Exposes the current row at a position to item decorations. */
    fun rowAt(position: Int): SettingsRow? = currentList.getOrNull(position)

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ROW = 1
        private const val DISABLED_ALPHA = 0.38f
        private const val CHEVRON_ALPHA = 0.7f

        /**
         * Each section gets one of the three chromatic tonal roles. The mapping is stable so
         * a section keeps its identity while scrolling or collapsing, and it never uses an
         * `on-*` colour as a fill.
         */
        private data class SectionAccent(
            @AttrRes val bar: Int,
            @AttrRes val container: Int,
            @AttrRes val onContainer: Int,
        )

        private fun accentFor(sectionKey: String): SectionAccent = when (sectionKey) {
            SettingsCatalog.SECTION_APPEARANCE -> SectionAccent(
                R.attr.colorPrimary,
                R.attr.colorPrimaryContainer,
                R.attr.colorOnPrimaryContainer,
            )

            SettingsCatalog.SECTION_GENERAL -> SectionAccent(
                R.attr.colorSecondary,
                R.attr.colorSecondaryContainer,
                R.attr.colorOnSecondaryContainer,
            )

            SettingsCatalog.SECTION_ROUTE -> SectionAccent(
                R.attr.colorTertiary,
                R.attr.colorTertiaryContainer,
                R.attr.colorOnTertiaryContainer,
            )

            SettingsCatalog.SECTION_DNS -> SectionAccent(
                R.attr.colorPrimary,
                R.attr.colorPrimaryContainer,
                R.attr.colorOnPrimaryContainer,
            )

            SettingsCatalog.SECTION_INBOUND -> SectionAccent(
                R.attr.colorSecondary,
                R.attr.colorSecondaryContainer,
                R.attr.colorOnSecondaryContainer,
            )

            SettingsCatalog.SECTION_LATENCY -> SectionAccent(
                R.attr.colorTertiary,
                R.attr.colorTertiaryContainer,
                R.attr.colorOnTertiaryContainer,
            )

            SettingsCatalog.SECTION_MISC -> SectionAccent(
                R.attr.colorPrimary,
                R.attr.colorPrimaryContainer,
                R.attr.colorOnPrimaryContainer,
            )

            SettingsCatalog.SECTION_LANGUAGE -> SectionAccent(
                R.attr.colorSecondary,
                R.attr.colorSecondaryContainer,
                R.attr.colorOnSecondaryContainer,
            )

            else -> SectionAccent(
                R.attr.colorPrimary,
                R.attr.colorPrimaryContainer,
                R.attr.colorOnPrimaryContainer,
            )
        }

        /**
         * Identity is the row key; contents compared whole so a changed value or a collapse
         * rebinds exactly the affected rows.
         */
        private val DIFF = object : DiffUtil.ItemCallback<SettingsRow>() {
            override fun areItemsTheSame(oldItem: SettingsRow, newItem: SettingsRow): Boolean =
                oldItem.key == newItem.key

            override fun areContentsTheSame(oldItem: SettingsRow, newItem: SettingsRow): Boolean =
                oldItem == newItem
        }
    }
}