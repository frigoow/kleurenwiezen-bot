package com.cardtable.kw

import com.cardtable.platform.Counters
import com.cardtable.platform.Lang
import com.cardtable.platform.StatsStore
import com.cardtable.platform.jvm.FileStorage
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class KwTutorialAndStatsTest {
    @Test
    fun tutorialWalkthroughEveryChapterBilingual() {
        val tut = KwTutorialController()
        assertEquals(7, KW_TUTORIAL_CHAPTERS.size)
        assertEquals(14, tut.totalSteps)

        var visited = 0
        while (!tut.completed) {
            visited++
            val step = tut.step
            // Check bilingual content on every step
            assertTrue(step.titleEn.isNotBlank() && step.titleNl.isNotBlank())
            assertTrue(step.bodyEn.isNotBlank() && step.bodyNl.isNotBlank())
            assertNotEquals(step.bodyEn, step.bodyNl, "Expected distinct NL/EN body for ${step.id}")

            when (val k = step.kind) {
                is TutStepKind.Info -> {
                    assertTrue(tut.canAdvance)
                }
                is TutStepKind.Quiz -> {
                    assertFalse(tut.canAdvance)
                    val wrong = k.options.first { !it.correct }
                    tut.selectOption(wrong)
                    assertFalse(tut.solved)
                    assertFalse(tut.feedbackPositive)
                    Lang.code = "nl"; val fbNl = tut.feedbackText()
                    Lang.code = "en"; val fbEn = tut.feedbackText()
                    assertTrue(!fbNl.isNullOrBlank() && !fbEn.isNullOrBlank())

                    val right = k.options.first { it.correct }
                    tut.selectOption(right)
                    assertTrue(tut.solved)
                    assertTrue(tut.feedbackPositive)
                    assertTrue(tut.canAdvance)
                }
                is TutStepKind.CardTap -> {
                    assertFalse(tut.canAdvance)
                    val wrongCard = k.legal.first { it !in k.acceptedCards }
                    tut.tapCard(wrongCard)
                    assertFalse(tut.solved)
                    assertFalse(tut.feedbackPositive)

                    val rightCard = k.acceptedCards.first()
                    tut.tapCard(rightCard)
                    assertTrue(tut.solved)
                    assertTrue(tut.feedbackPositive)
                    assertTrue(tut.canAdvance)
                }
            }
            tut.next()
        }
        assertEquals(14, visited)
        assertTrue(tut.completed)
    }

    @Test
    fun ladderHasAll20PagatRungs() {
        assertEquals(20, KW_LADDER.size)
        KW_LADDER.forEachIndexed { idx, rung ->
            assertEquals(idx + 1, rung.rankIndex)
            assertTrue(rung.nameEn.isNotBlank() && rung.nameNl.isNotBlank())
            assertTrue(rung.base > 0)
        }
    }

    @Test
    fun extensiveStatsAndRecentDealsRoundTrip() {
        val dir = Files.createTempDirectory("kw-stats-test").toFile()
        try {
            val storage = FileStorage(dir)
            val statsStore = StatsStore(storage, "p1") { 1_700_000_000_000L }
            val recent = KwRecentDealsStore(storage, "p1")

            fun mkView(
                kind: KwContractKind,
                level: Int,
                suit: Int,
                declarer: Int,
                partner: Int,
                multiMask: Int,
                tricks: List<Int>,
                scores: List<Int>,
                totals: List<Int>,
                troelRoyal: Boolean = false,
                sessionFinished: Boolean = false,
                targetDeals: Int = 12,
            ) = KwView(
                seat = 0, dealer = 0, dealIndex = 1, dealsPlayed = 1, targetDeals = targetDeals,
                sessionFinished = sessionFinished, phase = KwPhase.FINISHED, toMove = 0,
                ownHand = 0L, ownDiscard = -1, hasTroel = kind == KwContractKind.TROEL, troelRoyal = troelRoyal,
                troelCaller = if (kind == KwContractKind.TROEL) declarer else -1,
                troelPartner = if (kind == KwContractKind.TROEL) partner else -1,
                troelCalledCard = -1,
                contract = KwContract(kind, level, suit, declarer, partner, multiMask, ""),
                openMiserieVisible = false, visibleHands = listOf(0, 0, 0, 0),
                handSize = listOf(0, 0, 0, 0), tricksWon = tricks, dealScores = scores,
                totalScores = totals, trickCards = listOf(-1, -1, -1, -1),
                trickSeats = listOf(-1, -1, -1, -1), trickIdx = 13, trickLen = 0,
                highestKind = kind, highestLevel = level, highestSuit = suit,
                bidHistory = emptyList(), playHistory = emptyList(), legal = emptyList(),
            )

            // 1. Pass-out
            val passOut = mkView(KwContractKind.NONE, 0, 4, -1, -1, 0, listOf(0, 0, 0, 0), listOf(0, 0, 0, 0), listOf(0, 0, 0, 0))
            statsStore.update { recordKwDealStats(it, passOut, 1) }

            // 2. Accept 8 Hearts 13-trick slam (+30) as Partner
            val slam = mkView(KwContractKind.ACCEPT, 8, 3, 2, 0, 0, listOf(6, 0, 7, 0), listOf(30, -30, 30, -30), listOf(30, -30, 30, -30))
            statsStore.update { recordKwDealStats(it, slam, 1) }
            recent.append(makeDealRecord(slam, 1, 100L)!!)

            // 3. Simultaneous Small Misère: seat 0 wins (0 trk), seat 3 busts (1 trk) -> seat 0 = +24
            val simMis = mkView(KwContractKind.SMALL_MISERIE, 0, 4, 0, -1, 0b1001, listOf(0, 5, 6, 1), listOf(24, 0, 0, -24), listOf(54, -30, 30, -54))
            statsStore.update { recordKwDealStats(it, simMis, 2) }
            recent.append(makeDealRecord(simMis, 2, 200L)!!)

            // 4. Solo 6 Spades failed (-15) as Declarer, ending a 12-deal session in 1st place (+39)
            val soloFail = mkView(
                KwContractKind.SOLO, 6, 0, 0, -1, 0,
                listOf(5, 3, 3, 2), listOf(-15, 5, 5, 5), listOf(39, -25, 35, -49),
                sessionFinished = true, targetDeals = 12,
            )
            val finalStats = statsStore.update { recordKwDealStats(it, soloFail, 0) }
            recent.append(makeDealRecord(soloFail, 0, 300L)!!)

            assertEquals(1, finalStats["passed_deals"])
            assertEquals(3, finalStats["deals"])
            assertEquals(2, finalStats["deals_won"])
            assertEquals(1, finalStats["deals_lost"])
            assertEquals(39, finalStats["net_points"])
            assertEquals(30, finalStats["best_deal"])
            assertEquals(15, finalStats["worst_deal_abs"])
            assertEquals(2, finalStats["best_deal_streak"])
            assertEquals(0, finalStats["deal_streak"])
            assertEquals(1, finalStats["slams_won"])
            assertEquals(1, finalStats["miseries_bid"])
            assertEquals(1, finalStats["miseries_made"])
            assertEquals(1, finalStats["simultaneous_miseries"])
            assertEquals(1, finalStats["sessions"])
            assertEquals(1, finalStats["sessions_won"])
            assertEquals(39, finalStats["best_session_score"])

            val loaded = recent.load()
            assertEquals(3, loaded.size)
            assertEquals(KwContractKind.ACCEPT, loaded[0].kind)
            assertEquals(KW_ROLE_PARTNER, loaded[0].role)
            assertEquals(2, loaded[1].multiCount)
            assertEquals(-15, loaded[2].myScore)
        } finally {
            dir.deleteRecursively()
        }
    }
}
