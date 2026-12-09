package io.nekohasekai.sagernet.ui.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import io.nekohasekai.sagernet.R

/**
 * Draws a hairline between rows of the same group.
 *
 * The rows share one tonal surface, so without a separator a group of five settings reads as
 * a single undifferentiated block. The line is inset to the title baseline and deliberately
 * stops short of both edges, so it separates rows without boxing the group in.
 */
class SettingsDividerDecoration(context: Context) : RecyclerView.ItemDecoration() {

    private val paint = Paint().apply {
        isAntiAlias = true
        color = MaterialColors.getColor(context, R.attr.colorOutlineVariant, Color.GRAY)
        alpha = DIVIDER_ALPHA
    }

    private val startInset = context.resources.getDimensionPixelSize(R.dimen.settings_divider_inset)
    private val endInset = context.resources.getDimensionPixelSize(R.dimen.settings_divider_end_inset)
    private val thickness = context.resources.displayMetrics.density

    // onDrawOver, not onDraw: the row paints an opaque surface over the decoration layer, so
    // a line drawn before the children would be invisible.
    override fun onDrawOver(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val adapter = parent.adapter as? SettingsAdapter ?: return
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.height <= 0) continue
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION) continue
            // Only between two rows of a group: a line above the first row would sit on the
            // rounded edge of the surface.
            val row = adapter.rowAt(position) as? SettingsRow.Content ?: continue
            if (row.isFirst) continue

            val top = (child.top + child.translationY).toInt()
            val ltr = parent.layoutDirection != View.LAYOUT_DIRECTION_RTL
            val left = if (ltr) startInset else endInset
            val right = if (ltr) parent.width - endInset else parent.width - startInset
            if (right <= left) continue
            c.drawRect(
                left.toFloat(),
                top.toFloat(),
                right.toFloat(),
                top + thickness,
                paint,
            )
        }
    }

    private companion object {
        /** Fraction of [R.attr.colorOutlineVariant] opacity; a full-strength line is too loud. */
        const val DIVIDER_ALPHA = 0x66
    }
}