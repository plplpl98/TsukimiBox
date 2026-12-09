package io.nekohasekai.sagernet.ui.tv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import io.nekohasekai.sagernet.R

/**
 * Draws the shared D-pad focus frame (res/color/tv_focus_fill + tv_focus_stroke) around the row
 * that currently owns focus. Used on preference screens, whose rows carry no card stroke of their
 * own and whose default focus highlight is invisible on many TV panels.
 *
 * [radiusDp] must match the corner radius of whatever the row draws itself. A grouped row is
 * rounded at 20dp, so the default 4dp frame would cut across the rounded corner and leave the
 * focus indicator looking misaligned on exactly the rows it is meant to highlight.
 */
class TvFocusFrameDecoration(
    context: Context,
    radiusDp: Float = 4f,
) : RecyclerView.ItemDecoration() {

    private val density = context.resources.displayMetrics.density
    private val radius = radiusDp * density
    private val inset = 2f * density
    private val bounds = RectF()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColorStateList(context, R.color.tv_focus_fill)
            ?.getColorForState(FOCUSED, Color.TRANSPARENT) ?: Color.TRANSPARENT
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = ContextCompat.getColorStateList(context, R.color.tv_focus_stroke)
            ?.getColorForState(FOCUSED, Color.TRANSPARENT) ?: Color.TRANSPARENT
    }

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val row = parent.focusedChild ?: return
        bounds.set(row.left + inset, row.top + inset, row.right - inset, row.bottom - inset)
        canvas.drawRoundRect(bounds, radius, radius, fillPaint)
        canvas.drawRoundRect(bounds, radius, radius, strokePaint)
    }

    private companion object {
        val FOCUSED = intArrayOf(android.R.attr.state_focused)
    }
}
