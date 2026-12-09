package moe.matsuri.nb4a.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.ImageView
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet

/**
 * Preference category whose following entries can be folded away.
 *
 * The collapsed state is remembered per screen and category, so the settings page opens
 * with the same sections expanded the user left it with.
 */
class CollapsiblePreferenceCategory @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : PreferenceCategory(context, attrs) {

    private val collapsedStore =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val stateKey: String
        get() = "collapsed_" + (key ?: title?.toString().orEmpty())

    private val defaultCollapsed: Boolean = run {
        val array = context.obtainStyledAttributes(
            attrs,
            R.styleable.CollapsiblePreferenceCategory
        )
        try {
            array.getBoolean(
                R.styleable.CollapsiblePreferenceCategory_defaultCollapsed,
                false
            )
        } finally {
            array.recycle()
        }
    }

    var isCollapsed: Boolean
        get() = collapsedStore.getBoolean(stateKey, defaultCollapsed)
        private set(value) {
            collapsedStore.edit().putBoolean(stateKey, value).apply()
        }

    init {
        isPersistent = false
        // The global settings screen no longer uses preference categories; this class is kept
        // for the profile and protocol screens, which still build their rows from XML.
        layoutResource = R.layout.preference_category
    }

    override fun onAttachedToHierarchy(preferenceManager: PreferenceManager) {
        super.onAttachedToHierarchy(preferenceManager)
        applyChildrenVisibility()
    }

    /** Called by the settings screen after the whole preference tree is inflated. */
    fun applyInitialState() {
        applyChildrenVisibility()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.itemView.isClickable = true
        if (SagerNet.isTv) holder.itemView.isFocusable = true
        holder.itemView.setOnClickListener {
            isCollapsed = !isCollapsed
            applyChildrenVisibility()
            if (isCollapsed) holder.itemView.requestFocus()
        }
    }

    private fun applyChildrenVisibility() {
        val visible = !isCollapsed
        for (i in 0 until preferenceCount) {
            val preference = getPreference(i)
            if (preference.isVisible != visible) preference.isVisible = visible
        }
    }

    companion object {
        private const val PREFS_NAME = "collapsible_preferences"
    }

}