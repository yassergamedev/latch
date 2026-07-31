package com.joysticklock.app.lock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewParent
import androidx.core.content.ContextCompat
import com.joysticklock.app.R
import kotlin.math.hypot
import kotlin.math.min

/**
 * Simple 3x3 pattern lock view for setup and unlock.
 * Blocks parent scroll interception while drawing.
 */
class PatternLockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onPatternComplete(cells: List<Int>)
        fun onPatternCleared() {}
    }

    var listener: Listener? = null

    private val selected = mutableListOf<Int>()
    private var currentX = 0f
    private var currentY = 0f
    private var tracking = false
    private var touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x66FFFFFF
    }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dot_filled)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xCC7CB3FF.toInt()
    }
    private val path = Path()

    init {
        isClickable = true
        isFocusable = true
    }

    fun clear() {
        selected.clear()
        tracking = false
        path.reset()
        listener?.onPatternCleared()
        invalidate()
    }

    fun useLightTheme(light: Boolean) {
        if (light) {
            dotPaint.color = 0x44000000
            selectedPaint.color = ContextCompat.getColor(context, R.color.primary)
            linePaint.color = 0xCC3B82F6.toInt()
        } else {
            dotPaint.color = 0x66FFFFFF
            selectedPaint.color = ContextCompat.getColor(context, R.color.dot_filled)
            linePaint.color = 0xCC7CB3FF.toInt()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val centers = cellCenters()
        val radius = cellRadius()

        if (selected.isNotEmpty()) {
            path.reset()
            val first = centers[selected[0]]
            path.moveTo(first.first, first.second)
            for (i in 1 until selected.size) {
                val c = centers[selected[i]]
                path.lineTo(c.first, c.second)
            }
            if (tracking) {
                path.lineTo(currentX, currentY)
            }
            canvas.drawPath(path, linePaint)
        }

        centers.forEachIndexed { index, (x, y) ->
            val paint = if (index in selected) selectedPaint else dotPaint
            canvas.drawCircle(x, y, radius, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parentDisallowIntercept(true)
                selected.clear()
                tracking = true
                currentX = event.x
                currentY = event.y
                hitTest(event.x, event.y)?.let { addCell(it) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                parentDisallowIntercept(true)
                currentX = event.x
                currentY = event.y
                hitTest(event.x, event.y)?.let { addCell(it) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                parentDisallowIntercept(false)
                invalidate()
                if (selected.isNotEmpty()) {
                    listener?.onPatternComplete(selected.toList())
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun parentDisallowIntercept(disallow: Boolean) {
        var p: ViewParent? = parent
        while (p != null) {
            p.requestDisallowInterceptTouchEvent(disallow)
            p = p.parent
        }
    }

    private fun addCell(index: Int) {
        if (index in selected) return
        selected.add(index)
    }

    private fun hitTest(x: Float, y: Float): Int? {
        val centers = cellCenters()
        val hit = cellRadius() * 2.4f + touchSlop
        var best: Int? = null
        var bestDist = Float.MAX_VALUE
        centers.forEachIndexed { index, (cx, cy) ->
            val d = hypot(x - cx, y - cy)
            if (d <= hit && d < bestDist) {
                bestDist = d
                best = index
            }
        }
        return best
    }

    private fun cellCenters(): List<Pair<Float, Float>> {
        val size = min(width, height).toFloat()
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        val step = size / 3f
        return buildList {
            for (row in 0 until 3) {
                for (col in 0 until 3) {
                    add(left + step * (col + 0.5f) to top + step * (row + 0.5f))
                }
            }
        }
    }

    private fun cellRadius(): Float = min(width, height) / 16f
}
