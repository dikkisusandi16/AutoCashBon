package com.diksus.autocashbon
import android.content.Context
data class Row(val bon: String, val tot: Long, val tun: Long)
object Bridge {
  @Volatile var connected = false
  @Volatile var running = false
  val queue = ArrayDeque<String>()
  val results = ArrayList<Row>()
  val failed = ArrayList<String>()
  @Volatile var status = "Siap"
  @Volatile var current: String? = null
  var step = 0
  var at = 0L
  @Volatile var aiBusy = false
  @Volatile var aiTried = false
  @Volatile var aiFail = false
  @Volatile var aiTot = -1L
  @Volatile var aiTun = -1L

  fun add(c: Context, r: Row) { results.removeAll { it.bon == r.bon }; results.add(r); save(c) }
  fun save(c: Context) {
    val s = results.joinToString("\n") { it.bon + "|" + it.tot + "|" + it.tun }
    c.getSharedPreferences("cash", 0).edit().putString("rows", s).apply()
  }
  fun load(c: Context) {
    if (results.isNotEmpty()) return
    val s = c.getSharedPreferences("cash", 0).getString("rows", "") ?: ""
    for (line in s.lines()) {
      val p = line.split("|")
      if (p.size == 3) {
        val a = p[1].toLongOrNull(); val b = p[2].toLongOrNull()
        if (a != null && b != null) results.add(Row(p[0], a, b))
      }
    }
  }
  fun clear(c: Context) { results.clear(); failed.clear(); save(c) }
  fun key(c: Context): String = c.getSharedPreferences("cash", 0).getString("key", "") ?: ""
  fun model(c: Context): String = c.getSharedPreferences("cash", 0).getString("model", "gemini-flash-latest") ?: "gemini-flash-latest"
  fun saveKey(c: Context, k: String, m: String) {
    c.getSharedPreferences("cash", 0).edit().putString("key", k.trim()).putString("model", m.trim()).apply()
  }
}
