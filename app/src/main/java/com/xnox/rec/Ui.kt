package com.xnox.rec

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.random.Random

class Stars(c: Context) : View(c) {
  private val dots = List(90) { floatArrayOf(Random.nextFloat(), Random.nextFloat(), 1f + Random.nextFloat() * 3) }
  private val p = Paint(Paint.ANTI_ALIAS_FLAG)
  var moving = true
  override fun onDraw(c: Canvas) {
    val t = if (moving) System.currentTimeMillis() % 100_000 / 100_000f else 0f
    dots.forEachIndexed { i, d ->
      p.color = if (i % 4 == 0) 0x99DC143C.toInt() else 0x88C0C0C0.toInt()
      c.drawCircle(d[0] * width, (d[1] + t * (1 + i % 3)) % 1f * height, d[2], p)
    }
    if (moving) postInvalidateDelayed(50)
  }
}

/** Black panel, gold border and corner vines. */
class Vines : Drawable() {
  private val p = Paint(Paint.ANTI_ALIAS_FLAG)
  override fun draw(c: Canvas) {
    val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
    p.style = Paint.Style.FILL; p.color = 0xEE050505.toInt()
    c.drawRoundRect(0f, 0f, w, h, 32f, 32f, p)
    p.color = 0xFFD4AF37.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 3f
    c.drawRoundRect(2f, 2f, w - 2, h - 2, 30f, 30f, p)
    for ((sx, sy) in listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)) {
      c.save(); c.scale(sx, sy, w / 2, h / 2)
      val vine = Path().apply { moveTo(8f, h * .55f); cubicTo(0f, 0f, 40f, 24f, 90f, 7f) }
      p.style = Paint.Style.STROKE; c.drawPath(vine, p)
      p.style = Paint.Style.FILL; c.drawOval(30f, 10f, 48f, 18f, p); c.drawOval(9f, 28f, 16f, 44f, p)
      c.restore()
    }
  }
  override fun setAlpha(a: Int) {}
  override fun setColorFilter(f: ColorFilter?) {}
  @Deprecated("") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
