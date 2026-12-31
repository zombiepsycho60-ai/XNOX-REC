package com.xnox.rec

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.*
import android.os.Bundle
import android.os.Looper
import android.view.Surface
import java.io.File
import kotlin.concurrent.thread

/** uid 2000 helper. Args: "probe", or out width height fps bitrate mime */
object Engine {
  @Volatile var stop = false
  @Volatile var paused = false

  @JvmStatic fun main(a: Array<String>) {
    try {
      check(android.os.Process.myUid() == 2000) { "helper is not running as uid 2000" }
      Looper.prepareMainLooper()
      if (a[0] == "probe") probe() else record(a)
    } catch (e: Throwable) { println("ERROR ${e.cause ?: e}") }
    System.exit(0)
  }

  private fun mirror(w: Int, h: Int, s: Surface): VirtualDisplay {
    val i = Int::class.javaPrimitiveType
    val m = DisplayManager::class.java.getMethod("createVirtualDisplay", String::class.java, i, i, i, Surface::class.java)
    return m.invoke(null, "xnox", w, h, 0, s) as VirtualDisplay? ?: error("display mirroring refused")
  }

  private fun probe() {
    val reader = ImageReader.newInstance(64, 64, android.graphics.PixelFormat.RGBA_8888, 2)
    mirror(64, 64, reader.surface).release(); reader.close()
    println("PROBE mirroring API accepted")
  }

  private fun encoder(mime: String, w: Int, h: Int, fps: Int): Triple<String, Int, Int> {
    for (c in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
      if (!c.isEncoder || !c.isHardwareAccelerated || c.supportedTypes.none { it.equals(mime, true) }) continue
      val v = c.getCapabilitiesForType(mime).videoCapabilities
      val ew = w / v.widthAlignment * v.widthAlignment
      val eh = h / v.heightAlignment * v.heightAlignment
      if (v.areSizeAndRateSupported(ew, eh, fps.toDouble())) return Triple(c.name, ew, eh)
    }
    error("no hardware $mime encoder reports ${w}x$h at $fps fps")
  }

  private fun record(a: Array<String>) {
    val fps = a[3].toInt(); val mime = a[5]
    val (name, w, h) = encoder(mime, a[1].toInt(), a[2].toInt(), fps)
    val format = MediaFormat.createVideoFormat(mime, w, h).apply {
      setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
      setInteger(MediaFormat.KEY_BIT_RATE, a[4].toInt())
      setInteger(MediaFormat.KEY_FRAME_RATE, fps)
      setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
      setInteger(MediaFormat.KEY_PRIORITY, 0)
      setFloat("max-fps-to-encoder", fps.toFloat())
      setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
    }
    val codec = MediaCodec.createByCodecName(name)
    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    val surface = codec.createInputSurface()
    codec.start()
    val display = mirror(w, h, surface)
    val out = File(a[0]); val part = File(a[0] + ".part.mp4")
    check(out.parentFile!!.isDirectory || out.parentFile!!.mkdirs()) { "cannot create ${out.parent}" }
    val muxer = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    println("ENCODER $name ${w}x$h")

    thread(isDaemon = true) {
      while (true) when (readLine()) {
        "pause" -> paused = true
        "resume" -> paused = false
        "stop", null -> { stop = true; break }
      }
    }

    val info = MediaCodec.BufferInfo()
    var track = -1; var frames = 0; var bytes = 0L; var offset = 0L; var last = -1L; var first = 0L
    var wasPaused = false; var resumeAt = 0L; var eosAt = 0L
    var report = System.nanoTime()
    while (true) {
      val now = System.nanoTime()
      if (stop && eosAt == 0L) { codec.signalEndOfInputStream(); eosAt = now }
      if (eosAt != 0L && now - eosAt > 3_000_000_000) break
      if (paused != wasPaused) {
        wasPaused = paused
        if (!paused) {
          resumeAt = now / 1000
          codec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
        }
        println(if (paused) "STATE paused" else "STATE recording")
      }
      val i = codec.dequeueOutputBuffer(info, 10_000)
      if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.outputFormat); muxer.start() }
      if (i >= 0) {
        val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
        val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
        if (!config && info.size > 0 && track >= 0 && !paused) {
          // After a pause, restart on a fresh keyframe and close the time gap.
          if (resumeAt != 0L && key && info.presentationTimeUs >= resumeAt) {
            if (last >= 0) offset = info.presentationTimeUs - last - 1_000_000L / fps
            resumeAt = 0
          }
          val t = info.presentationTimeUs - offset
          if (resumeAt == 0L && t > last) {
            info.presentationTimeUs = t
            muxer.writeSampleData(track, codec.getOutputBuffer(i)!!, info)
            if (frames == 0) first = t
            last = t; frames++; bytes += info.size
          }
        }
        codec.releaseOutputBuffer(i, false)
        if (end) break
      }
      if (now - report > 1_000_000_000) {
        report = now
        val s = (last - first) / 1e6
        if (s > 0) println("STAT %.1fs · %.1f fps · %.1f Mbps".format(s, (frames - 1) / s, bytes * 8 / s / 1e6))
        if (out.parentFile!!.usableSpace < 300_000_000) { println("WARN storage low, stopping"); stop = true }
      }
    }
    display.release()
    check(frames > 0) { part.delete(); "no frames captured" }
    muxer.stop(); muxer.release()
    check(part.renameTo(out)) { "saved as ${part.path}, rename failed" }
    println("DONE ${out.path}")
    codec.stop(); codec.release(); surface.release()
  }
}
