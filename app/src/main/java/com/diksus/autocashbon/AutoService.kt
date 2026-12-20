package com.diksus.autocashbon
import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class AutoService : AccessibilityService() {
  private val h = Handler(Looper.getMainLooper())
  private val loop = object : Runnable {
    override fun run() {
      try { tick() } catch (e: Exception) { Bridge.status = "Error: " + e.message }
      h.postDelayed(this, 60)
    }
  }
  override fun onServiceConnected() { Bridge.connected = true; h.post(loop) }
  override fun onUnbind(i: Intent?): Boolean { Bridge.connected = false; h.removeCallbacks(loop); return super.onUnbind(i) }
  override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
  override fun onInterrupt() {}

  private fun flat(n: AccessibilityNodeInfo, out: ArrayList<AccessibilityNodeInfo>) {
    out.add(n)
    for (i in 0 until n.childCount) n.getChild(i)?.let { flat(it, out) }
  }
  private fun tx(n: AccessibilityNodeInfo): String = (n.text ?: n.contentDescription)?.toString()?.trim() ?: ""
  private fun click(n: AccessibilityNodeInfo?): Boolean {
    var x = n
    while (x != null) { if (x.isClickable && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true; x = x.parent }
    return false
  }
  private fun num(s: String) = s.replace(".", "").replace(",", "").toLongOrNull()

  private fun done(tot: Long, tun: Long, nodes: ArrayList<AccessibilityNodeInfo>, now: Long) {
    Bridge.add(this, Row(Bridge.current ?: "", tot, tun))
    click(nodes.firstOrNull { tx(it).equals("Tutup", true) })
    Bridge.step = 4; Bridge.at = now
  }
  private fun fail(nodes: ArrayList<AccessibilityNodeInfo>, now: Long) {
    Bridge.failed.add(Bridge.current ?: "")
    click(nodes.firstOrNull { tx(it).equals("Tutup", true) })
    Bridge.step = 4; Bridge.at = now
  }

  private fun shot() {
    if (Build.VERSION.SDK_INT < 30) { Bridge.aiFail = true; Bridge.aiBusy = false; Bridge.status = "AI butuh Android 11+"; return }
    val bon = Bridge.current
    takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
      override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
        val hb = r.hardwareBuffer
        val bmp = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)
        val soft = bmp?.copy(Bitmap.Config.ARGB_8888, false)
        hb.close()
        if (soft == null) { Bridge.aiFail = true; Bridge.aiBusy = false; return }
        thread { gemini(soft, bon) }
      }
      override fun onFailure(code: Int) { Bridge.aiFail = true; Bridge.aiBusy = false; Bridge.status = "Screenshot gagal: " + code }
    })
  }

  private fun gemini(bmp: Bitmap, bon: String?) {
    try {
      val w = 900
      val sc = Bitmap.createScaledBitmap(bmp, w, bmp.height * w / bmp.width, true)
      val bo = ByteArrayOutputStream(); sc.compress(Bitmap.CompressFormat.JPEG, 70, bo)
      val b64 = Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP)
      val prompt = "Ini struk kasir. Ambil angka Total Belanja dan Tunai. Jawab hanya JSON {\"total\":angka,\"tunai\":angka} tanpa titik atau koma ribuan."
      val parts = JSONArray().put(JSONObject().put("text", prompt))
        .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
      val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
        .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
      val u = URL("https://generativelanguage.googleapis.com/v1beta/models/" + Bridge.model(this) + ":generateContent?key=" + Bridge.key(this))
      val c = u.openConnection() as HttpURLConnection
      c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10000; c.readTimeout = 20000
      c.setRequestProperty("Content-Type", "application/json")
      c.outputStream.use { it.write(body.toString().toByteArray()) }
      val code = c.responseCode
      val resp = (if (code < 400) c.inputStream else c.errorStream).bufferedReader().readText()
      if (code >= 400) { Bridge.status = "AI error " + code + ": " + resp.take(120); Bridge.aiFail = true; return }
      val t = JSONObject(resp).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
      val j = JSONObject(t.trim())
      if (Bridge.current == bon) { Bridge.aiTun = j.getLong("tunai"); Bridge.aiTot = j.getLong("total") }
    } catch (e: Exception) {
      Bridge.status = "AI error: " + e.message; Bridge.aiFail = true
    } finally { Bridge.aiBusy = false }
  }

  private fun tick() {
    if (!Bridge.running) return
    val root = rootInActiveWindow ?: return
    val nodes = ArrayList<AccessibilityNodeInfo>(); flat(root, nodes)
    val now = System.currentTimeMillis()
    when (Bridge.step) {
      0 -> {
        val nx = Bridge.queue.removeFirstOrNull()
        if (nx == null) { Bridge.running = false; Bridge.status = "Selesai"; return }
        Bridge.current = nx; Bridge.step = 1; Bridge.status = "Proses " + nx
        Bridge.aiTot = -1; Bridge.aiTun = -1; Bridge.aiFail = false; Bridge.aiBusy = false; Bridge.aiTried = false
      }
      1 -> {
        val lbl = nodes.indexOfFirst { tx(it).equals("Nomor Bon", true) }
        val btn = nodes.firstOrNull { tx(it).equals("Tampilkan Struk", true) }
        if (lbl < 0 || btn == null) { Bridge.status = "Buka layar Cetak Ulang Struk Kasir dulu"; return }
        val et = nodes.drop(lbl + 1).firstOrNull { it.isEditable } ?: nodes.lastOrNull { it.isEditable } ?: run { Bridge.status = "Kolom Nomor Bon tidak ketemu"; return }
        val b = Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, Bridge.current)
        et.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
        Bridge.step = 2; Bridge.at = now
      }
      2 -> {
        if (now - Bridge.at < 80) return
        val btn = nodes.firstOrNull { tx(it).equals("Tampilkan Struk", true) }
        if (click(btn)) { Bridge.step = 3; Bridge.at = now }
      }
      3 -> {
        val j = nodes.joinToString("\n") { tx(it) }
        val tot = Regex("Total Belanja\\s*([\\d.,]+)").find(j)?.groupValues?.get(1)?.let { num(it) }
        val tun = Regex("Tunai\\s*([\\d.,]+)").find(j)?.groupValues?.get(1)?.let { num(it) }
        val hasKey = Bridge.key(this).isNotEmpty()
        if (tot != null && tun != null) done(tot, tun, nodes, now)
        else if (Bridge.aiTot >= 0 && Bridge.aiTun >= 0) done(Bridge.aiTot, Bridge.aiTun, nodes, now)
        else if (Bridge.aiFail) fail(nodes, now)
        else if (hasKey && !Bridge.aiTried && now - Bridge.at > 700) {
          Bridge.aiTried = true; Bridge.aiBusy = true; Bridge.status = "Baca pakai AI: " + Bridge.current; shot()
        }
        else if (now - Bridge.at > (if (hasKey) 20000 else 4000)) {
          if (!hasKey) Bridge.status = "Struk bukan teks. Isi API key AI dulu."
          fail(nodes, now)
        }
      }
      4 -> {
        val gone = nodes.none { tx(it).contains("Total Belanja") }
        if (gone) Bridge.step = 0
        else if (now - Bridge.at > 300) {
          click(nodes.firstOrNull { tx(it).equals("Tutup", true) })
          Bridge.at = now
        }
      }
    }
  }
}
