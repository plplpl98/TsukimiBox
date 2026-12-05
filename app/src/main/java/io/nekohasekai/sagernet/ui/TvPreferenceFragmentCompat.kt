package io.nekohasekai.sagernet.ui

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet

/**
 * Preference screen tuned for the TV remote: the list takes the D-pad, every row draws a focus
 * frame, and the switch inside a row never swallows the focus - pressing the row toggles it.
 */
open class TvPreferenceFragmentCompat : PreferenceFragmentCompat() {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (!SagerNet.isTv) return

        listView.clipToPadding = false
        listView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS

        listView.post {
            if (isAdded && listView.currentFocus == null) listView.requestFocus()
        }
    }

    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> {
        if (!SagerNet.isTv) return super.onCreateAdapter(preferenceScreen)
        return object : PreferenceGroupAdapter(preferenceScreen) {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PreferenceViewHolder =
                super.onCreateViewHolder(parent, viewType).also { holder ->
                    holder.itemView.foreground =
                        ContextCompat.getDrawable(parent.context, R.drawable.tv_focus_foreground)
                    // The row itself toggles the switch, so the switch must not take the focus.
                    holder.itemView.findViewById<View>(R.id.switchWidget)
                        ?.let { it.isFocusable = false }
                }
        }
    }
}
