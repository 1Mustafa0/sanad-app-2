package com.example.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View

/**
 * Interactive multi-stroke handwriting pad for drawing letters/words directly inside the keyboard.
 * Supports exporting crisp ink Bitmap for AI recognition (`Firebase.ai` multimodal vision).
 */
class HandwritingCanvasView(context: Context) : View(context) {

    private val strokes = ArrayList<List<SwipePoint>>()
    private var currentStroke = ArrayList<SwipePoint>()

    private val bgPaint = Paint().apply {
        color = Color.parseColor("#FFFFFF")
    }
    private val guideLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#331E3A8A")
        strokeWidth = 2f
    }
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E3A8A")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 10f
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#661E3A8A")
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()

    fun hasStrokes(): Boolean = strokes.isNotEmpty() || currentStroke.isNotEmpty()

    fun clearCanvas() {
        strokes.clear()
        currentStroke.clear()
        invalidate()
    }

    fun undoLastStroke() {
        if (strokes.isNotEmpty()) {
            strokes.removeAt(strokes.lastIndex)
            invalidate()
        }
    }

    fun exportInkBitmap(): Bitmap? {
        if (!hasStrokes() || width <= 0 || height <= 0) return null
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val exportPaint = Paint(inkPaint).apply {
            color = Color.BLACK
            strokeWidth = 12f
        }
        for (stroke in strokes) {
            drawStrokePath(c, stroke, exportPaint)
        }
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val midY = height * 0.68f
        canvas.drawLine(24f, midY, width - 24f, midY, guideLinePaint)

        if (strokes.isEmpty() && currentStroke.isEmpty()) {
            hintPaint.textSize = 15f * resources.displayMetrics.scaledDensity
            canvas.drawText("ارسم الكلمة أو الحرف بإصبعك هنا", width / 2f, height * 0.45f, hintPaint)
        }

        strokes.forEach { drawStrokePath(canvas, it, inkPaint) }
        drawStrokePath(canvas, currentStroke, inkPaint)
    }

    private fun drawStrokePath(canvas: Canvas, pts: List<SwipePoint>, paint: Paint) {
        if (pts.isEmpty()) return
        if (pts.size == 1) {
            canvas.drawPoint(pts.first().x, pts.first().y, paint)
            return
        }
        path.reset()
        path.moveTo(pts.first().x, pts.first().y)
        for (i in 1 until pts.size) {
            path.lineTo(pts[i].x, pts[i].y)
        }
        canvas.drawPath(path, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                currentStroke = ArrayList()
                currentStroke.add(SwipePoint(event.x, event.y))
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                currentStroke.add(SwipePoint(event.x, event.y))
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                currentStroke.add(SwipePoint(event.x, event.y))
                if (currentStroke.isNotEmpty()) {
                    strokes.add(currentStroke)
                }
                currentStroke = ArrayList()
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                currentStroke = ArrayList()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
