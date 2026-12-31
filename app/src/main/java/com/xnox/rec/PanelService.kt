package com.xnox.rec

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.MediaScannerConnection
import android.util.DisplayMetrics
import android.view.*
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class PanelService : Service() {
  private var proc: Process? = null
  private var paused = false
  private var closing = false
  private var panel: LinearLayout? = null
  private lateinit var status: TextView
  private lateinit var rec: Button
  private lateinit var pause: Button
  private val gold = Color.parseColor("#D4AF37")
  override fun onBind(i: Intent?) = null

  override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("rec", "Recorder", NotificationManager.IMPORTANCE_LOW))
    startForeground(1, Notification.Builder(this, "rec").setSmallIcon(android.R.drawable.presence_video_online)
      .setContentTitle("XNOX REC panel active").build())
    if (panel == null) show()
    return START_NOT_STICKY
  }

  private fun button(t: String, color: Int = gold, click: () -> Unit) = Button(this).apply {
    text = t; setTextColor(color); setBackgroundColor(Color.TRANSPARENT); minWidth = 0; minimumWidth = 0
    setOnClickListener { click() }
  }

  private fun show() {
    val wm = getSystemService(WindowManager::class.java)
    val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
    val cfg = getSharedPreferences("cfg", MODE_PRIVATE)
    val box = LinearLayout(this).apply { background = Vines(); setPadding(20, 12, 20, 12); alpha = cfg.getInt("alpha", 100) / 100f }
    lp.x = cfg.getInt("x", 0); lp.y = cfg.getInt("y", 0)
    status = TextView(this).apply { text = "⠿ 00.0s"; setTextColor(gold); setPadding(28, 0, 8, 0); gravity = Gravity.CENTER_VERTICAL }
    var x = 0; var y = 0; var tx = 0f; var ty = 0f
    status.setOnTouchListener { _, e ->
      if (e.action == MotionEvent.ACTION_DOWN) { x = lp.x; y = lp.y; tx = e.rawX; ty = e.rawY }
      if (e.action == MotionEvent.ACTION_MOVE) { lp.x = x + (e.rawX - tx).toInt(); lp.y = y + (e.rawY - ty).toInt(); wm.updateViewLayout(box, lp) }
      if (e.action == MotionEvent.ACTION_UP) {
        cfg.edit().putInt("x", lp.x).putInt("y", lp.y).apply()
        if (kotlin.math.abs(e.rawX - tx) + kotlin.math.abs(e.rawY - ty) < 20)
          for (n in 1 until box.childCount) box.getChildAt(n).let { it.visibility = if (it.visibility == View.GONE) View.VISIBLE else View.GONE }
      }
      true
    }
    rec = button("● REC", Color.RED) { if (proc == null) start() else send("stop") }
    pause = button("❚❚") {
      if (proc != null) { send(if (paused) "resume" else "pause") }
    }
    box.addView(status, -2, -1); box.addView(rec); box.addView(pause)
    box.addView(button("✕") { if (proc == null) stopSelf() else { closing = true; send("stop") } })
    val scale = cfg.getInt("size", 100) / 100f
    for (n in 0 until box.childCount) (box.getChildAt(n) as TextView).textSize = 14f * scale
    panel = box; wm.addView(box, lp)
  }

  private fun send(c: String) {
    try { proc?.outputStream?.apply { write("$c\n".toByteArray()); flush() } } catch (e: java.io.IOException) { toast("Engine lost: ${e.message}") }
  }

  private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

  private fun start() {
    val p = getSharedPreferences("cfg", MODE_PRIVATE)
    val m = DisplayMetrics()
    @Suppress("DEPRECATION") getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(m)
    val short = minOf(m.widthPixels, m.heightPixels)
    val target = p.getInt("res", 1080).let { if (it == 0) short else minOf(it, short) }
    val scale = target.toFloat() / short
    fun size(v: Int) = (v * scale).toInt() / 8 * 8
    val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val args = "/sdcard/Movies/XNOXREC/XNOX_$name.mp4 ${size(m.widthPixels)} ${size(m.heightPixels)} " +
      "${p.getInt("fps", 60)} ${p.getInt("mbps", 16) * 1_000_000} ${p.getString("mime", "video/avc")}"
    val cmd = "CLASSPATH='${applicationInfo.sourceDir}' exec app_process /system/bin com.xnox.rec.Engine $args"
    val pr = try { ProcessBuilder("su", "2000", "-c", cmd).redirectErrorStream(true).start() }
    catch (e: java.io.IOException) { toast("Root unavailable, recording disabled: ${e.message}"); return }
    proc = pr; paused = false; rec.text = "■ STOP"
    thread {
      var result = "Engine exited without saving. Check root permission."
      pr.inputStream.bufferedReader().forEachLine { line ->
        if (line.startsWith("STAT")) {
          p.edit().putString("perf", line.drop(5)).apply()
          status.post { status.text = "⠿ " + line.drop(5).substringBeforeLast(" · ") }
        } else if (line.startsWith("STATE")) status.post { paused = line.endsWith("paused"); pause.text = if (paused) "▶" else "❚❚" }
        else if (line.startsWith("ENCODER")) p.edit().putString("encoder", line.drop(8)).apply()
        else if (line.startsWith("DONE") || line.startsWith("ERROR")) result = line
      }
      val code = pr.waitFor()
      status.post { proc = null; rec.text = "● REC"; pause.text = "❚❚"; toast("$result (exit $code)")
        if (result.startsWith("DONE")) MediaScannerConnection.scanFile(applicationContext, arrayOf(result.drop(5)), null, null)
        if (closing) stopSelf() }
    }
  }

  override fun onDestroy() {
    send("stop"); try { proc?.outputStream?.close() } catch (_: java.io.IOException) {}
    panel?.let { getSystemService(WindowManager::class.java).removeView(it) }; panel = null
  }
}
