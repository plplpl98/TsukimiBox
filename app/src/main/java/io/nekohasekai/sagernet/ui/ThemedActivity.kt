package io.nekohasekai.sagernet.ui

import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.DynamicColors
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.utils.Theme

abstract class ThemedActivity : AppCompatActivity {
    constructor() : super()
    constructor(contentLayoutId: Int) : super(contentLayoutId)

    var themeResId = 0
    var uiMode = 0
    open val isDialog = false

    private var initialFocusRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        if (!isDialog) {
            Theme.apply(this)
        } else {
            Theme.applyDialog(this)
        }
        Theme.applyNightTheme()

        // Material You: derive the M3 colour roles from the wallpaper on Android 12+.
        // Applied after Theme.apply() so the dynamic overlay is not reset by setTheme().
        if (DataStore.dynamicColor) {
            DynamicColors.applyToActivityIfAvailable(this)
        }
        Theme.applyGlass(this)

        super.onCreate(savedInstanceState)

        if (DataStore.liquidGlass) {
            // The glass window background is light in day and dark at night; keep the
            // status / navigation icons legible on both.
            val lightIcons = !Theme.usingNightMode()
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = lightIcons
                isAppearanceLightNavigationBars = lightIcons
            }
        }

        uiMode = resources.configuration.uiMode

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            findViewById<AppBarLayout>(R.id.appbar)?.apply {
                var initialPaddingTop = getTag(R.id.tag_initial_top_padding) as? Int
                if (initialPaddingTop == null) {
                    initialPaddingTop = paddingTop
                    setTag(R.id.tag_initial_top_padding, initialPaddingTop)
                }
                updatePadding(top = initialPaddingTop + top)
            }
            ViewCompat.onApplyWindowInsets(v, insets)
        }
    }

    override fun setTheme(resId: Int) {
        super.setTheme(resId)

        themeResId = resId
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        if (newConfig.uiMode != uiMode) {
            uiMode = newConfig.uiMode
            ActivityCompat.recreate(this)
        }
    }

    /**
     * D-pad entry point: called once per screen when the window gains focus on a TV build.
     * Override it to put the focus on the first meaningful control instead of nowhere.
     */
    open fun requestInitialFocus(): Boolean = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)

        if (!hasFocus || initialFocusRequested || !SagerNet.isTv) return

        findViewById<View>(android.R.id.content)?.post {
            // Second gate: never steal the focus from a view that already took it.
            if (isFinishing || currentFocus != null) {
                initialFocusRequested = true
                return@post
            }
            initialFocusRequested = requestInitialFocus()
            if (!initialFocusRequested) {
                // The fragment commit can still be in flight; retry once before giving up.
                findViewById<View>(android.R.id.content)?.postDelayed({
                    if (!isFinishing && currentFocus == null) {
                        initialFocusRequested = requestInitialFocus()
                    }
                }, 200)
            }
        }
    }

    fun snackbar(@StringRes resId: Int): Snackbar = snackbar("").setText(resId)
    fun snackbar(text: CharSequence): Snackbar = snackbarInternal(text).apply {
        view.findViewById<TextView>(com.google.android.material.R.id.snackbar_text).apply {
            maxLines = 10
        }
    }

    internal open fun snackbarInternal(text: CharSequence): Snackbar = throw NotImplementedError()

}