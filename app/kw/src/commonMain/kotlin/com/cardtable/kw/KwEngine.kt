package com.cardtable.kw

import com.cardtable.platform.Deck
import com.cardtable.platform.PlayingCard
import com.cardtable.platform.Rank
import com.cardtable.platform.Storage
import com.cardtable.platform.Suit
import com.cardtable.platform.optArray
import com.cardtable.platform.optBoolean
import com.cardtable.platform.optInt
import com.cardtable.platform.optLong
import com.cardtable.platform.optObject
import com.cardtable.platform.optString
import com.cardtable.platform.suitSymbol
import com.cardtable.platform.tr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

const val KW_BID_BASE = 52
const val KW_ACT_PASS = 52
const val KW_ACT_WAIT = 53
const val KW_ACT_PROPOSE_BASE = 54
const val KW_ACT_ACCEPT_BASE = 58
const val KW_ACT_PASS_PAROLE = 62
const val KW_ACT_SOLO_BASE = 63
const val KW_ACT_SMALL_MISERIE = 67
const val KW_ACT_PICCOLO = 68
const val KW_ACT_GRAND_MISERIE = 69
const val KW_ACT_OPEN_MISERIE = 70
const val KW_ACT_ABONDANCE_BASE = 71
const val KW_ACT_SOLO_SLAM_BASE = 87
const val KW_ACT_TROEL_KEEP = 91
const val KW_ACT_TROEL_SWITCH_BASE = 92

const val KW_BOT_LEVELS = 3

val FLEMISH_BOT_NAMES = listOf("Jef", "Mieke", "Staf", "Fons", "Wis", "Nand")

/** Engine suit index (0=S, 1=C, 2=D, 3=H) -> platform Suit. */
fun engineSuit(s: Int): Suit? = when (s) {
    0 -> Suit.SPADES
    1 -> Suit.CLUBS
    2 -> Suit.DIAMONDS
    3 -> Suit.HEARTS
    else -> null
}

/** Kleurenwiezen 52-card deck: card = suit * 13 + rank (suit 0=S,1=C,2=D,3=H; rank 0=2..12=A). */
val KwDeck = Deck { card ->
    val suit = engineSuit(card / 13) ?: Suit.SPADES
    val rank = Rank.entries[card % 13]
    PlayingCard(suit, rank)
}

enum class KwPhase(val id: Int) {
    AUCTION(0),
    TROEL_CHOICE(1),
    DISCARD(2),
    PLAY(3),
    FINISHED(4);

    companion object {
        fun of(id: Int): KwPhase = entries.firstOrNull { it.id == id } ?: AUCTION
    }
}

enum class KwContractKind(val id: Int) {
    NONE(0),
    ACCEPT(1),
    SOLO(2),
    SMALL_MISERIE(3),
    PICCOLO(4),
    ABONDANCE(5),
    TROEL(6),
    GRAND_MISERIE(7),
    OPEN_MISERIE(8),
    SOLO_SLAM(9);

    val hasTrump: Boolean
        get() = this == ACCEPT || this == SOLO || this == ABONDANCE || this == TROEL || this == SOLO_SLAM

    val isNegative: Boolean
        get() = this == SMALL_MISERIE || this == PICCOLO || this == GRAND_MISERIE || this == OPEN_MISERIE

    companion object {
        fun of(id: Int): KwContractKind = entries.firstOrNull { it.id == id } ?: NONE
    }
}

data class KwContract(
    val kind: KwContractKind,
    val level: Int,
    val suit: Int,
    val declarer: Int,
    val partner: Int,
    val multiMask: Int,
    val name: String,
) {
    fun isDeclarerSide(seat: Int): Boolean =
        if (kind.isNegative) ((multiMask shr seat) and 1) != 0 else (seat == declarer || seat == partner)

    fun displayLabel(): String {
        val sym = engineSuit(suit)?.let { " ${suitSymbol(it)}" } ?: ""
        return when (kind) {
            KwContractKind.NONE -> tr("Pass-out", "Rondpas")
            KwContractKind.ACCEPT -> tr("Accept $level$sym", "Samen $level$sym")
            KwContractKind.SOLO -> "Solo $level$sym"
            KwContractKind.SMALL_MISERIE -> tr("Small Misère", "Kleine miserie")
            KwContractKind.PICCOLO -> "Piccolo"
            KwContractKind.ABONDANCE -> "Abondance $level$sym"
            KwContractKind.TROEL -> "Troel $level$sym"
            KwContractKind.GRAND_MISERIE -> tr("Grand Misère", "Grote miserie")
            KwContractKind.OPEN_MISERIE -> tr("Open Misère", "Blote miserie")
            KwContractKind.SOLO_SLAM -> tr("Solo Slam$sym", "Soloslim$sym")
        }
    }
}

/** Bilingual label for a standing bid during the auction (before contract is finalized). */
fun standingBidLabel(kind: KwContractKind, level: Int, suit: Int): String {
    if (kind == KwContractKind.NONE) return tr("Bidding", "Bieden")
    return KwContract(kind, level, suit, -1, -1, 0, "").displayLabel()
}

