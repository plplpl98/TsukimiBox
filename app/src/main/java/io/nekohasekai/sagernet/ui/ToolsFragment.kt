package io.nekohasekai.sagernet.ui

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.databinding.LayoutToolsBinding

class ToolsFragment : ToolbarFragment(R.layout.layout_tools) {

    private val tools = mutableListOf<NamedFragment>()

    private var toolsAdapter: ToolsAdapter? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        toolbar.setTitle(R.string.menu_tools)

        tools.add(NetworkFragment())
        tools.add(BackupFragment())

        val binding = LayoutToolsBinding.bind(view)
        toolsAdapter = ToolsAdapter(tools)
        binding.toolsPager.adapter = toolsAdapter

        TabLayoutMediator(binding.toolsTab, binding.toolsPager) { tab, position ->
            tab.text = tools[position].name()
            tab.view.setOnLongClickListener { // clear toast
                true
            }
        }.attach()
    }

    override fun focusContent(): Boolean {
        val root = view ?: return false
        val pager = root.findViewById<ViewPager2>(R.id.tools_pager)

        // Both pages are plain forms, so let the shown page pick its first control.
        val page = toolsAdapter?.tools?.getOrNull(pager?.currentItem ?: 0)
        if (page != null && page.isAdded && page.focusContent()) return true

        val tabLayout = root.findViewById<TabLayout>(R.id.tools_tab)
        if (tabLayout != null) {
            tabLayout.getTabAt(tabLayout.selectedTabPosition)?.view?.let {
                if (it.requestFocus()) return true
            }
        }
        if (pager != null) {
            val holder = (pager.getChildAt(0) as? ViewGroup)?.getChildAt(pager.currentItem)
            if (holder?.requestFocus() == true) return true
        }
        return false
    }

    inner class ToolsAdapter(val tools: List<NamedFragment>) : FragmentStateAdapter(this) {

        override fun getItemCount() = tools.size

        override fun createFragment(position: Int) = tools[position]
    }

}
