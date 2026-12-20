package com.diksus.autocashbon
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
  private val h = Handler(Looper.getMainLooper())
  private lateinit var list: EditText
  private lateinit var out: TextView
  private lateinit var modal: EditText
  private lateinit var fisik: EditText
  private lateinit var hasil: TextView
  private fun rp(n: Long) = "Rp" + java.text.NumberFormat.getInstance(java.util.Locale("id", "ID")).format(n)

  override fun onCreate(s: Bundle?) {
    super.onCreate(s)
    val d = resources.displayMetrics.density
    val ll = LinearLayout(this); ll.orientation = LinearLayout.VERTICAL
    ll.setPadding((16 * d).toInt(), (24 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
    fun tv(t: String, sz: Float = 14f) = TextView(this).apply { text = t; textSize = sz }
    ll.addView(tv("Auto Cash Bon", 22f))
    ll.addView(tv("Tempel daftar nomor bon, satu per baris:"))
    list = EditText(this); list.minLines = 5; list.gravity = android.view.Gravity.TOP
    list.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
    ll.addView(list)
    val go = Button(this); go.text = "MULAI AUTO PILOT"
    go.setOnClickListener {
      if (!Bridge.connected) {
        Toast.makeText(this, "Aktifkan Auto Cash Bon di Aksesibilitas dulu", Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return@setOnClickListener
      }
      val bons = list.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
      if (bons.isEmpty()) return@setOnClickListener
      Bridge.queue.clear(); Bridge.queue.addAll(bons); Bridge.results.clear(); Bridge.failed.clear()
      Bridge.step = 0; Bridge.running = true; Bridge.status = "Buka layar Cetak Ulang Struk Kasir"
      Toast.makeText(this, "Sekarang buka layar Cetak Ulang Struk Kasir", Toast.LENGTH_LONG).show()
      moveTaskToBack(true)
    }
    ll.addView(go)
    val stop = Button(this); stop.text = "STOP"
    stop.setOnClickListener { Bridge.running = false; Bridge.status = "Dihentikan" }
    ll.addView(stop)
    out = tv(""); ll.addView(out)
    ll.addView(tv("Modal awal laci (opsional):"))
    modal = EditText(this); modal.inputType = InputType.TYPE_CLASS_NUMBER; ll.addView(modal)
    ll.addView(tv("Uang fisik di laci:"))
    fisik = EditText(this); fisik.inputType = InputType.TYPE_CLASS_NUMBER; ll.addView(fisik)
    hasil = tv("", 18f); ll.addView(hasil)
    val sv = ScrollView(this); sv.addView(ll, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    setContentView(sv)
    refresh()
  }
  private fun refresh() {
    val sb = StringBuilder()
    sb.append("Status: ").append(Bridge.status).append("\nSisa antrean: ").append(Bridge.queue.size).append("\n\n")
    var sum = 0L
    for (r in Bridge.results.toList()) { sum += r.tot; sb.append(r.bon).append("  ").append(rp(r.tot)).append("  (tunai ").append(rp(r.tun)).append(")\n") }
    if (Bridge.failed.isNotEmpty()) sb.append("\nGagal dibaca: ").append(Bridge.failed.joinToString(", ")).append("\n")
    sb.append("\nTotal cash seharusnya dari bon: ").append(rp(sum))
    out.text = sb.toString()
    val f = fisik.text.toString().toLongOrNull()
    if (f != null) {
      val diff = f - (sum + (modal.text.toString().toLongOrNull() ?: 0L))
      hasil.text = if (diff > 0) "PLUS " + rp(diff) else if (diff < 0) "MINUS " + rp(-diff) else "PAS"
    } else hasil.text = ""
    h.postDelayed({ refresh() }, 1000)
  }
  override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
