package com.diksus.autocashbon
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AutoService : AccessibilityService() {
  private val h = Handler(Looper.getMainLooper())
  private val loop = object : Runnable {
    override fun run() {
      try { tick() } catch (e: Exception) { Bridge.status = "Error: " + e.message }
      h.postDelayed(this, 150)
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
      }
      1 -> {
        val lbl = nodes.indexOfFirst { tx(it).equals("Nomor Bon", true) }
        val btn = nodes.firstOrNull { tx(it).equals("Tampilkan Struk", true) }
        if (lbl < 0 || btn == null) { Bridge.status = "Buka layar Cetak Ulang Struk Kasir dulu"; return }
        val et = nodes.drop(lbl + 1).firstOrNull { it.isEditable } ?: nodes.lastOrNull { it.isEditable } ?: return
        val b = Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, Bridge.current)
        et.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
        Bridge.step = 2; Bridge.at = now
      }
      2 -> {
        if (now - Bridge.at < 150) return
        val btn = nodes.firstOrNull { tx(it).equals("Tampilkan Struk", true) }
        if (click(btn)) { Bridge.step = 3; Bridge.at = now }
      }
      3 -> {
        val j = nodes.joinToString("\n") { tx(it) }
        val tot = Regex("Total Belanja\\s*([\\d.,]+)").find(j)?.groupValues?.get(1)?.let { num(it) }
        val tun = Regex("Tunai\\s*([\\d.,]+)").find(j)?.groupValues?.get(1)?.let { num(it) }
        if (tot != null && tun != null) {
          Bridge.results.add(Row(Bridge.current ?: "", tot, tun))
          click(nodes.firstOrNull { tx(it).equals("Tutup", true) })
          Bridge.step = 4; Bridge.at = now
        } else if (now - Bridge.at > 4000) {
          Bridge.failed.add(Bridge.current ?: "")
          click(nodes.firstOrNull { tx(it).equals("Tutup", true) })
          Bridge.step = 4; Bridge.at = now
        }
      }
      4 -> {
        val gone = nodes.none { tx(it).contains("Total Belanja") }
        if (gone) Bridge.step = 0
        else if (now - Bridge.at > 500) {
          click(nodes.firstOrNull { tx(it).equals("Tutup", true) })
          Bridge.at = now
        }
      }
    }
  }
}
