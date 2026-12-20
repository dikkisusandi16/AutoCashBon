package com.diksus.autocashbon
data class Row(val bon: String, val tot: Long, val tun: Long)
object Bridge {
  @Volatile var connected = false
  @Volatile var running = false
  val queue = ArrayDeque<String>()
  val results = ArrayList<Row>()
  val failed = ArrayList<String>()
  @Volatile var status = "Siap"
  var current: String? = null
  var step = 0
  var at = 0L
}