data class KwBidEvent(val seat: Int, val action: Int, val level: Int)
data class KwPlayEvent(val seat: Int, val card: Int)

data class KwView(
    val seat: Int,
    val dealer: Int,
    val dealIndex: Int,
    val dealsPlayed: Int,
    val targetDeals: Int,
    val sessionFinished: Boolean,
    val phase: KwPhase,
    val toMove: Int,
    val ownHand: Long,
    val ownDiscard: Int,
    val hasTroel: Boolean,
    val troelRoyal: Boolean,
    val troelCaller: Int,
    val troelPartner: Int,
    val troelCalledCard: Int,
    val contract: KwContract,
    val openMiserieVisible: Boolean,
    val visibleHands: List<Long>,
    val handSize: List<Int>,
    val tricksWon: List<Int>,
    val dealScores: List<Int>,
    val totalScores: List<Int>,
    val trickCards: List<Int>,
    val trickSeats: List<Int>,
    val trickIdx: Int,
    val trickLen: Int,
    val highestKind: KwContractKind,
    val highestLevel: Int,
    val highestSuit: Int,
    val bidHistory: List<KwBidEvent>,
    val playHistory: List<KwPlayEvent>,
    val legal: List<Int>,
)

fun maskToCards(mask: Long): List<Int> {
    val out = ArrayList<Int>(13)
    var m = mask
    while (m != 0L) {
        val c = m.countTrailingZeroBits()
        out.add(c)
        m = m and (m - 1L)
    }
    return out
}

/** Sort cards alternating black/red suits (S, D, C, H) with trump moved to the right; high-to-low within suit. */
fun sortHand(cards: List<Int>, trumpSuit: Int? = null): List<Int> {
    val baseOrder = listOf(0, 2, 1, 3) // Spades, Diamonds, Clubs, Hearts (alternating black/red)
    val order = if (trumpSuit != null && trumpSuit in 0..3) {
        baseOrder.filter { it != trumpSuit } + trumpSuit
    } else baseOrder
    return cards.sortedWith(compareBy<Int> { order.indexOf(it / 13) }.thenByDescending { it % 13 })
}

fun actionLabel(action: Int, level: Int = 0): String {
    if (action in 0..51) {
        val fc = KwDeck.face(action)
        return "${fc.rank.label}${suitSymbol(fc.suit)}"
    }
    return when {
        action == KW_ACT_PASS -> tr("Pass", "Pas")
        action == KW_ACT_WAIT -> tr("Wait", "Wachten")
        action in KW_ACT_PROPOSE_BASE until KW_ACT_PROPOSE_BASE + 4 -> {
            val s = engineSuit(action - KW_ACT_PROPOSE_BASE)
            tr("Ask ${suitSymbol(s)}", "Vraag ${suitSymbol(s)}")
        }
        action in KW_ACT_ACCEPT_BASE until KW_ACT_ACCEPT_BASE + 4 -> {
            val s = engineSuit(action - KW_ACT_ACCEPT_BASE)
            val lvl = if (level > 0) " $level" else ""
            tr("Join$lvl ${suitSymbol(s)}", "Mee$lvl ${suitSymbol(s)}")
        }
        action == KW_ACT_PASS_PAROLE -> "Pass Parôle"
        action in KW_ACT_SOLO_BASE until KW_ACT_SOLO_BASE + 4 -> {
            val s = engineSuit(action - KW_ACT_SOLO_BASE)
            val lvl = if (level > 0) " $level" else ""
            "Solo$lvl ${suitSymbol(s)}"
        }
        action == KW_ACT_SMALL_MISERIE -> tr("Small Misère", "Kleine miserie")
        action == KW_ACT_PICCOLO -> "Piccolo"
        action == KW_ACT_GRAND_MISERIE -> tr("Grand Misère", "Grote miserie")
        action == KW_ACT_OPEN_MISERIE -> tr("Open Misère", "Blote miserie")
        action in KW_ACT_ABONDANCE_BASE until KW_ACT_ABONDANCE_BASE + 16 -> {
            val d = action - KW_ACT_ABONDANCE_BASE
            val lvl = 9 + d / 4
            val s = engineSuit(d % 4)
            "Abond. $lvl ${suitSymbol(s)}"
        }
        action in KW_ACT_SOLO_SLAM_BASE until KW_ACT_SOLO_SLAM_BASE + 4 -> {
            val s = engineSuit(action - KW_ACT_SOLO_SLAM_BASE)
            tr("Slam ${suitSymbol(s)}", "Soloslim ${suitSymbol(s)}")
        }
        action == KW_ACT_TROEL_KEEP -> tr("Keep trump (8)", "Behoud troef (8)")
        action in KW_ACT_TROEL_SWITCH_BASE until KW_ACT_TROEL_SWITCH_BASE + 4 -> {
            val s = engineSuit(action - KW_ACT_TROEL_SWITCH_BASE)
            tr("Switch ${suitSymbol(s)} (9)", "Kies ${suitSymbol(s)} (9)")
        }
        else -> "?$action"
    }
}

