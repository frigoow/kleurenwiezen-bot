package com.cardtable.kw

import com.cardtable.kw.jvm.JniKwEngine
import com.cardtable.kw.jvm.KwNative
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KwEngineTest {
    private fun loadEngine(): JniKwEngine {
        val resDir = File(System.getProperty("kw.resources") ?: error("missing kw.resources"))
        val lib = File(resDir, "native/" + System.mapLibraryName("kw_mobile"))
        KwNative.load = { System.load(lib.absolutePath) }
        return JniKwEngine(File(resDir, "models").path)
    }

    @Test
    fun fullDealHintsAndSaveReloadThroughJni() {
        val engine = loadEngine()
        val game = engine.newGame(seed = 1234L, numDeals = 4)
        game.use { g ->
            var steps = 0
            while (steps < 200) {
                val v = parseKwView(g.viewJson(0))
                if (v.phase == KwPhase.FINISHED) break
                val tm = v.toMove
                val act = if (steps == 0 || steps == 8) {
                    val h = g.hint(tm, level = 1, seed = 99L + steps)
                    assertNotNull(h)
                    assertTrue(h.values.isNotEmpty())
                    h.pick
                } else {
                    g.botAction(tm, level = 0, seed = 99L + steps)
                }
                assertTrue(g.apply(tm, act), "apply failed at step $steps")
                steps++
            }
            val vEnd = parseKwView(g.viewJson(0))
            assertEquals(KwPhase.FINISHED, vEnd.phase)
            assertEquals(0, vEnd.dealScores.sum())

            val saved = g.save()
            val reloaded = assertNotNull(engine.load(saved))
            reloaded.use { g2 ->
                assertEquals(g.viewJson(0), g2.viewJson(0))
                assertTrue(g.nextDeal())
                assertTrue(g2.nextDeal())
                assertEquals(g.viewJson(0), g2.viewJson(0))
            }
        }
    }
}
