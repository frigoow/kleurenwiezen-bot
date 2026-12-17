package com.cardtable.kw.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.cardtable.kw.FLEMISH_BOT_NAMES
import com.cardtable.kw.KW_ACT_PASS
import com.cardtable.kw.KwContract
import com.cardtable.kw.KwContractKind
import com.cardtable.kw.KwController
import com.cardtable.kw.KwDealRecord
import com.cardtable.kw.KwPhase
import com.cardtable.kw.KwPlatform
import com.cardtable.kw.KwRecentDealsStore
import com.cardtable.kw.KwRoot
import com.cardtable.kw.KwTutorialController
import com.cardtable.kw.KwTutorialScreen
import com.cardtable.kw.KwView
import com.cardtable.kw.KW_ROLE_DECLARER
import com.cardtable.kw.KW_ROLE_DEFENDER
import com.cardtable.kw.KW_ROLE_PARTNER
import com.cardtable.kw.recordKwDealStats
import com.cardtable.kw.jvm.JniKwEngine
import com.cardtable.kw.jvm.KwNative
import com.cardtable.platform.AppConfig
import com.cardtable.platform.Lang
import com.cardtable.platform.LocalAppTheme
import com.cardtable.platform.LocalDeck
import com.cardtable.platform.StatsStore
import com.cardtable.platform.jvm.FileStorage
import com.cardtable.platform.tableBackdrop
import com.cardtable.platform.themeById
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Files
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Renders Lobby, Auction, Play, Score Sheet Overlay, Rules, Tutorial, and Stats offscreen on the Swing EDT via Skia. */
@OptIn(ExperimentalComposeUiApi::class)
class RenderSmokeTest {
    private fun <T> edt(block: () -> T): T {
        var r: T? = null
        SwingUtilities.invokeAndWait { r = block() }
        @Suppress("UNCHECKED_CAST")
        return r as T
    }

    private fun initNative(): File {
        val resDir = File(System.getProperty("compose.application.resources.dir") ?: error("missing resources dir"))
        val lib = File(resDir, "native/" + System.mapLibraryName("kw_mobile"))
        KwNative.load = { System.load(lib.absolutePath) }
        AppConfig.botNames = FLEMISH_BOT_NAMES
        return resDir
    }

