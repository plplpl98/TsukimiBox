package io.nekohasekai.sagernet.ui

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.databinding.LayoutDnsOverrideBinding
import io.nekohasekai.sagernet.databinding.LayoutDnsOverrideEditBinding
import io.nekohasekai.sagernet.databinding.LayoutDnsOverrideItemBinding
import io.nekohasekai.sagernet.fmt.DnsOverride
import io.nekohasekai.sagernet.ui.tv.TvFocusFrameDecoration

/**
 * Clash Meta style domain -> IP rewrite list, applied as sing-box DNS rules.
 */
class DnsOverrideActivity : ThemedActivity() {

    private lateinit var binding: LayoutDnsOverrideBinding
    private val entries = ArrayList<DnsOverride.Entry>()
    private val adapter = EntryAdapter()
    private var dirty = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = LayoutDnsOverrideBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setHomeAsUpIndicator(R.drawable.baseline_arrow_back_24)
        }

        entries.addAll(DnsOverride.parse(DataStore.dnsOverride).entries)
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
        menu.add(Menu.NONE, MENU_TEXT, Menu.NONE, R.string.dns_override_text_mode)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(Menu.NONE, MENU_CLEAR, Menu.NONE, R.string.dns_override_clear)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> {
                finish()
                return true
            }
            MENU_TEXT -> {
                showTextEditor()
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
        DataStore.dnsOverride = DnsOverride.serialize(entries)
        dirty = true
    }

    private fun updateEmptyState() {
        val empty = entries.isEmpty()
        binding.empty.isVisible = empty
        binding.recycler.isVisible = !empty
        binding.toolbar.subtitle =
            if (empty) null else getString(R.string.dns_override_count, entries.size)
        adapter.notifyDataSetChanged()
    }

    private fun showEditor(index: Int) {
        val dialogBinding = LayoutDnsOverrideEditBinding.inflate(layoutInflater)
        val existing = entries.getOrNull(index)
        dialogBinding.patternInput.setText(existing?.pattern.orEmpty())
        dialogBinding.addressInput.setText(
            existing?.alias ?: existing?.addresses?.joinToString(", ").orEmpty()
        )
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) R.string.dns_override_add else R.string.dns_override_edit)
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
                    dialogBinding.patternLayout.error = getString(R.string.dns_override_invalid_pattern)
                    return@setOnClickListener
                }
                dialogBinding.patternLayout.error = null
                val rawAddress = dialogBinding.addressInput.text?.toString().orEmpty()
                val addresses = DnsOverride.parseAddresses(rawAddress)
                // Clash Meta also allows a domain here, which becomes a CNAME answer.
                val alias = if (addresses.isEmpty()) DnsOverride.normalizeAlias(rawAddress) else null
                if (addresses.isEmpty() && alias == null) {
                    dialogBinding.addressLayout.error = getString(R.string.dns_override_invalid_address)
                    return@setOnClickListener
                }
                dialogBinding.addressLayout.error = null
                val duplicate = entries.indexOfFirst { it.pattern == pattern }
                if (duplicate >= 0 && duplicate != index) {
                    val previous = entries[duplicate]
                    entries[duplicate] = if (previous.alias == null && alias == null) {
                        DnsOverride.Entry(pattern, (previous.addresses + addresses).distinct())
                    } else {
                        DnsOverride.Entry(pattern, addresses, alias)
                    }
                    if (index >= 0) entries.removeAt(index)
                } else if (index >= 0) {
                    entries[index] = DnsOverride.Entry(pattern, addresses, alias)
                } else {
                    entries.add(DnsOverride.Entry(pattern, addresses, alias))
                }
                persist()
                updateEmptyState()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showTextEditor() {
        val padding = (20 * resources.displayMetrics.density).toInt()
        val input = TextInputEditText(this).apply {
            setText(DnsOverride.serialize(entries))
            hint = getString(R.string.dns_override_text_hint)
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val container = FrameLayout(this).apply { setPadding(padding, 0, padding, 0) }
        container.addView(
            input,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dns_override_text_mode)
            .setMessage(R.string.dns_override_text_help)
            .setView(container)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.dns_override_clear, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val result = DnsOverride.parse(input.text?.toString().orEmpty())
                entries.clear()
                entries.addAll(result.entries)
                persist()
                updateEmptyState()
                if (result.ignoredLines > 0) {
                    snackbar(getString(R.string.dns_override_ignored_lines, result.ignoredLines))
                }
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                input.setText("")
            }
        }
        dialog.show()
    }

    private fun confirmDelete(position: Int) {
        val entry = entries.getOrNull(position) ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dns_override_delete_title)
            .setMessage(getString(R.string.dns_override_delete_message, entry.pattern))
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
            .setTitle(R.string.dns_override_clear)
            .setMessage(getString(R.string.dns_override_clear_message, entries.size))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                entries.clear()
                persist()
                updateEmptyState()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private inner class EntryAdapter : RecyclerView.Adapter<EntryHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryHolder {
            val itemBinding = LayoutDnsOverrideItemBinding.inflate(layoutInflater, parent, false)
            return EntryHolder(itemBinding)
        }

        override fun getItemCount(): Int = entries.size

        override fun onBindViewHolder(holder: EntryHolder, position: Int) {
            holder.bind(entries[position])
        }

    }

    private inner class EntryHolder(
        private val itemBinding: LayoutDnsOverrideItemBinding,
    ) : RecyclerView.ViewHolder(itemBinding.root) {

        fun bind(entry: DnsOverride.Entry) {
            itemBinding.pattern.text = entry.pattern
            itemBinding.address.text =
                entry.alias?.let { "\u2192 $it" } ?: entry.addresses.joinToString(", ")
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
        private const val MENU_TEXT = 1
        private const val MENU_CLEAR = 2
    }

}
