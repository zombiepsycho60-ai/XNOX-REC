package com.xnox.rec

import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.media.MediaCodecList
import android.provider.MediaStore
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import kotlin.concurrent.thread

class MainActivity : Activity() {
  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 80, 40, 80) }
    fun text(s: String) = TextView(this).apply { text = s; setTextColor(Color.LTGRAY); textSize = 16f; root.addView(this) }
    root.addView(ImageView(this).apply { setImageResource(R.drawable.logo); adjustViewBounds = true })
    text("XNOX REC · Developer by XNOX · 0.1 engine test")
    @Suppress("DEPRECATION") val hz = windowManager.defaultDisplay.refreshRate
    text("Display now: %.0f Hz".format(hz))
    val status = text("Root: not checked")
    val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
    fun <T> choice(label: String, key: String, values: List<Pair<String, T>>, def: Int) {
      var n = def
      val saved = prefs.all[key]
      values.indexOfFirst { it.second == saved }.let { if (it >= 0) n = it }
      val btn = Button(this)
      fun apply() {
        btn.text = "$label: ${values[n].first}"
        val v: Any? = values[n].second
        prefs.edit().apply { if (v is Int) putInt(key, v) else putString(key, v as String) }.apply()
      }
      btn.setOnClickListener { n = (n + 1) % values.size; apply() }
      apply(); root.addView(btn)
    }
    choice("Target FPS", "fps", listOf("30" to 30, "60" to 60, "90" to 90, "120" to 120), 1)
    choice("Resolution", "res", listOf("Native" to 0, "1080p" to 1080, "720p" to 720), 1)
    choice("Bitrate", "mbps", listOf("8 Mbps" to 8, "16 Mbps" to 16, "32 Mbps" to 32), 1)
    choice("Codec", "mime", listOf("H.264" to "video/avc", "H.265" to "video/hevc"), 0)
    text("Video only: this build records no audio.")
    val go = Button(this).apply { text = "Check root and open floating REC"; root.addView(this) }
    go.setOnClickListener {
      if (!Settings.canDrawOverlays(this)) {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        return@setOnClickListener
      }
      status.text = "Root: waiting for permission…"
      thread {
        fun sh(vararg c: String) = try {
          ProcessBuilder(*c).redirectErrorStream(true).start().inputStream.bufferedReader().readText().trim()
        } catch (e: java.io.IOException) { "" }
        val ok = "uid=0" in sh("su", "-c", "id")
        val manager = if (ok) sh("su", "-v") else ""
        runOnUiThread {
          status.text = if (ok) "Root: granted ($manager)" else "Root: unavailable or denied. Recording is disabled."
          if (ok) startForegroundService(Intent(this, PanelService::class.java))
        }
      }
    }
    fun nav(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() }; root.addView(this) }
    nav("Recordings") { library() }
    nav("Diagnostics and performance") { diagnostics() }
    nav("Panel size") { cycle("size", listOf(80, 100, 130)) }
    nav("Panel opacity") { cycle("alpha", listOf(60, 80, 100)) }
    nav("Star animation on/off") { prefs.edit().putBoolean("stars", !prefs.getBoolean("stars", true)).apply(); recreate() }
    nav("About") { page("About", "XNOX REC 0.2\nDeveloper by XNOX\nUses Android platform APIs and the Kotlin standard library (Apache 2.0).") }
    show(root)
  }

  private fun show(v: LinearLayout) {
    val stars = Stars(this).apply { moving = getSharedPreferences("cfg", MODE_PRIVATE).getBoolean("stars", true) }
    setContentView(FrameLayout(this).apply {
      fitsSystemWindows = true; addView(stars); addView(ScrollView(context).apply { addView(v) })
    })
  }

  private fun cycle(key: String, values: List<Int>) {
    val p = getSharedPreferences("cfg", MODE_PRIVATE)
    val n = values[(values.indexOf(p.getInt(key, 100)) + 1) % values.size]
    p.edit().putInt(key, n).apply()
    Toast.makeText(this, "$n%. Close and reopen the panel to apply.", Toast.LENGTH_SHORT).show()
  }

  private fun page(title: String, body: String): LinearLayout {
    val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 80, 40, 80) }
    v.addView(Button(this).apply { text = "← Home"; setOnClickListener { recreate() } })
    v.addView(TextView(this).apply { text = "$title\n\n$body"; setTextColor(Color.LTGRAY); setTextIsSelectable(true) })
    show(v); return v
  }

  private fun library() {
    val perm = if (android.os.Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_VIDEO" else "android.permission.READ_EXTERNAL_STORAGE"
    if (checkSelfPermission(perm) != 0) { requestPermissions(arrayOf(perm), 1); return }
    val v = page("Recordings", "Tap to play. Hold to share or delete.")
    val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    contentResolver.query(base, arrayOf("_id", "_display_name", "duration", "_size", "width", "height"),
      "_data LIKE ?", arrayOf("%/Movies/XNOXREC/XNOX_%"), "date_added DESC")?.use { c ->
      while (c.moveToNext()) {
        val uri = ContentUris.withAppendedId(base, c.getLong(0))
        v.addView(Button(this).apply {
          text = "${c.getString(1)}\n${c.getLong(2) / 1000}s · ${c.getLong(3) / 1_000_000} MB · ${c.getInt(4)}x${c.getInt(5)}"
          setOnClickListener {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(1), "Play"))
          }
          setOnLongClickListener {
            android.app.AlertDialog.Builder(context).setItems(arrayOf("Share", "Delete")) { _, n ->
              if (n == 0) startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri).addFlags(1), "Share"))
              else if (android.os.Build.VERSION.SDK_INT >= 30)
                startIntentSenderForResult(MediaStore.createDeleteRequest(contentResolver, listOf(uri)).intentSender, 2, null, 0, 0, 0)
            }.show(); true
          }
        })
      }
    }
  }

  private fun diagnostics() {
    page("Diagnostics", "Checking…")
    val apk = applicationInfo.sourceDir
    val modes = windowManager.defaultDisplay.supportedModes.joinToString { "%.0f Hz".format(it.refreshRate) }
    val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
    thread {
      fun su(vararg a: String) = try {
        ProcessBuilder("su", *a).redirectErrorStream(true).start().inputStream.bufferedReader().readText().trim()
      } catch (e: java.io.IOException) { "su unavailable: ${e.message}" }
      val enc = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder && it.isHardwareAccelerated }
        .flatMap { c -> c.supportedTypes.filter { it == "video/avc" || it == "video/hevc" }.map { t ->
          val cap = c.getCapabilitiesForType(t).videoCapabilities
          val ok = listOf(30, 60, 90, 120).filter { cap.areSizeAndRateSupported(1920, 1080, it.toDouble()) }
          "${c.name}: 1080p $ok fps" } }.joinToString("\n")
      val report = listOf(
        "Android ${android.os.Build.VERSION.RELEASE} (capture needs 14+)",
        "Root manager: " + su("-v"), "Helper identity: " + su("2000", "-c", "id"),
        su("2000", "-c", "CLASSPATH='$apk' exec app_process /system/bin com.xnox.rec.Engine probe"),
        "Display modes: $modes", enc,
        "Last encoder: " + prefs.getString("encoder", "none"),
        "Last recording: " + prefs.getString("perf", "none"),
        "Dropped frames, latency, temperature: not measured").joinToString("\n")
      runOnUiThread {
        page("Diagnostics", report).addView(Button(this).apply {
          text = "Export"
          setOnClickListener { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), "Export")) }
        })
      }
    }
  }
}
