package com.cardtable.kw

import com.cardtable.platform.Counters
import com.cardtable.platform.JsonFiles
import com.cardtable.platform.Stats
import com.cardtable.platform.Storage
import com.cardtable.platform.formatFixed
import com.cardtable.platform.optArray
import com.cardtable.platform.optInt
import com.cardtable.platform.optLong
import com.cardtable.platform.tr
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val KW_ROLE_DECLARER = 0
const val KW_ROLE_PARTNER = 1
const val KW_ROLE_DEFENDER = 2

/** One completed non-pass-out Kleurenwiezen deal stored for charts and recent-deal history. */
data class KwDealRecord(
    val kindId: Int,
    val level: Int,
    val suit: Int,
    val role: Int,
    val myTricks: Int,
    val teamTricks: Int,
    val myScore: Int,
    val botLevel: Int,
    val multiCount: Int,
    val epochSec: Long,
) {
    val kind: KwContractKind get() = KwContractKind.of(kindId)

    fun contractLabel(): String = KwContract(
        kind = kind,
        level = level,
        suit = suit,
        declarer = -1,
        partner = -1,
        multiMask = 0,
        name = "",
    ).displayLabel()
}

fun contractStatKey(kind: KwContractKind): String = when (kind) {
    KwContractKind.NONE -> "none"
    KwContractKind.ACCEPT -> "accept"
    KwContractKind.SOLO -> "solo"
    KwContractKind.SMALL_MISERIE -> "small_miserie"
    KwContractKind.PICCOLO -> "piccolo"
    KwContractKind.ABONDANCE -> "abondance"
    KwContractKind.TROEL -> "troel"
    KwContractKind.GRAND_MISERIE -> "grand_miserie"
    KwContractKind.OPEN_MISERIE -> "open_miserie"
    KwContractKind.SOLO_SLAM -> "solo_slam"
}

fun contractTypeName(kind: KwContractKind): String = when (kind) {
    KwContractKind.NONE -> tr("Pass-out", "Rondpas")
    KwContractKind.ACCEPT -> tr("Accept (2v2)", "Samen (2v2)")
    KwContractKind.SOLO -> tr("Solo (5–8)", "Solo (5–8)")
    KwContractKind.SMALL_MISERIE -> tr("Small Misère", "Kleine miserie")
    KwContractKind.PICCOLO -> "Piccolo"
    KwContractKind.ABONDANCE -> tr("Abondance (9–12)", "Abondance (9–12)")
    KwContractKind.TROEL -> tr("Troel / Royal", "Troel / Troela")
    KwContractKind.GRAND_MISERIE -> tr("Grand Misère", "Grote miserie")
    KwContractKind.OPEN_MISERIE -> tr("Open Misère", "Blote miserie")
    KwContractKind.SOLO_SLAM -> tr("Solo Slam (13)", "Soloslim (13)")
}

fun roleLabel(role: Int): String = when (role) {
    KW_ROLE_DECLARER -> tr("Declarer", "Bieder")
    KW_ROLE_PARTNER -> tr("Partner", "Partner")
    else -> tr("Defender", "Tegenspeler")
}

fun humanRoleIn(contract: KwContract): Int = when {
    contract.kind.isNegative -> if (contract.isDeclarerSide(0)) KW_ROLE_DECLARER else KW_ROLE_DEFENDER
    contract.declarer == 0 -> KW_ROLE_DECLARER
    contract.partner == 0 -> KW_ROLE_PARTNER
    else -> KW_ROLE_DEFENDER
}

