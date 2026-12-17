package com.cardtable.kw.jvm

import com.cardtable.kw.KwEngine
import com.cardtable.kw.KwGame
import com.cardtable.kw.KwHint

/** JNI binding to app/cpp/jni_kw.cpp (kw_mobile). */
object KwNative {
    @Volatile var load: () -> Unit = { System.loadLibrary("kw_mobile") }
    private val loaded by lazy { load(); true }
    fun ensureLoaded() { check(loaded) }

    @JvmStatic external fun lastError(): String
    @JvmStatic external fun modelsLoad(dir: String): Int
    @JvmStatic external fun modelsInfo(): String
    @JvmStatic external fun create(seed: Long, numDeals: Int): Long
    @JvmStatic external fun copy(handle: Long): Long
    @JvmStatic external fun free(handle: Long)
    @JvmStatic external fun nextDeal(handle: Long): Int
    @JvmStatic external fun view(handle: Long, seat: Int): String?
    @JvmStatic external fun hand(handle: Long, seat: Int): Long
    @JvmStatic external fun apply(handle: Long, seat: Int, action: Int): Int
    @JvmStatic external fun botAction(handle: Long, seat: Int, level: Int, seed: Long): Int
    @JvmStatic external fun hint(handle: Long, seat: Int, level: Int, seed: Long): DoubleArray?
    @JvmStatic external fun save(handle: Long): String?
    @JvmStatic external fun load(text: String): Long
}

class JniKwEngine(modelDir: String?, log: (String) -> Unit = {}) : KwEngine {
    init {
        KwNative.ensureLoaded()
        if (modelDir != null) {
            val n = KwNative.modelsLoad(modelDir)
            log("kw models: $n loaded (${KwNative.modelsInfo()})")
        }
    }

    override fun modelsSummary(): String = KwNative.modelsInfo()

    override fun newGame(seed: Long, numDeals: Int): KwGame {
        val h = KwNative.create(seed, numDeals)
        check(h != 0L) { "new game: ${KwNative.lastError()}" }
        return JniKwGame(h)
    }

    override fun load(text: String): KwGame? = KwNative.load(text).takeIf { it != 0L }?.let(::JniKwGame)
}

class JniKwGame(private var handle: Long) : KwGame {
    private fun h(): Long { check(handle != 0L) { "game closed" }; return handle }

    override fun viewJson(seat: Int): String = KwNative.view(h(), seat) ?: error("view: ${KwNative.lastError()}")
    override fun apply(seat: Int, action: Int): Boolean = KwNative.apply(h(), seat, action) >= 0
    override fun nextDeal(): Boolean = KwNative.nextDeal(h()) >= 0
    override fun copy(): KwGame = JniKwGame(KwNative.copy(h()).also { check(it != 0L) { "copy failed" } })
    override fun botAction(seat: Int, level: Int, seed: Long): Int =
        KwNative.botAction(h(), seat, level, seed).also { check(it >= 0) { "bot: ${KwNative.lastError()}" } }

    override fun hint(seat: Int, level: Int, seed: Long): KwHint? {
        val raw = KwNative.hint(h(), seat, level, seed) ?: return null
        if (raw.isEmpty()) return null
        val n = (raw.size - 1) / 2
        val values = (0 until n).associate { raw[2 * it].toInt() to raw[2 * it + 1] }
        return KwHint(values, raw.last().toInt())
    }

    override fun hand(seat: Int): Long = KwNative.hand(h(), seat)
    override fun save(): String = KwNative.save(h()) ?: error("save: ${KwNative.lastError()}")

    override fun close() {
        if (handle != 0L) { KwNative.free(handle); handle = 0L }
    }
}
