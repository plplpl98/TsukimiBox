package io.nekohasekai.sagernet.widget

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.text.format.Formatter
import android.util.AttributeSet
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.whenStarted
import com.google.android.material.bottomappbar.BottomAppBar
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.utils.IpRegion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class StatsBar @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
    defStyleAttr: Int = R.attr.bottomAppBarStyle,
) : BottomAppBar(context, attrs, defStyleAttr) {
    private var viewsBound = false
    private lateinit var statusText: TextView
    private lateinit var txText: TextView
    private lateinit var rxText: TextView
    private lateinit var progress: View
    private lateinit var behavior: YourBehavior

    var allowShow = true
    private var connectionTest: Job? = null
    private var barTransition: Job? = null
    private var statusReset: Job? = null
    private var idleStatus: CharSequence = ""
    private var testing = false

    override fun getBehavior(): YourBehavior {
        if (!this::behavior.isInitialized) behavior = YourBehavior { allowShow }
        return behavior
    }

    class YourBehavior(val getAllowShow: () -> Boolean) : Behavior() {

        override fun onNestedScroll(
            coordinatorLayout: CoordinatorLayout, child: BottomAppBar, target: View,
            dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int,
            type: Int, consumed: IntArray,
        ) {
            super.onNestedScroll(
                coordinatorLayout,
                child,
                target,
                dxConsumed,
                dyConsumed + dyUnconsumed,
                dxUnconsumed,
                0,
                type,
                consumed
            )
        }

        override fun slideUp(child: BottomAppBar) {
            if (!getAllowShow()) return
            super.slideUp(child)
        }

        override fun slideDown(child: BottomAppBar) {
            if (!getAllowShow()) return
            super.slideDown(child)
        }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        bindViews()
    }

    /**
     * Views used to be looked up inside setOnClickListener, which made every
     * call before the listener was installed crash-y and kept the row from
     * showing a ripple. Bind them once, right after inflation instead.
     */
    private fun bindViews() {
        if (viewsBound) return
        statusText = findViewById<TextView>(R.id.status) ?: return
        txText = findViewById<TextView>(R.id.tx) ?: return
        rxText = findViewById<TextView>(R.id.rx) ?: return
        progress = findViewById<View>(R.id.test_progress) ?: return
        // Tap (and on TV, OK on the focused row) hands the press back to the bar.
        findViewById<View>(R.id.stats_content)?.let { row ->
            row.setOnClickListener { performClick() }
        }
        viewsBound = true
    }

    override fun setOnClickListener(l: OnClickListener?) {
        super.setOnClickListener(l)
        bindViews()
    }

    private fun setStatus(text: CharSequence) {
        bindViews()
        if (!viewsBound) return
        TooltipCompat.setTooltipText(this, text)
        if (statusText.text.toString() == text.toString()) return
        statusText.animate().cancel()
        statusText.animate().alpha(0f).setDuration(80L).withEndAction {
            statusText.text = text
            statusText.animate().alpha(1f).setDuration(120L).start()
        }.start()
    }

    fun changeState(state: BaseService.State) {
        bindViews()
        val activity = context.findActivity() as? MainActivity ?: return
        cancelTest()
        val connected = state == BaseService.State.Connected
        isEnabled = connected
        isClickable = connected
        hideOnScroll = connected
        findViewById<View>(R.id.stats_content)?.apply {
            isEnabled = connected
            isClickable = connected
            if (SagerNet.isTv) {
                // The row itself is the D-pad target: keep a dead bar out of the focus graph.
                isFocusable = connected
                if (!connected && hasFocus()) clearFocus()
            }
        }
        if (!connected) updateSpeed(0, 0)
        idleStatus = context.getText(when (state) {
            BaseService.State.Connected -> R.string.vpn_connected
            BaseService.State.Connecting -> R.string.connecting
            BaseService.State.Stopping -> R.string.stopping
            else -> R.string.not_connected
        })
        setStatus(idleStatus)
        barTransition?.cancel()
        barTransition = activity.lifecycleScope.launch {
            delay(100L)
            activity.whenStarted {
                if (connected && allowShow) performShow() else performHide()
            }
        }
    }

    @SuppressLint("SetTextI18n")
    fun updateSpeed(txRate: Long, rxRate: Long) {
        bindViews()
        if (!viewsBound) return
        txText.text = "▲  ${context.getString(
            R.string.speed, Formatter.formatFileSize(context, txRate)
        )}"
        rxText.text = "▼  ${context.getString(
            R.string.speed, Formatter.formatFileSize(context, rxRate)
        )}"
    }

    private fun cancelTest() {
        connectionTest?.cancel()
        connectionTest = null
        statusReset?.cancel()
        statusReset = null
        if (viewsBound && testing) {
            testing = false
            progress.visibility = View.GONE
        }
    }

    fun testConnection() {
        bindViews()
        val activity = context.findActivity() as? MainActivity ?: return
        if (!viewsBound || !isEnabled || connectionTest?.isActive == true) return
        statusReset?.cancel()
        statusReset = null
        testing = true
        progress.visibility = View.VISIBLE
        setStatus(context.getText(R.string.connection_test_testing))
        connectionTest = activity.lifecycleScope.launch {
            val started = SystemClock.elapsedRealtime()
            var failed = false
            // Latency and region are independent requests, so the IP lookup runs alongside
            // the URL test instead of adding its round-trip to the displayed latency.
            val ipLookup = async(Dispatchers.IO) {
                val id = DataStore.ipRegionApi
                val url = IpRegion.urlFor(id, DataStore.ipRegionCustomUrl) ?: return@async null
                withTimeoutOrNull(IP_LOOKUP_TIMEOUT) {
                    try {
                        IpRegion.fetch(
                            url, id, IP_LOOKUP_TIMEOUT.toInt(),
                            useProxy = DataStore.serviceState.started,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logs.w(e.toString())
                        null
                    }
                }
            }
            val result = try {
                val elapsed = withContext(Dispatchers.IO) { activity.urlTest() }
                formatTestResult(elapsed, ipLookup.await())
            } catch (e: CancellationException) {
                ipLookup.cancel()
                throw e
            } catch (e: Exception) {
                ipLookup.cancel()
                Logs.w(e.toString())
                failed = true
                activity.snackbar(
                    context.getString(R.string.connection_test_error, e.readableMessage)
                ).show()
                context.getText(R.string.connection_test_fail)
            }
            // Keep the spinner up for a moment so a fast reply never flashes.
            val spent = SystemClock.elapsedRealtime() - started
            if (spent < MIN_TEST_DURATION) delay(MIN_TEST_DURATION - spent)
            testing = false
            progress.visibility = View.GONE
            setStatus(result)
            statusReset = activity.lifecycleScope.launch {
                delay(if (failed) FAIL_RESULT_SHOW else SUCCESS_RESULT_SHOW)
                setStatus(idleStatus)
            }
        }
    }

    private fun formatTestResult(elapsed: Int, info: IpRegion.Info?): String =
        if (info == null) {
            context.getString(R.string.connection_test_latency, elapsed)
        } else {
            context.getString(
                R.string.connection_test_latency_ip,
                elapsed,
                info.ip,
                info.country.ifBlank { context.getString(R.string.ip_region_unknown) },
            )
        }

    companion object {
        private const val MIN_TEST_DURATION = 400L
        private const val SUCCESS_RESULT_SHOW = 5_000L
        private const val FAIL_RESULT_SHOW = 5_000L
        private const val IP_LOOKUP_TIMEOUT = 4_000L
    }
}