fun actionSuit(action: Int): Suit? = when {
    action in KW_ACT_PROPOSE_BASE until KW_ACT_PROPOSE_BASE + 4 -> engineSuit(action - KW_ACT_PROPOSE_BASE)
    action in KW_ACT_ACCEPT_BASE until KW_ACT_ACCEPT_BASE + 4 -> engineSuit(action - KW_ACT_ACCEPT_BASE)
    action in KW_ACT_SOLO_BASE until KW_ACT_SOLO_BASE + 4 -> engineSuit(action - KW_ACT_SOLO_BASE)
    action in KW_ACT_ABONDANCE_BASE until KW_ACT_ABONDANCE_BASE + 16 -> engineSuit((action - KW_ACT_ABONDANCE_BASE) % 4)
    action in KW_ACT_SOLO_SLAM_BASE until KW_ACT_SOLO_SLAM_BASE + 4 -> engineSuit(action - KW_ACT_SOLO_SLAM_BASE)
    action in KW_ACT_TROEL_SWITCH_BASE until KW_ACT_TROEL_SWITCH_BASE + 4 -> engineSuit(action - KW_ACT_TROEL_SWITCH_BASE)
    else -> null
}

fun parseKwView(json: String): KwView {
    val j = Json.parseToJsonElement(json).jsonObject
    fun intList(key: String): List<Int> =
        (j.optArray(key) ?: emptyList()).mapNotNull { it.jsonPrimitive.intOrNull }
    fun longList(key: String): List<Long> =
        (j.optArray(key) ?: emptyList()).mapNotNull { it.jsonPrimitive.longOrNull }

    val cj = j.optObject("contract") ?: JsonObject(emptyMap())
    val contract = KwContract(
        kind = KwContractKind.of(cj.optInt("kind")),
        level = cj.optInt("level"),
        suit = cj.optInt("suit", 4),
        declarer = cj.optInt("declarer", -1),
        partner = cj.optInt("partner", -1),
        multiMask = cj.optInt("multi_mask", 0),
        name = cj.optString("name"),
    )
    val bids = (j.optArray("bid_history") ?: emptyList()).mapNotNull { el ->
        (el as? JsonObject)?.let { KwBidEvent(it.optInt("s"), it.optInt("a"), it.optInt("l")) }
    }
    val plays = (j.optArray("play_history") ?: emptyList()).mapNotNull { el ->
        (el as? JsonObject)?.let { KwPlayEvent(it.optInt("s"), it.optInt("c")) }
    }
    return KwView(
        seat = j.optInt("seat"),
        dealer = j.optInt("dealer"),
        dealIndex = j.optInt("deal_index"),
        dealsPlayed = j.optInt("deals_played"),
        targetDeals = j.optInt("target_deals"),
        sessionFinished = j.optBoolean("session_finished"),
        phase = KwPhase.of(j.optInt("phase")),
        toMove = j.optInt("to_move"),
        ownHand = j.optLong("own_hand"),
        ownDiscard = j.optInt("own_discard", -1),
        hasTroel = j.optBoolean("has_troel"),
        troelRoyal = j.optBoolean("troel_royal"),
        troelCaller = j.optInt("troel_caller", -1),
        troelPartner = j.optInt("troel_partner", -1),
        troelCalledCard = j.optInt("troel_called_card", -1),
        contract = contract,
        openMiserieVisible = j.optBoolean("open_miserie_visible"),
        visibleHands = longList("visible_hands"),
        handSize = intList("hand_size"),
        tricksWon = intList("tricks_won"),
        dealScores = intList("deal_scores"),
        totalScores = intList("total_scores"),
        trickCards = intList("trick_cards"),
        trickSeats = intList("trick_seats"),
        trickIdx = j.optInt("trick_idx"),
        trickLen = j.optInt("trick_len"),
        highestKind = KwContractKind.of(j.optInt("highest_kind")),
        highestLevel = j.optInt("highest_level"),
        highestSuit = j.optInt("highest_suit", 4),
        bidHistory = bids,
        playHistory = plays,
        legal = intList("legal"),
    )
}

data class KwHint(val values: Map<Int, Double>, val pick: Int)

interface KwGame : AutoCloseable {
    fun viewJson(seat: Int): String
    fun apply(seat: Int, action: Int): Boolean
    fun nextDeal(): Boolean
    fun copy(): KwGame
    fun botAction(seat: Int, level: Int, seed: Long): Int
    fun hint(seat: Int, level: Int, seed: Long): KwHint?
    fun hand(seat: Int): Long
    fun save(): String
}

interface KwEngine {
    fun newGame(seed: Long, numDeals: Int): KwGame
    fun load(text: String): KwGame?
    fun modelsSummary(): String = ""
}

data class KwPlatform(
    val engine: KwEngine,
    val storage: Storage,
    val log: (String) -> Unit = {},
    val epochMillis: () -> Long,
    val systemLanguage: String = "nl",
)