fun makeDealRecord(v: KwView, botLevel: Int, epochSec: Long): KwDealRecord? {
    val c = v.contract
    if (c.kind == KwContractKind.NONE) return null
    val role = humanRoleIn(c)
    val myTricks = v.tricksWon.getOrElse(0) { 0 }
    val teamTricks = if (c.kind == KwContractKind.ACCEPT || c.kind == KwContractKind.TROEL) {
        val partnerSeat = when {
            c.declarer == 0 -> c.partner
            c.partner == 0 -> c.declarer
            else -> (1..3).firstOrNull { !c.isDeclarerSide(it) } ?: -1
        }
        myTricks + if (partnerSeat in 0..3) v.tricksWon.getOrElse(partnerSeat) { 0 } else 0
    } else myTricks
    val multiCount = if (c.kind.isNegative) Integer.bitCount(c.multiMask and 0xF) else 1
    return KwDealRecord(
        kindId = c.kind.id,
        level = c.level,
        suit = c.suit,
        role = role,
        myTricks = myTricks,
        teamTricks = teamTricks,
        myScore = v.dealScores.getOrElse(0) { 0 },
        botLevel = botLevel.coerceIn(0, KW_BOT_LEVELS - 1),
        multiCount = multiCount,
        epochSec = epochSec,
    )
}

/** Per-profile store of recent Kleurenwiezen deals (up to [MAX_DEALS]). */
class KwRecentDealsStore(private val storage: Storage, profileId: String) {
    private val files = JsonFiles(storage)
    private val name = fileName(profileId)

    fun load(): List<KwDealRecord> {
        val root = files.read(name) ?: return emptyList()
        val arr = root.optArray("deals") ?: return emptyList()
        return arr.mapNotNull { elem ->
            val o = elem as? JsonObject ?: return@mapNotNull null
            val kindId = o.optInt("k")
            if (kindId <= 0) return@mapNotNull null
            KwDealRecord(
                kindId = kindId,
                level = o.optInt("l"),
                suit = o.optInt("s", 4),
                role = o.optInt("r", KW_ROLE_DEFENDER),
                myTricks = o.optInt("mt"),
                teamTricks = o.optInt("tt"),
                myScore = o.optInt("sc"),
                botLevel = o.optInt("bl"),
                multiCount = o.optInt("mc", 1),
                epochSec = o.optLong("t"),
            )
        }
    }

    fun append(record: KwDealRecord): List<KwDealRecord> {
        val updated = (load() + record).takeLast(MAX_DEALS)
        write(updated)
        return updated
    }

    fun clear() {
        storage.delete(name)
    }

    private fun write(deals: List<KwDealRecord>) {
        runCatching {
            val arr = JsonArray(deals.map { d ->
                buildJsonObject {
                    put("k", d.kindId)
                    put("l", d.level)
                    put("s", d.suit)
                    put("r", d.role)
                    put("mt", d.myTricks)
                    put("tt", d.teamTricks)
                    put("sc", d.myScore)
                    put("bl", d.botLevel)
                    put("mc", d.multiCount)
                    put("t", d.epochSec)
                }
            })
            files.write(name, buildJsonObject { put("deals", arr) })
        }
    }

    companion object {
        const val MAX_DEALS = 50
        fun fileName(profileId: String) = "kw_deals_$profileId.json"
    }
}

