package com.nxg.openclawproot.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.View

/** Draws a number on everything that can be touched, so an icon without a name can be named. */
class NumberView(context: Context, private val places: List<Rect>) : View(context) {
    private val unit = resources.displayMetrics.density
    private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 38, 38) }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 14 * unit; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }

    override fun onDraw(canvas: Canvas) {
        val origin = IntArray(2).also(::getLocationOnScreen)
        places.forEachIndexed { i, r ->
            val text = (i + 1).toString()
            val half = maxOf(11 * unit, ink.measureText(text) / 2 + 5 * unit)
            val x = (r.left - origin[0] + half).coerceIn(half, maxOf(half, width - half))
            val y = (r.centerY() - origin[1]).toFloat().coerceIn(11 * unit, maxOf(11 * unit, height - 11 * unit))
            canvas.drawRoundRect(x - half, y - 11 * unit, x + half, y + 11 * unit, 6 * unit, 6 * unit, back)
            canvas.drawText(text, x, y + 5 * unit, ink)
        }
    }
}
