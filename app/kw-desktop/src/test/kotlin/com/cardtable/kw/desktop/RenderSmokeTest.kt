package com.cardtable.kw.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.cardtable.kw.FLEMISH_BOT_NAMES
import com.cardtable.kw.KW_ACT_PASS
import com.cardtable.kw.KwController
import com.cardtable.kw.KwPhase
import com.cardtable.kw.KwPlatform
import com.cardtable.kw.KwRoot
import com.cardtable.kw.jvm.JniKwEngine
import com.cardtable.kw.jvm.KwNative
import com.cardtable.platform.AppConfig
import com.cardtable.platform.jvm.FileStorage
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Files
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Renders Lobby, Auction, and Play offscreen on the Swing EDT via Skia. */
@OptIn(ExperimentalComposeUiApi::class)
class RenderSmokeTest {
    private fun <T> edt(block: () -> T): T {
        var r: T? = null
        SwingUtilities.invokeAndWait { r = block() }
        @Suppress("UNCHECKED_CAST")
        return r as T
    }

    @Test
    fun renderLobbyAndGameTableOffscreen() {
        val resDir = File(System.getProperty("compose.application.resources.dir") ?: error("missing resources dir"))
        val lib = File(resDir, "native/" + System.mapLibraryName("kw_mobile"))
        KwNative.load = { System.load(lib.absolutePath) }
        AppConfig.botNames = FLEMISH_BOT_NAMES

        val tmpDir = Files.createTempDirectory("kw-test-store").toFile()
        val outDir = System.getProperty("kw.screenshots")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }
        val w = System.getProperty("kw.width")?.toIntOrNull() ?: 460
        val h = System.getProperty("kw.height")?.toIntOrNull() ?: 900

        val platform = KwPlatform(
            engine = JniKwEngine(File(resDir, "models").path),
            storage = FileStorage(tmpDir),
            epochMillis = { 1_700_000_000_000L },
            systemLanguage = "nl",
        )

        var controller: KwController? = null
        val scene = edt {
            ImageComposeScene(width = w * 2, height = h * 2, density = Density(2f)) {
                KwRoot(platform, onController = { controller = it })
            }
        }
        fun frame() = edt { scene.render(System.nanoTime()) }
        fun shot(name: String) {
            val img = frame()
            assertNotNull(img)
            assertTrue(img.width == w * 2 && img.height == h * 2)
            outDir?.let { dir ->
                File(dir, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            }
        }
        fun waitUntil(limitMs: Long = 10_000, cond: (KwController) -> Boolean): Boolean {
            val start = System.currentTimeMillis()
            while (System.currentTimeMillis() - start < limitMs) {
                frame()
                if (edt { cond(controller!!) }) return true
                Thread.sleep(30)
            }
            return false
        }

        try {
            frame()
            shot("01_lobby")

            edt {
                val c = controller!!
                c.setAnimationsEnabled(false)
                c.setBotLevel(0)
                c.start(numDeals = 12)
            }
            assertTrue(waitUntil { it.asking != null && it.legal.isNotEmpty() }, "never reached human turn")
            shot("02_auction")

            // Step through auction until Play or Finished
            var guard = 0
            while (guard++ < 30) {
                val done = edt {
                    val c = controller!!
                    val v = c.view
                    when {
                        v == null -> false
                        v.phase == KwPhase.PLAY && c.asking == KwPhase.PLAY -> true
                        v.phase == KwPhase.FINISHED -> { c.nextDeal(); false }
                        c.asking == KwPhase.AUCTION || c.asking == KwPhase.TROEL_CHOICE -> {
                            val act = c.legal.firstOrNull { it != KW_ACT_PASS } ?: c.legal.first()
                            c.humanAct(act)
                            false
                        }
                        c.asking == KwPhase.DISCARD -> {
                            c.humanAct(c.legal.first())
                            false
                        }
                        else -> false
                    }
                }
                if (done) break
                waitUntil(2_000) { it.asking != null || it.dealOver }
            }
            frame()
            shot("03_play")
        } finally {
            edt { scene.close() }
            tmpDir.deleteRecursively()
        }
    }
}
