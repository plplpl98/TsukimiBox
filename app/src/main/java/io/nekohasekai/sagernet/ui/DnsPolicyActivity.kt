package io.nekohasekai.sagernet.ui

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.databinding.LayoutDnsPolicyBinding
import io.nekohasekai.sagernet.databinding.LayoutDnsPolicyEditBinding
import io.nekohasekai.sagernet.databinding.LayoutDnsPolicyItemBinding
import io.nekohasekai.sagernet.fmt.DnsOverride
import io.nekohasekai.sagernet.fmt.DnsPolicy
import io.nekohasekai.sagernet.ui.tv.TvFocusFrameDecoration

/**
 * Clash Meta style `dns.nameserver-policy`: route chosen domains to a specific DNS server.
 */
class DnsPolicyActivity : ThemedActivity() {

    private lateinit var binding: LayoutDnsPolicyBinding
    private val entries = ArrayList<DnsPolicy.Entry>()
    private val adapter = EntryAdapter()
    private var dirty = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = LayoutDnsPolicyBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setHomeAsUpIndicator(R.drawable.baseline_arrow_back_24)
        }

        entries.addAll(DnsPolicy.parse(DataStore.dnsPolicy).entries)
        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter
        if (SagerNet.isTv) {
            binding.recycler.addItemDecoration(TvFocusFrameDecoration(this))
            binding.recycler.viewTreeObserver.addOnGlobalFocusChangeListener { _, _ ->
                binding.recycler.invalidate()
            }
        }
        binding.fab.setOnClickListener { showEditor(-1) }
        updateEmptyState()
    }

    override fun requestInitialFocus(): Boolean {
        val recycler = binding.recycler
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            if (child.isFocusable && child.requestFocus()) return true
        }
        if (recycler.requestFocus()) return true
        return binding.fab.requestFocus()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_CLEAR, Menu.NONE, R.string.dns_policy_clear)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> {
                finish()
                return true
            }
            MENU_CLEAR -> {
                confirmClear()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun snackbarInternal(text: CharSequence): Snackbar =
        Snackbar.make(binding.coordinator, text, Snackbar.LENGTH_LONG)

    override fun onPause() {
        super.onPause()
        if (dirty) {
            dirty = false
            if (DataStore.serviceState.started) SagerNet.reloadService()
        }
    }

    private fun persist() {
        DataStore.dnsPolicy = DnsPolicy.serialize(entries)
        dirty = true
    }

    private fun labelOf(target: String): String = when (target) {
        DnsPolicy.REMOTE -> getString(R.string.dns_policy_target_remote)
        DnsPolicy.DIRECT -> getString(R.string.dns_policy_target_direct)
        DnsPolicy.LOCAL -> getString(R.string.dns_policy_target_local)
        else -> getString(R.string.dns_policy_target_custom)
    }

    private fun summaryOf(target: String): String =
        if (DnsPolicy.isBuiltinTarget(target)) labelOf(target) else target

    private fun updateEmptyState() {
        val empty = entries.isEmpty()
        binding.empty.isVisible = empty
        binding.recycler.isVisible = !empty
        binding.toolbar.subtitle =
            if (empty) null else getString(R.string.dns_policy_count, entries.size)
        adapter.notifyDataSetChanged()
    }

    private fun showEditor(index: Int) {
        val dialogBinding = LayoutDnsPolicyEditBinding.inflate(layoutInflater)
        val existing = entries.getOrNull(index)
        dialogBinding.patternInput.setText(existing?.pattern.orEmpty())
        var selected = existing?.target ?: DnsPolicy.REMOTE

        fun render() {
            val custom = !DnsPolicy.isBuiltinTarget(selected)
            dialogBinding.targetButton.text =
                getString(R.string.dns_policy_target) + ": " + labelOf(selected)
            dialogBinding.addressLayout.isVisible = custom
            if (custom) dialogBinding.addressInput.setText(selected)
        }
        render()

        val labels = arrayOf(
            getString(R.string.dns_policy_target_remote),
            getString(R.string.dns_policy_target_direct),
            getString(R.string.dns_policy_target_local),
            getString(R.string.dns_policy_target_custom),
        )
        val values = arrayOf(
            DnsPolicy.REMOTE,
            DnsPolicy.DIRECT,
            DnsPolicy.LOCAL,
            CUSTOM,
        )
        dialogBinding.targetButton.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dns_policy_target)
                .setItems(labels) { _, which ->
                    val previous = selected
                    selected = values[which]
                    if (!DnsPolicy.isBuiltinTarget(selected)) {
                        if (DnsPolicy.isBuiltinTarget(previous)) dialogBinding.addressInput.setText("")
                        dialogBinding.addressInput.requestFocus()
                    }
                    render()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.dns_policy_add else R.string.dns_policy_edit)
            .setView(dialogBinding.root)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pattern = DnsOverride.normalizePattern(
                    dialogBinding.patternInput.text?.toString().orEmpty()
                )
                if (pattern == null) {
                    dialogBinding.patternLayout.error =
                        getString(R.string.dns_policy_invalid_pattern)
                    return@setOnClickListener
                }
                dialogBinding.patternLayout.error = null
                val target = if (DnsPolicy.isBuiltinTarget(selected)) {
                    selected
                } else {
                    DnsPolicy.normalizeTarget(
                        dialogBinding.addressInput.text?.toString().orEmpty()
                    )
                }
                if (target == null) {
                    dialogBinding.addressLayout.error =
                        getString(R.string.dns_policy_invalid_address)
                    return@setOnClickListener
                }
                dialogBinding.addressLayout.error = null
                val duplicate = entries.indexOfFirst { it.pattern == pattern }
                if (duplicate >= 0 && duplicate != index) {
                    entries[duplicate] = DnsPolicy.Entry(pattern, target)
                    if (index >= 0) entries.removeAt(index)
                } else if (index >= 0) {
                    entries[index] = DnsPolicy.Entry(pattern, target)
                } else {
                    entries.add(DnsPolicy.Entry(pattern, target))
                }
                persist()
                updateEmptyState()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun confirmDelete(position: Int) {
        val entry = entries.getOrNull(position) ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dns_policy_delete_title)
            .setMessage(getString(R.string.dns_policy_delete_message, entry.pattern))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (position in entries.indices) {
                    entries.removeAt(position)
                    persist()
                    updateEmptyState()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmClear() {
        if (entries.isEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dns_policy_clear)
            .setMessage(getString(R.string.dns_policy_clear_message, entries.size))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                entries.clear()
                persist()
                updateEmptyState()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private inner class EntryAdapter : RecyclerView.Adapter<EntryHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryHolder =
            EntryHolder(LayoutDnsPolicyItemBinding.inflate(layoutInflater, parent, false))

        override fun getItemCount(): Int = entries.size

        override fun onBindViewHolder(holder: EntryHolder, position: Int) {
            holder.bind(entries[position])
        }

    }

    private inner class EntryHolder(
        private val itemBinding: LayoutDnsPolicyItemBinding,
    ) : RecyclerView.ViewHolder(itemBinding.root) {

        fun bind(entry: DnsPolicy.Entry) {
            itemBinding.pattern.text = entry.pattern
            itemBinding.target.text = summaryOf(entry.target)
            itemBinding.root.setOnClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) showEditor(position)
            }
            itemBinding.root.setOnLongClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) confirmDelete(position)
                true
            }
            itemBinding.delete.setOnClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) confirmDelete(position)
            }
        }

    }

    companion object {
        private const val CUSTOM = "custom"
        private const val MENU_CLEAR = 1
    }

}
