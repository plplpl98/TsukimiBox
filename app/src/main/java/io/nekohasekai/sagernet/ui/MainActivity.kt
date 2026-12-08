package io.nekohasekai.sagernet.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import android.view.KeyEvent
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.activity.addCallback
import androidx.annotation.IdRes
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.customview.widget.ViewDragHelper
import androidx.drawerlayout.widget.DrawerLayout
import androidx.preference.PreferenceDataStore
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.navigation.NavigationView
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.aidl.SpeedDisplayData
import io.nekohasekai.sagernet.aidl.TrafficData
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.databinding.LayoutMainBinding
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.KryoConverters
import io.nekohasekai.sagernet.fmt.PluginEntry
import io.nekohasekai.sagernet.group.GroupInterfaceAdapter
import io.nekohasekai.sagernet.group.GroupUpdater
import io.nekohasekai.sagernet.ktx.alert
import io.nekohasekai.sagernet.ktx.isPreview
import io.nekohasekai.sagernet.ktx.launchCustomTab
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import io.nekohasekai.sagernet.ktx.parseProxies
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import moe.matsuri.nb4a.utils.Util
import java.lang.ref.WeakReference

class MainActivity : ThemedActivity(),
    SagerConnection.Callback,
    OnPreferenceDataStoreChangeListener,
    NavigationView.OnNavigationItemSelectedListener {

    lateinit var binding: LayoutMainBinding
    lateinit var navigation: NavigationView


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = LayoutMainBinding.inflate(layoutInflater)
        binding.fab.initProgress(binding.fabProgress)
        if (themeResId !in intArrayOf(
                R.style.Theme_SagerNet_Black
            )
        ) {
            navigation = binding.navView
            binding.drawerLayout.removeView(binding.navViewBlack)
        } else {
            navigation = binding.navViewBlack
            binding.drawerLayout.removeView(binding.navView)
        }
        navigation.setNavigationItemSelectedListener(this)
        binding.drawerLayout.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                if (!SagerNet.isTv) return
                val menu = findFirstRecycler(drawerView) ?: return
                for (i in 0 until menu.childCount) {
                    val item = menu.getChildAt(i)
                    if (item.isFocusable && item.requestFocus()) return
                }
            }

            override fun onDrawerClosed(drawerView: View) {
                if (!SagerNet.isTv) return
                val focused = currentFocus
                if (focused == null || !focused.isShown) {
                    requestInitialFocus()
                }
            }
        })

        try {
            val draggerField = binding.drawerLayout.javaClass.getDeclaredField("mLeftDragger")
            draggerField.isAccessible = true
            val leftDragger = draggerField.get(binding.drawerLayout) as? ViewDragHelper
            if (leftDragger != null) {
                val edgeSizeField = ViewDragHelper::class.java.getDeclaredField("mEdgeSize")
                edgeSizeField.isAccessible = true
                val originalEdgeSize = edgeSizeField.getInt(leftDragger)
                val targetEdgeSize = (resources.displayMetrics.density * 64).toInt()
                if (targetEdgeSize > originalEdgeSize) {
                    edgeSizeField.setInt(leftDragger, targetEdgeSize)
                }
            }
        } catch (_: Throwable) {
        }

        if (savedInstanceState == null) {
            displayFragmentWithId(R.id.nav_configuration)
        }
        onBackPressedDispatcher.addCallback {
            if (binding.drawerLayout.isDrawerVisible(GravityCompat.START)) {
                binding.drawerLayout.closeDrawers()
            } else if (supportFragmentManager.findFragmentById(R.id.fragment_holder) is ConfigurationFragment) {
                moveTaskToBack(true)
            } else {
                displayFragmentWithId(R.id.nav_configuration)
            }
        }

        binding.fab.setOnClickListener {
            toggleService()
        }
        binding.stats.setOnClickListener { if (DataStore.serviceState.connected) binding.stats.testConnection() }

        setContentView(binding.root)
        binding.coordinator.viewTreeObserver.addOnPreDrawListener(fabBarOffsetListener)
        binding.fragmentHolder.viewTreeObserver.addOnGlobalLayoutListener(focusHandoffRetry)
        changeState(BaseService.State.Idle)
        connection.connect(this, this)
        DataStore.configurationStore.registerChangeListener(this)
        GroupManager.userInterface = GroupInterfaceAdapter(this)

        if (intent?.action == Intent.ACTION_VIEW) {
            onNewIntent(intent)
        }

        refreshNavMenu(DataStore.enableClashAPI)

        // sdk 33 notification
        if (Build.VERSION.SDK_INT >= 33) {
            val checkPermission =
                ContextCompat.checkSelfPermission(this@MainActivity, POST_NOTIFICATIONS)
            if (checkPermission != PackageManager.PERMISSION_GRANTED) {
                //动态申请
                ActivityCompat.requestPermissions(
                    this@MainActivity, arrayOf(POST_NOTIFICATIONS), 0
                )
            }
        }

        if (isPreview) {
            MaterialAlertDialogBuilder(this)
                .setTitle(BuildConfig.PRE_VERSION_NAME)
                .setMessage(R.string.preview_version_hint)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }


    }

    fun refreshNavMenu(clashApi: Boolean) {
        if (::navigation.isInitialized) {
            navigation.menu.findItem(R.id.nav_traffic)?.isVisible = clashApi
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        val uri = intent.data ?: return

        runOnDefaultDispatcher {
            if (uri.scheme == "sn" && uri.host == "subscription" || uri.scheme == "clash") {
                importSubscription(uri)
            } else {
                importProfile(uri)
            }
        }
    }

    fun urlTest(): Int {
        if (!DataStore.serviceState.connected || connection.service == null) {
            error("not started")
        }
        return connection.service!!.urlTest()
    }

    suspend fun importSubscription(uri: Uri) {
        val group: ProxyGroup

        val url = uri.getQueryParameter("url")
        if (!url.isNullOrBlank()) {
            group = ProxyGroup(type = GroupType.SUBSCRIPTION)
            val subscription = SubscriptionBean()
            group.subscription = subscription

            // cleartext format
            subscription.link = url
            group.name = uri.getQueryParameter("name")
        } else {
            val data = uri.encodedQuery.takeIf { !it.isNullOrBlank() } ?: return
            try {
                group = KryoConverters.deserialize(
                    ProxyGroup().apply { export = true }, Util.zlibDecompress(Util.b64Decode(data))
                ).apply {
                    export = false
                }
            } catch (e: Exception) {
                onMainDispatcher {
                    alert(e.readableMessage).show()
                }
                return
            }
        }

        val name = group.name.takeIf { !it.isNullOrBlank() } ?: group.subscription?.link
        ?: group.subscription?.token
        if (name.isNullOrBlank()) return

        group.name = group.name.takeIf { !it.isNullOrBlank() }
            ?: ("Subscription #" + System.currentTimeMillis())

        onMainDispatcher {

            displayFragmentWithId(R.id.nav_group)

            MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.subscription_import)
                .setMessage(getString(R.string.subscription_import_message, name))
                .setPositiveButton(R.string.yes) { _, _ ->
                    runOnDefaultDispatcher {
                        finishImportSubscription(group)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()

        }

    }

    private suspend fun finishImportSubscription(subscription: ProxyGroup) {
        GroupManager.createGroup(subscription)
        GroupUpdater.startUpdate(subscription, true)
    }

    suspend fun importProfile(uri: Uri) {
        val profile = try {
            parseProxies(uri.toString()).getOrNull(0) ?: error(getString(R.string.no_proxies_found))
        } catch (e: Exception) {
            onMainDispatcher {
                alert(e.readableMessage).show()
            }
            return
        }

        onMainDispatcher {
            MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.profile_import)
                .setMessage(getString(R.string.profile_import_message, profile.displayName()))
                .setPositiveButton(R.string.yes) { _, _ ->
                    runOnDefaultDispatcher {
                        finishImportProfile(profile)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

    }

    private suspend fun finishImportProfile(profile: AbstractBean) {
        val targetId = DataStore.selectedGroupForImport()

        ProfileManager.createProfile(targetId, profile)

        onMainDispatcher {
            displayFragmentWithId(R.id.nav_configuration)

            snackbar(resources.getQuantityString(R.plurals.added, 1, 1)).show()
        }
    }

    override fun missingPlugin(profileName: String, pluginName: String) {
        val pluginEntity = PluginEntry.find(pluginName)

        // unknown exe or neko plugin
        if (pluginEntity == null) {
            snackbar(getString(R.string.plugin_unknown, pluginName)).show()
            return
        }

        // official exe

        MaterialAlertDialogBuilder(this).setTitle(R.string.missing_plugin)
            .setMessage(
                getString(
                    R.string.profile_requiring_plugin, profileName, pluginEntity.displayName
                )
            )
            .setPositiveButton(R.string.action_download) { _, _ ->
                showDownloadDialog(pluginEntity)
            }
            .setNeutralButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.action_learn_more) { _, _ ->
                launchCustomTab("https://matsuridayo.github.io/nb4a-plugin/")
            }
            .show()
    }

    private fun showDownloadDialog(pluginEntry: PluginEntry) {
        var index = 0
        var playIndex = -1
        var fdroidIndex = -1

        val items = mutableListOf<String>()
        if (pluginEntry.downloadSource.playStore) {
            items.add(getString(R.string.install_from_play_store))
            playIndex = index++
        }
        if (pluginEntry.downloadSource.fdroid) {
            items.add(getString(R.string.install_from_fdroid))
            fdroidIndex = index++
        }

        items.add(getString(R.string.download))
        val downloadIndex = index

        MaterialAlertDialogBuilder(this).setTitle(pluginEntry.name)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    playIndex -> launchCustomTab("https://play.google.com/store/apps/details?id=${pluginEntry.packageName}")
                    fdroidIndex -> launchCustomTab("https://f-droid.org/packages/${pluginEntry.packageName}/")
                    downloadIndex -> launchCustomTab(pluginEntry.downloadSource.downloadLink)
                }
            }
            .show()
    }

    /**
     * The service button belongs to the profile list. On settings / DNS / tools it would sit
     * on top of the last row and swallow taps, and fragment restoration after a theme or
     * configuration change skips [displayFragment], so reconcile the visibility here too.
     */
    private fun syncServiceButtonVisibility(fragment: androidx.fragment.app.Fragment?) {
        if (fragment is ConfigurationFragment) {
            binding.stats.allowShow = true
            binding.fab.show()
        } else {
            val showBar = DataStore.showBottomBar
            binding.stats.allowShow = showBar
            if (!showBar) binding.stats.performHide()
            binding.fab.hide()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) {
            // Let pending fragment transactions commit before deciding which screen is shown.
            binding.fragmentHolder.post {
                if (isFinishing || isDestroyed) return@post
                syncServiceButtonVisibility(
                    supportFragmentManager.findFragmentById(R.id.fragment_holder)
                )
            }
        }
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        if (item.isChecked) binding.drawerLayout.closeDrawers() else {
            return displayFragmentWithId(item.itemId)
        }
        return true
    }


    @SuppressLint("CommitTransaction")
    fun displayFragment(fragment: ToolbarFragment) {
        syncServiceButtonVisibility(fragment)
        val spot = captureFocusSpot()
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                R.anim.m3_fragment_in,
                R.anim.m3_fragment_out,
                R.anim.m3_fragment_in,
                R.anim.m3_fragment_out
            )
            .replace(R.id.fragment_holder, fragment)

            .commitAllowingStateLoss()
        binding.drawerLayout.closeDrawers()
        if (SagerNet.isTv) {
            beginFocusHandoff(fragment, spot)
        }
    }

    override fun requestInitialFocus(): Boolean {
        val fragment = supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
            ?: return false
        return fragment.focusContent()
    }

    /**
     * D-pad hand-off (TV). The fragment view only exists after the transaction commits, and its
     * list can still be empty while the database loads, so retry on every layout pass until
     * something takes focus, the user moves focus themselves, or the timeout expires.
     */
    private var pendingFocusHost: ToolbarFragment? = null
    private var pendingFocusSpot: FocusSpot? = null
    private var pendingSpotRestored = false

    private val focusHandoffTimeout = 1500L

    private class FocusSpot(val listId: Int, val position: Int)

    private val focusHandoffRetry = ViewTreeObserver.OnGlobalLayoutListener {
        runFocusHandoff()
    }

    private fun beginFocusHandoff(fragment: ToolbarFragment, spot: FocusSpot?) {
        pendingFocusHost = fragment
        pendingFocusSpot = spot
        pendingSpotRestored = false
        binding.fragmentHolder.post { runFocusHandoff() }
        binding.fragmentHolder.postDelayed({ endFocusHandoff() }, focusHandoffTimeout)
    }

    private fun runFocusHandoff() {
        val host = pendingFocusHost ?: return
        if (!host.isAdded || host !== supportFragmentManager.findFragmentById(R.id.fragment_holder)) {
            endFocusHandoff()
            return
        }
        val focused = currentFocus
        if (focused != null && focused.isAttachedToWindow) {
            // The user already moved focus (or the activity restored it): do not steal it back.
            endFocusHandoff()
            return
        }
        val root = host.view ?: return
        val spot = pendingFocusSpot
        if (!pendingSpotRestored && spot != null) {
            pendingSpotRestored = true
            val list = root.findViewById<RecyclerView>(spot.listId)
            if (list != null && (list.adapter?.itemCount ?: 0) > spot.position) {
                list.scrollToPosition(spot.position)
            }
        }
        if (host.focusContent()) {
            endFocusHandoff()
        }
    }

    private fun endFocusHandoff() {
        pendingFocusHost = null
        pendingFocusSpot = null
    }

    private fun findFirstRecycler(view: View): RecyclerView? {
        if (view is RecyclerView) return view
        if (view !is ViewGroup) return null
        for (i in 0 until view.childCount) {
            findFirstRecycler(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    /** Remember the focused list row so the next visit opens on the same spot. */
    private fun captureFocusSpot(): FocusSpot? {
        val focused = currentFocus ?: return null
        var parent = focused.parent
        while (parent != null) {
            if (parent is RecyclerView) {
                val holder = parent.findContainingViewHolder(focused) ?: return null
                val position = holder.bindingAdapterPosition
                return if (position == RecyclerView.NO_POSITION) null else FocusSpot(parent.id, position)
            }
            parent = parent.parent
        }
        return null
    }

    fun displayFragmentWithId(@IdRes id: Int): Boolean {
        when (id) {
            R.id.nav_configuration -> {
                displayFragment(ConfigurationFragment())
            }

            R.id.nav_group -> displayFragment(GroupFragment())
            R.id.nav_route -> displayFragment(RouteFragment())
            R.id.nav_settings -> displayFragment(SettingsFragment())
            R.id.nav_traffic -> displayFragment(WebviewFragment())
            R.id.nav_traffic_monitor -> displayFragment(TrafficMonitorFragment())
            R.id.nav_tools -> displayFragment(ToolsFragment())
            R.id.nav_logcat -> displayFragment(LogcatFragment())
            R.id.nav_about -> displayFragment(AboutFragment())

            else -> return false
        }
        navigation.menu.findItem(id).isChecked = true
        return true
    }

    private fun changeState(
        state: BaseService.State,
        msg: String? = null,
        animate: Boolean = false,
    ) {
        val lastState = DataStore.serviceState
        DataStore.serviceState = state

        binding.fab.changeState(state, lastState, animate)
        binding.stats.changeState(state)
        if (msg != null) snackbar(getString(R.string.vpn_error, msg)).show()
    }

    override fun snackbarInternal(text: CharSequence): Snackbar {
        return Snackbar.make(binding.coordinator, text, Snackbar.LENGTH_LONG).apply {
            if (binding.fab.isShown) {
                anchorView = binding.fab
            }
            // TODO
        }
    }

    override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
        changeState(state, msg, true)
    }

    val connection = SagerConnection(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND, true)
    override fun onServiceConnected(service: ISagerNetService) = changeState(
        try {
            BaseService.State.values()[service.state]
        } catch (_: RemoteException) {
            BaseService.State.Idle
        }
    )

    override fun onServiceDisconnected() = changeState(BaseService.State.Idle)
    override fun onBinderDied() {
        if (isDestroyed || isFinishing) return
        connection.disconnect(this)
        connection.connect(this, this)
    }

    private val connect = registerForActivityResult(VpnRequestActivity.StartService()) {
        if (it) snackbar(R.string.vpn_permission_denied).show()
    }

    // may NOT called when app is in background
    // ONLY do UI update here, write DB in bg process
    override fun cbSpeedUpdate(stats: SpeedDisplayData) {
        binding.stats.updateSpeed(stats.txRateProxy, stats.rxRateProxy)
    }

    override fun cbTrafficUpdate(data: TrafficData) {
        runOnDefaultDispatcher {
            ProfileManager.postUpdate(data)
        }
    }

    override fun cbSelectorUpdate(id: Long) {
        val old = DataStore.selectedProxy
        DataStore.selectedProxy = id
        DataStore.currentProfile = id
        runOnDefaultDispatcher {
            ProfileManager.postUpdate(old, true)
            ProfileManager.postUpdate(id, true)
        }
    }

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
        when (key) {
            Key.SERVICE_MODE -> {
                // Rebind immediately to the newly selected service class and reset UI to Stopped
                // so a stopping previous service cannot leave the FAB disabled in State.Stopping.
                changeState(BaseService.State.Stopped)
                onBinderDied()
            }
            Key.PROXY_APPS, Key.BYPASS_MODE, Key.INDIVIDUAL -> {
                if (DataStore.serviceState.canStop) {
                    snackbar(getString(R.string.need_reload)).setAction(R.string.apply) {
                        SagerNet.reloadService()
                    }.show()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val liveState = connection.syncOrReconnect(
            this, this, SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND
        )
        if (liveState != null && liveState != DataStore.serviceState) {
            changeState(liveState)
        }
    }

    override fun onStop() {
        connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_BACKGROUND)
        super.onStop()
    }

    override fun onDestroy() {
        binding.coordinator.viewTreeObserver.removeOnPreDrawListener(fabBarOffsetListener)
        binding.fragmentHolder.viewTreeObserver.removeOnGlobalLayoutListener(focusHandoffRetry)
        super.onDestroy()
        GroupManager.userInterface = null
        DataStore.configurationStore.unregisterChangeListener(this)
        connection.disconnect(this)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (super.onKeyDown(keyCode, event)) return true
        if (binding.drawerLayout.isDrawerVisible(GravityCompat.START)) return false

        val fragment =
            supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
        return fragment?.onKeyDown(keyCode, event) == true
    }



    private val fabBarOffsetListener = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            syncFabWithStatsBar()
            return true
        }
    }

    /**
     * The stats bar slides up over the anchored service button once the service is
     * connected. Lift the button just enough to stay clear of the bar, and let it
     * drop back as soon as the bar hides again (scroll down or service stopped).
     */
    private fun syncFabWithStatsBar() {
        val bar = binding.stats
        val fab = binding.fab
        if (bar.height == 0 || fab.height == 0) {
            fab.translationY = 0f
            return
        }
        val gap = resources.getDimension(R.dimen.fab_stats_bar_gap)
        val barTop = bar.top + bar.translationY
        val fabBottom = fab.top + fab.height
        val overlap = if (bar.translationY < bar.height) fabBottom + gap - barTop else 0f
        val target = if (overlap > 0f) -overlap else 0f
        if (fab.translationY != target) fab.translationY = target
    }

    private fun toggleService() {
        if (!binding.fab.isEnabled) return
        if (DataStore.serviceState.canStop) SagerNet.stopService() else connect.launch(null)
    }



}