/** Updates all extensive Kleurenwiezen lifetime counters for one settled deal [v]. */
fun recordKwDealStats(c: Counters, v: KwView, botLevel: Int) {
    val contract = v.contract
    if (contract.kind == KwContractKind.NONE) {
        c.add("passed_deals")
        return
    }
    val myPts = v.dealScores.getOrElse(0) { 0 }
    val myTricks = v.tricksWon.getOrElse(0) { 0 }
    val won = myPts > 0
    val lost = myPts < 0
    val role = humanRoleIn(contract)
    val onDeclSide = role != KW_ROLE_DEFENDER

    // Core totals
    c.add("deals")
    when {
        won -> c.add("deals_won")
        lost -> c.add("deals_lost")
        else -> c.add("deals_even")
    }
    c.add("net_points", myPts)
    if (myPts > 0) c.add("points_won", myPts)
    if (myPts < 0) {
        c.add("points_lost", -myPts)
        c.max("worst_deal_abs", -myPts)
    }
    c.max("best_deal", myPts)
    c.streak("deal_streak", "best_deal_streak", won)
    c.add("tricks_total", myTricks)

    // By role
    val rk = when (role) {
        KW_ROLE_DECLARER -> "declarer"
        KW_ROLE_PARTNER -> "partner"
        else -> "defender"
    }
    c.add("role_${rk}_deals")
    if (won) c.add("role_${rk}_won")
    c.add("role_${rk}_net", myPts)

    // By contract type
    val ck = contractStatKey(contract.kind)
    c.add("ct_${ck}_deals")
    if (won) c.add("ct_${ck}_won")
    c.add("ct_${ck}_net", myPts)
    if (onDeclSide) {
        c.add("ct_${ck}_bid")
        val bidMade = when (contract.kind) {
            KwContractKind.SMALL_MISERIE, KwContractKind.GRAND_MISERIE, KwContractKind.OPEN_MISERIE -> myTricks == 0
            KwContractKind.PICCOLO -> myTricks == 1
            else -> won
        }
        if (bidMade) c.add("ct_${ck}_bid_made")
    }

    // By trump suit / No Trump
    val sk = if (contract.kind.hasTrump && contract.suit in 0..3) "suit_${contract.suit}" else "suit_nt"
    c.add("${sk}_deals")
    if (won) c.add("${sk}_won")
    c.add("${sk}_net", myPts)

    // By ISMCTS bot strength
    val lvl = botLevel.coerceIn(0, KW_BOT_LEVELS - 1)
    c.add("lvl_${lvl}_deals")
    if (won) c.add("lvl_${lvl}_won")
    c.add("lvl_${lvl}_net", myPts)

    // Special Kleurenwiezen milestones
    if (contract.kind == KwContractKind.TROEL) {
        if (v.troelRoyal) c.add("royal_troels")
        if (onDeclSide) {
            c.add("troels_played")
            if (won) c.add("troels_won")
        }
    }
    if (contract.kind == KwContractKind.ABONDANCE && role == KW_ROLE_DECLARER) {
        c.add("abondances_bid")
        if (won) c.add("abondances_made")
    }
    if (contract.kind == KwContractKind.SOLO_SLAM && role == KW_ROLE_DECLARER && won) {
        c.add("slams_won")
    }
    if (contract.kind == KwContractKind.ACCEPT && onDeclSide && won) {
        val partnerSeat = if (contract.declarer == 0) contract.partner else contract.declarer
        val pairTricks = myTricks + if (partnerSeat in 0..3) v.tricksWon.getOrElse(partnerSeat) { 0 } else 0
        if (pairTricks == 13) c.add("slams_won")
    }
    if (contract.kind.isNegative) {
        val multiCount = Integer.bitCount(contract.multiMask and 0xF)
        if (multiCount >= 2) c.add("simultaneous_miseries")
        if (contract.kind == KwContractKind.PICCOLO) {
            if (onDeclSide) {
                c.add("piccolos_bid")
                if (myTricks == 1) c.add("piccolos_made")
            } else if (won) {
                c.add("miseries_set")
            }
        } else {
            if (onDeclSide) {
                c.add("miseries_bid")
                if (myTricks == 0) c.add("miseries_made")
            } else if (won) {
                c.add("miseries_set")
            }
        }
    }

    // Completed finite session (e.g. 12-deal tournament)
    if (v.sessionFinished && v.targetDeals > 0) {
        c.add("sessions")
        val myTotal = v.totalScores.getOrElse(0) { 0 }
        val maxScore = v.totalScores.maxOrNull() ?: myTotal
        val betterSeats = v.totalScores.count { it > myTotal }
        if (myTotal == maxScore && betterSeats == 0) c.add("sessions_won")
        if (betterSeats <= 1) c.add("sessions_podium")
        if (myTotal > 0) c.max("best_session_score", myTotal)
    }
}

fun signedPts(x: Int): String = if (x > 0) "+$x" else "$x"

fun avgPtsFormatted(stats: Stats, netKey: String = "net_points", countKey: String = "deals"): String {
    val n = stats[countKey]
    if (n <= 0) return "–"
    val avg = stats[netKey].toDouble() / n.toDouble()
    val sign = if (avg > 0.005) "+" else ""
    return "$sign${formatFixed(avg, 1)}"
}
