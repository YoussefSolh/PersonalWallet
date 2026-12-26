package com.youssefsolh.personalwallet
object Diag {
    private val lines = java.util.concurrent.ConcurrentLinkedQueue<String>()
    @Volatile var wallet: (() -> String)? = null
    @Volatile var tour: (() -> String)? = null
    fun log(text: String) { lines += "${System.nanoTime() / 1_000_000} ${Thread.currentThread().name.take(14)} $text" }
    fun clear() { lines.clear(); wallet = null; tour = null }
    fun all() = lines.toList().takeLast(120).joinToString("\n")
}