    @Test
    fun renderLobbyGameAndScoreSheetOffscreen() {
        val resDir = initNative()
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
        fun waitUntil(limitMs: Long = 12_000, cond: (KwController) -> Boolean): Boolean {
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

            // Step through auction until Play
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
                waitUntil(3_000) { it.asking != null || it.dealOver }
            }
            frame()
            shot("03_play")
        } finally {
            edt { scene.close() }
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun renderScoreSheetRulesTutorialAndStatsOffscreen() {
        val resDir = initNative()
        val tmpDir = Files.createTempDirectory("kw-test-screens").toFile()
        val outDir = System.getProperty("kw.screenshots")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }
        val w = System.getProperty("kw.width")?.toIntOrNull() ?: 460
        val h = System.getProperty("kw.height")?.toIntOrNull() ?: 900

        // Seed realistic stats for the Stats screen screenshot
        val storage = FileStorage(tmpDir)
        val statsStore = StatsStore(storage, "p1") { 1_700_000_000_000L }
        val recent = KwRecentDealsStore(storage, "p1")
        val sampleDeals = listOf(
            Triple(KwContract(KwContractKind.ACCEPT, 8, 3, 0, 2, 0, ""), listOf(5, 2, 4, 2), listOf(11, -11, 11, -11)),
            Triple(KwContract(KwContractKind.SOLO, 6, 0, 1, -1, 0, ""), listOf(3, 5, 3, 2), listOf(5, -15, 5, 5)),
            Triple(KwContract(KwContractKind.SMALL_MISERIE, 0, 4, 0, -1, 0b0001, ""), listOf(0, 4, 4, 4), listOf(18, -6, -6, -6)),
            Triple(KwContract(KwContractKind.TROEL, 8, 2, 2, 0, 0, ""), listOf(4, 3, 5, 1), listOf(16, -16, 16, -16)),
            Triple(KwContract(KwContractKind.ABONDANCE, 9, 1, 3, -1, 0, ""), listOf(2, 1, 1, 9), listOf(-10, -10, -10, 30)),
            Triple(KwContract(KwContractKind.PICCOLO, 1, 4, 0, -1, 0b0001, ""), listOf(1, 4, 4, 4), listOf(24, -8, -8, -8)),
        )
        var running = listOf(0, 0, 0, 0)
        sampleDeals.forEachIndexed { idx, (ct, trk, sc) ->
            running = running.zip(sc) { a, b -> a + b }
            val v = KwView(
                seat = 0, dealer = idx % 4, dealIndex = idx, dealsPlayed = idx + 1, targetDeals = 12,
                sessionFinished = false, phase = KwPhase.FINISHED, toMove = 0, ownHand = 0L, ownDiscard = -1,
                hasTroel = ct.kind == KwContractKind.TROEL, troelRoyal = false, troelCaller = ct.declarer,
                troelPartner = ct.partner, troelCalledCard = -1, contract = ct, openMiserieVisible = false,
                visibleHands = listOf(0, 0, 0, 0), handSize = listOf(0, 0, 0, 0), tricksWon = trk,
                dealScores = sc, totalScores = running, trickCards = listOf(-1, -1, -1, -1),
                trickSeats = listOf(-1, -1, -1, -1), trickIdx = 13, trickLen = 0,
                highestKind = ct.kind, highestLevel = ct.level, highestSuit = ct.suit,
                bidHistory = emptyList(), playHistory = emptyList(), legal = emptyList(),
            )
            statsStore.update { recordKwDealStats(it, v, idx % 3) }
            recent.append(
                KwDealRecord(
                    kindId = ct.kind.id, level = ct.level, suit = ct.suit,
                    role = when { ct.declarer == 0 -> KW_ROLE_DECLARER; ct.partner == 0 -> KW_ROLE_PARTNER; else -> KW_ROLE_DEFENDER },
                    myTricks = trk[0], teamTricks = trk[0], myScore = sc[0], botLevel = idx % 3, multiCount = 1,
                    epochSec = 1_700_000_000L + idx * 60L,
                ),
            )
        }

        val platform = KwPlatform(
            engine = JniKwEngine(File(resDir, "models").path),
            storage = storage,
            epochMillis = { 1_700_000_000_000L },
            systemLanguage = "nl",
        )

        fun renderSnapshot(name: String, overlay: String?, scoreSheet: Boolean, english: Boolean = false) {
            var ctrl: KwController? = null
            val sc = edt {
                ImageComposeScene(width = w * 2, height = h * 2, density = Density(2f)) {
                    KwRoot(
                        platform = platform,
                        onController = { ctrl = it },
                        initialOverlay = overlay,
                        initialScoreSheet = scoreSheet,
                    )
                }
            }
            try {
                if (english) edt { ctrl?.setEnglishLanguage(true) }
                val img = edt { sc.render(System.nanoTime()) }
                assertNotNull(img)
                outDir?.let { dir ->
                    File(dir, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                }
            } finally {
                edt { sc.close() }
            }
        }

        try {
            // 04: Score Sheet Overlay (Dutch)
            renderSnapshot("04_scoresheet", overlay = null, scoreSheet = true, english = false)
            // 05: Rules screen (Dutch)
            renderSnapshot("05_rules", overlay = "rules", scoreSheet = false, english = false)
            // 06: Interactive Tutorial screen on Chapter 5 (Small Misère card discard!) in Dutch
            val tut = KwTutorialController().apply { jumpToChapter(4) }
            val tutScene = edt {
                Lang.code = "nl"
                ImageComposeScene(width = w * 2, height = h * 2, density = Density(2f)) {
                    MaterialTheme {
                        CompositionLocalProvider(
                            LocalAppTheme provides themeById("cafe"),
                            LocalDeck provides com.cardtable.kw.KwDeck,
                        ) {
                            Box(Modifier.fillMaxSize().tableBackdrop()) {
                                KwTutorialScreen(
                                    fourColor = true,
                                    english = false,
                                    onToggleLanguage = {},
                                    onOpenScoreSheet = {},
                                    onStartGame = {},
                                    onBack = {},
                                    tutorial = tut,
                                )
                            }
                        }
                    }
                }
            }
            try {
                val img = edt { tutScene.render(System.nanoTime()) }
                assertNotNull(img)
                outDir?.let { dir ->
                    File(dir, "06_tutorial.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                }
            } finally {
                edt { tutScene.close() }
            }
            // 07: Extensive Stats screen (English, verifying full bilingual switch too!)
            renderSnapshot("07_stats_en", overlay = "stats", scoreSheet = false, english = true)
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
