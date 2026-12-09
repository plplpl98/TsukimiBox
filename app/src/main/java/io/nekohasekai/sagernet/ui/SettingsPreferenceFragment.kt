package io.nekohasekai.sagernet.ui

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.ui.settings.SettingsAdapter
import io.nekohasekai.sagernet.ui.settings.SettingsCatalog
import io.nekohasekai.sagernet.ui.settings.SettingsController
import io.nekohasekai.sagernet.ui.settings.SettingsDividerDecoration
import io.nekohasekai.sagernet.ui.settings.SettingsItem
import io.nekohasekai.sagernet.ui.settings.SettingsRow
import io.nekohasekai.sagernet.ui.settings.SettingsSection
import io.nekohasekai.sagernet.ui.tv.TvFocusFrameDecoration
import io.nekohasekai.sagernet.widget.ListListener

/**
 * The settings screen.
 *
 * This used to be a `PreferenceFragmentCompat` over a 315-line preference XML plus a 300-line
 * `onCreatePreferences`. It is now a plain list, because the preference hierarchy imposed two
 * limits this screen could not live with: every row had to be a `Preference` subclass (so a
 * switch could not share a row with an inline chooser), and grouping was a fiction maintained
 * by an item decoration guessing at adapter positions.
 *
 * The screen is now three collaborating pieces, each replaceable on its own:
 * - [SettingsCatalog] decides what exists and what each row says,
 * - [SettingsController] decides what a change means,
 * - [SettingsAdapter] decides how a row looks.
 *
 * Collapsed sections are remembered in `SharedPreferences`, matching the previous behaviour.
 */
class SettingsPreferenceFragment :
    Fragment(R.layout.fragment_settings_list),
    SettingsAdapter.Listener,
    SettingsController.Host {

    private lateinit var list: RecyclerView
    private lateinit var adapter: SettingsAdapter
    private lateinit var controller: SettingsController
    private lateinit var catalog: SettingsCatalog

    /** Rows currently on screen, before collapse filtering. */
    private var sections: List<SettingsSection> = emptyList()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        controller = SettingsController(this)
        catalog = SettingsCatalog(requireContext())
        adapter = SettingsAdapter(this)

        list = view.findViewById(R.id.settings_list)
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter
        // Rows have varying heights (a row with inline chips is taller), so the list cannot
        // assume a fixed size; letting RecyclerView know still avoids a full layout pass.
        list.setHasFixedSize(false)
        list.itemAnimator = null

        list.updatePadding(
            top = list.paddingTop,
            bottom = resources.getDimensionPixelSize(R.dimen.main_list_padding_bottom)
        )
        ViewCompat.setOnApplyWindowInsetsListener(list, ListListener)

        // Hairline between rows of a group. Added before the TV focus frame so the frame's
        // outline is drawn on top of the divider, not the other way round.
        list.addItemDecoration(SettingsDividerDecoration(requireContext()))

        if (SagerNet.isTv) {
            // Match the row corner radius, otherwise the focus frame cuts across the rounded
            // corner of the row it is highlighting.
            val radiusDp = resources.getDimension(R.dimen.settings_corner_radius) /
                    resources.displayMetrics.density
            list.addItemDecoration(TvFocusFrameDecoration(requireContext(), radiusDp))
            list.viewTreeObserver.addOnGlobalFocusChangeListener { _, _ -> list.invalidate() }
        }

        reload()
    }

    override fun onResume() {
        super.onResume()
        // Another screen may have changed a value this list displays (the mixed port, the DNS
        // rule counts, the theme). Rebuilding on resume is cheaper and far less error-prone
        // than observing nine different stores.
        if (::adapter.isInitialized) reload()
    }

    private fun reload() {
        sections = catalog.sections()
        val rows = flatten()
        adapter.submitList(rows)
        // ListAdapter applies its diff asynchronously, so adapter.itemCount is still the
        // *old* count here and would keep the empty label visible forever on first load.
        // The rows we just submitted are the source of truth.
        val empty = view?.findViewById<View>(R.id.settings_empty)
        empty?.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    /**
     * Flatten sections into rows, dropping the children of collapsed sections.
     *
     * Corner rounding is computed here rather than in the adapter because only this method
     * knows which rows survive the collapse, so it is the only place that can tell whether a
     * row is the first or last of its group.
     */
    private fun flatten(): List<SettingsRow> {
        val rows = ArrayList<SettingsRow>()
        val collapsedStore = requireContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        for (section in sections) {
            val collapsed = section.collapsible &&
                    collapsedStore.getBoolean(collapseKey(section), section.collapsedByDefault)
            rows.add(SettingsRow.Header(section, collapsed))
            if (collapsed) continue

            // All items are SettingsItem; the filter only keeps the readable intent.
            val visible = section.items
            visible.forEachIndexed { index, item ->
                rows.add(
                    SettingsRow.Content(
                        item = item,
                        sectionKey = section.key,
                        isFirst = index == 0,
                        isLast = index == visible.lastIndex,
                    )
                )
            }
        }
        return rows
    }

    private fun collapseKey(section: SettingsSection) = "collapsed_${section.key}"

    // ---------------------------------------------------------------- adapter callbacks

    override fun onSectionToggled(section: SettingsSection) {
        val store = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = collapseKey(section)
        val collapsed = !store.getBoolean(key, section.collapsedByDefault)
        // The KTX `edit` extension commits asynchronously and cannot leak an uncommitted
        // editor. The receiver is the Editor, so there is no `it`.
        store.edit { putBoolean(key, collapsed) }
        reload()
    }

    override fun onItemActivated(item: SettingsItem) = controller.activate(item)

    override fun onToggleChanged(item: SettingsItem.Toggle, checked: Boolean) =
        controller.toggle(item, checked)

    override fun onChoiceSelected(item: SettingsItem.Choice, index: Int) =
        controller.selectChoice(item, index)

    override fun onSwatchSelected(item: SettingsItem.Swatch, index: Int) =
        controller.selectSwatch(item, index)

    // ---------------------------------------------------------------- host callbacks

    override fun refreshSettings() {
        if (::adapter.isInitialized) reload()
    }

    /** D-pad entry point, called by the hosting activity when the window gains focus. */
    fun focusPreferenceList(): Boolean {
        if (!::list.isInitialized) return false
        for (i in 0 until list.childCount) {
            val row = list.getChildAt(i)
            // Section headers are focusable only when collapsible, so this naturally lands on
            // the first interactive control instead of a decorative title.
            if (row.isFocusable && row.requestFocus()) return true
        }
        return list.requestFocus()
    }

    companion object {
        private const val PREFS_NAME = "collapsible_preferences"
    }
}