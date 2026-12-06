package io.nekohasekai.sagernet.ui

import android.os.Bundle
import android.view.View
import androidx.preference.PreferenceFragmentCompat
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.ui.tv.TvFocusFrameDecoration

/**
 * Preference screen tuned for D-pad navigation: the focused row gets the same frame as list items
 * so it stays visible on panels that draw no default focus highlight, and the first row can be
 * focused programmatically when a screen is opened with the remote.
 */
abstract class TvPreferenceFragmentCompat : PreferenceFragmentCompat() {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (!SagerNet.isTv) return
        listView.addItemDecoration(TvFocusFrameDecoration(requireContext()))
        listView.viewTreeObserver.addOnGlobalFocusChangeListener { _, _ -> listView.invalidate() }
    }

    open fun focusPreferenceList(): Boolean {
        val list = listView
        for (i in 0 until list.childCount) {
            val row = list.getChildAt(i)
            if (row.isFocusable && row.requestFocus()) return true
        }
        return list.requestFocus()
    }
}
