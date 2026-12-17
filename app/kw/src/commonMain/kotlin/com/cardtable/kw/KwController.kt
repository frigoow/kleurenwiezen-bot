package com.cardtable.kw

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cardtable.platform.AppConfig
import com.cardtable.platform.Lang
import com.cardtable.platform.ProfileStore
import com.cardtable.platform.SaveStore
import com.cardtable.platform.StatsStore
import com.cardtable.platform.Worker
import com.cardtable.platform.optInt
import com.cardtable.platform.optString
import com.cardtable.platform.themeById
import com.cardtable.platform.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.random.Random
import kotlin.time.TimeSource

data class SeatBubble(val text: String, val loud: Boolean = false, val suit: Int? = null)
data class SavedSummary(val dealsPlayed: Int, val targetDeals: Int, val myScore: Int)

/**
 * Runs the Kleurenwiezen table on the main thread while bot decisions & hints run off-thread
 * on [Worker] (using cloned engine handles so closing/restarting never races with C++).
 */
class KwController(private val platform: KwPlatform) : AutoCloseable {
    private val storage = platform.storage
    private val profileStore = ProfileStore(
        storage,
        defaultLanguage = if (platform.systemLanguage == "en") "en" else "nl",
        defaultBot = 1,
        defaultTheme = "cafe",
    )
    init { Lang.code = if (profileStore.language == "en") "en" else "nl" }

    private var saves = SaveStore(storage, profileStore.activeId)
    private var statsStore = StatsStore(storage, profileStore.activeId, platform.epochMillis)
    private var recentDealsStore = KwRecentDealsStore(storage, profileStore.activeId)
    private val worker = Worker()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var director: Job? = null
    private var hintJob: Job? = null
    private var reactionJob: Job? = null
    private var game: KwGame? = null
    private var recordedDeal = -1
    private val rng = Random(platform.epochMillis())

    // ---- observable screen state
    var inGame by mutableStateOf(false); private set
    var view by mutableStateOf<KwView?>(null); private set
    var hand by mutableStateOf<List<Int>>(emptyList()); private set
    var handCounts by mutableStateOf(List(4) { 0 }); private set
    var trickCards by mutableStateOf<List<Int>>(emptyList()); private set
    var trickSeats by mutableStateOf<List<Int>>(emptyList()); private set
    var lastTrickCards by mutableStateOf<List<Int>>(emptyList()); private set
    var lastTrickSeats by mutableStateOf<List<Int>>(emptyList()); private set
    var bubbles by mutableStateOf<Map<Int, SeatBubble>>(emptyMap()); private set
    var reactions by mutableStateOf<Map<Int, String>>(emptyMap()); private set
    var cheers by mutableStateOf(0); private set
    var sessionRows by mutableStateOf<List<SessionDealRow>>(emptyList()); private set
    var legal by mutableStateOf<List<Int>>(emptyList()); private set
    var asking by mutableStateOf<KwPhase?>(null); private set
    var dealOver by mutableStateOf(false); private set
    var statusText by mutableStateOf(""); private set
    var hints by mutableStateOf<Map<Int, Double>>(emptyMap()); private set
    var hintPick by mutableStateOf<Int?>(null); private set
    var thinkingHint by mutableStateOf(false); private set
    var showOpenCards by mutableStateOf(false); private set
    var debugHands by mutableStateOf<List<List<Int>>>(List(4) { emptyList() }); private set
    var botNames by mutableStateOf(AppConfig.botNames.take(3)); private set
    var botMsMean by mutableStateOf<Long?>(null); private set
    private val botMs = ArrayDeque<Long>()

    // ---- profile & settings
    var stats by mutableStateOf(statsStore.load()); private set
    var recentDeals by mutableStateOf(recentDealsStore.load()); private set
    var profiles by mutableStateOf(profileStore.profiles); private set
    var profileName by mutableStateOf(profileStore.active.name); private set
    var activeProfileId by mutableStateOf(profileStore.activeId); private set
    var fourColor by mutableStateOf(profileStore.fourColor); private set
    var smileys by mutableStateOf(profileStore.smileys); private set
    var animations by mutableStateOf(profileStore.animations); private set
    var theme by mutableStateOf(themeById(profileStore.theme)); private set
    var level by mutableStateOf(profileStore.botSetting.coerceIn(0, KW_BOT_LEVELS - 1)); private set
    var english by mutableStateOf(Lang.code == "en"); private set
    var savedGame by mutableStateOf(readSaveSummary()); private set

    val modelsInfo: String get() = platform.engine.modelsSummary()

    private fun reloadProfile() {
        saves = SaveStore(storage, profileStore.activeId)
        statsStore = StatsStore(storage, profileStore.activeId, platform.epochMillis)
        recentDealsStore = KwRecentDealsStore(storage, profileStore.activeId)
        stats = statsStore.load()
        recentDeals = recentDealsStore.load()
        savedGame = readSaveSummary()
        profiles = profileStore.profiles
        profileName = profileStore.active.name
        activeProfileId = profileStore.activeId
    }

    fun selectProfile(id: String) { lobby(); profileStore.select(id); reloadProfile() }
    fun createProfile(name: String) { lobby(); profileStore.create(name); reloadProfile() }
    fun renameProfile(id: String, name: String) { profileStore.rename(id, name); reloadProfile() }
    fun deleteProfile(id: String) {
        lobby()
        storage.delete(KwRecentDealsStore.fileName(id))
        profileStore.delete(id)
        reloadProfile()
    }
    fun resetStats() {
        storage.delete("stats_${profileStore.activeId}.json")
        recentDealsStore.clear()
        stats = statsStore.load()
        recentDeals = emptyList()
    }
    fun setFourColorDeck(on: Boolean) { profileStore.setFourColor(on); fourColor = on }
    fun setSmileysEnabled(on: Boolean) { profileStore.setSmileys(on); smileys = on; if (!on) reactions = emptyMap() }
    fun setAnimationsEnabled(on: Boolean) { profileStore.setAnimations(on); animations = on }
    fun chooseTheme(id: String) { profileStore.setTheme(id); theme = themeById(id) }
    fun setBotLevel(lvl: Int) { val c = lvl.coerceIn(0, KW_BOT_LEVELS - 1); profileStore.setBotSetting(c); level = c }
    fun toggleOpenCards() { showOpenCards = !showOpenCards; refreshDebugHands() }

    fun setEnglishLanguage(en: Boolean) {
        val code = if (en) "en" else "nl"
        profileStore.setLanguage(code)
        Lang.code = code
        english = en
        syncView(clearBubbles = false)
    }

    fun seatName(seat: Int): String = when (seat) {
        0 -> profileName
        in 1..3 -> botNames.getOrElse(seat - 1) { "Bot $seat" }
        else -> "?"
    }

    fun start(numDeals: Int = 0) {
        stopDirector()
        closeGame()
        recordedDeal = -1
        botNames = AppConfig.botNames.shuffled(rng).take(3)
        game = platform.engine.newGame(rng.nextLong().let { if (it == 0L) 1L else it }, numDeals)
        inGame = true
        lastTrickCards = emptyList()
        lastTrickSeats = emptyList()
        bubbles = emptyMap()
        reactions = emptyMap()
        sessionRows = emptyList()
        clearHints()
        syncView(clearBubbles = true)
        saveCurrent()
        drive()
    }

    fun resume(): Boolean {
        val obj = saves.read() ?: return false
        val txt = obj.optString("state").takeIf { it.isNotEmpty() } ?: return false
        val loaded = platform.engine.load(txt) ?: return false
        stopDirector()
        closeGame()
        recordedDeal = -1
        game = loaded
        inGame = true
        clearHints()
        syncView(clearBubbles = false)
        drive()
        return true
    }

    fun lobby() {
        stopDirector()
        closeGame()
        inGame = false
        dealOver = false
        clearHints()
        savedGame = readSaveSummary()
    }

    fun humanAct(action: Int) {
        val g = game ?: return
        val v = view ?: return
        if (v.toMove != 0 || action !in v.legal) return
        clearHints()
        val prevTrickCount = v.playHistory.size / 4
        if (!g.apply(0, action)) return
        updateLastTrickIfCompleted(g, prevTrickCount)
        syncView(clearBubbles = false)
        saveCurrent()
        drive()
    }

    fun nextDeal() {
        val g = game ?: return
        val v = view ?: return
        if (v.phase != KwPhase.FINISHED || v.sessionFinished) return
        clearHints()
        if (!g.nextDeal()) return
        lastTrickCards = emptyList()
        lastTrickSeats = emptyList()
        bubbles = emptyMap()
        reactions = emptyMap()
        syncView(clearBubbles = true)
        saveCurrent()
        drive()
    }

    fun requestHint() {
        val g = game ?: return
        val v = view ?: return
        if (v.toMove != 0 || v.legal.size < 2 || thinkingHint) return
        hintJob?.cancel()
        thinkingHint = true
        val snapshot = g.copy()
        val lvl = level
        val seed = rng.nextLong().let { if (it == 0L) 1L else it }
        hintJob = scope.launch {
            val h = try {
                withContext(worker.dispatcher) {
                    worker.lock.withLock {
                        snapshot.use { it.hint(0, lvl, seed) }
                    }
                }
            } finally {
                thinkingHint = false
            }
            if (h != null && view?.toMove == 0) {
                hints = h.values
                hintPick = h.pick
                stats = statsStore.countHint()
            }
        }
    }

    private fun clearHints() {
        hintJob?.cancel()
        hintJob = null
        hints = emptyMap()
        hintPick = null
        thinkingHint = false
    }

    private fun drive() {
        stopDirector()
        director = scope.launch {
            while (inGame) {
                val g = game ?: break
                val v = parseKwView(g.viewJson(0))
                if (v.phase == KwPhase.FINISHED) {
                    recordFinishedDeal(v)
                    syncView(clearBubbles = false)
                    break
                }
                if (v.toMove == 0) {
                    syncView(clearBubbles = false)
                    break
                }
                // Pace bot turn smoothly
                val turnSeat = v.toMove
                val phaseBefore = v.phase
                val prevTrickCount = v.playHistory.size / 4
                if (animations) delay(if (phaseBefore == KwPhase.AUCTION) 260L else 320L)

                val snap = g.copy()
                val lvl = level
                val seed = rng.nextLong().let { if (it == 0L) 1L else it }
                val mark = TimeSource.Monotonic.markNow()
                val act = withContext(worker.dispatcher) {
                    worker.lock.withLock {
                        snap.use { it.botAction(turnSeat, lvl, seed) }
                    }
                }
                val elapsed = mark.elapsedNow().inWholeMilliseconds
                if (botMs.size >= 24) botMs.removeFirst()
                botMs.addLast(elapsed)
                botMsMean = botMs.sum() / botMs.size

                if (game !== g) break
                if (!g.apply(turnSeat, act)) break

                val after = parseKwView(g.viewJson(0))
                val trickFinished = after.playHistory.size / 4 > prevTrickCount
                if (trickFinished && after.playHistory.size >= 4) {
                    val last4 = after.playHistory.takeLast(4)
                    lastTrickCards = last4.map { it.card }
                    lastTrickSeats = last4.map { it.seat }
                    // Briefly hold the completed 4-card trick on the felt before clearing
                    trickCards = lastTrickCards
                    trickSeats = lastTrickSeats
                    handCounts = after.handSize
                    if (animations) delay(780L)
                }
                syncView(clearBubbles = false)
                saveCurrent()
            }
        }
    }

    private fun updateLastTrickIfCompleted(g: KwGame, prevTrickCount: Int) {
        val after = parseKwView(g.viewJson(0))
        if (after.playHistory.size / 4 > prevTrickCount && after.playHistory.size >= 4) {
            val last4 = after.playHistory.takeLast(4)
            lastTrickCards = last4.map { it.card }
            lastTrickSeats = last4.map { it.seat }
        }
    }

    private fun recordFinishedDeal(v: KwView) {
        if (v.dealIndex == recordedDeal) return
        recordedDeal = v.dealIndex
        stats = statsStore.update { c -> recordKwDealStats(c, v, level) }
        makeDealRecord(v, level, platform.epochMillis() / 1000L)?.let { rec ->
            recentDeals = recentDealsStore.append(rec)
        }
        if (v.contract.kind != KwContractKind.NONE) {
            sessionRows = sessionRows + SessionDealRow(
                dealNo = v.dealsPlayed,
                contractLabel = v.contract.displayLabel(),
                dealScores = v.dealScores,
                totalScores = v.totalScores,
            )
            val myPts = v.dealScores.getOrElse(0) { 0 }
            val notableWin = myPts > 0 && (
                v.contract.kind == KwContractKind.TROEL ||
                    v.contract.kind == KwContractKind.ABONDANCE ||
                    v.contract.kind == KwContractKind.SOLO_SLAM ||
                    v.contract.kind.isNegative ||
                    myPts >= 20
                )
            if (notableWin) cheers++
            triggerDealEndReactions(v)
        }
        if (v.sessionFinished) saves.clear() else saveCurrent()
        savedGame = readSaveSummary()
    }

    private fun triggerDealEndReactions(v: KwView) {
        if (!smileys) return
        val map = mutableMapOf<Int, String>()
        for (s in 1..3) {
            val sc = v.dealScores.getOrElse(s) { 0 }
            if (sc >= 16) {
                map[s] = tr("Cheers! 🍺", "Schol! 🍺")
            } else if (sc <= -16) {
                map[s] = tr("Ouch! 😬", "Oei! 😬")
            }
        }
        if (map.isEmpty()) return
        reactions = map
        reactionJob?.cancel()
        reactionJob = scope.launch {
            delay(2400L)
            reactions = emptyMap()
        }
    }

    private fun syncView(clearBubbles: Boolean) {
        val g = game ?: return
        val v = parseKwView(g.viewJson(0))
        view = v
        val trump = if (v.contract.kind.hasTrump && v.contract.suit in 0..3) v.contract.suit else null
        hand = sortHand(maskToCards(v.ownHand), trump)
        handCounts = v.handSize
        trickCards = v.trickCards.take(v.trickLen)
        trickSeats = v.trickSeats.take(v.trickLen)
        legal = if (v.toMove == 0) v.legal else emptyList()
        asking = if (v.toMove == 0 && v.phase != KwPhase.FINISHED) v.phase else null
        dealOver = v.phase == KwPhase.FINISHED

        if (clearBubbles || v.phase == KwPhase.PLAY) {
            bubbles = emptyMap()
        } else {
            val bmap = mutableMapOf<Int, SeatBubble>()
            for (ev in v.bidHistory) {
                val loud = ev.action != KW_ACT_PASS && ev.action != KW_ACT_WAIT
                val suitIdx = actionSuit(ev.action)?.let { s ->
                    when (s) {
                        com.cardtable.platform.Suit.SPADES -> 0
                        com.cardtable.platform.Suit.CLUBS -> 1
                        com.cardtable.platform.Suit.DIAMONDS -> 2
                        com.cardtable.platform.Suit.HEARTS -> 3
                    }
                }
                bmap[ev.seat] = SeatBubble(actionLabel(ev.action, ev.level), loud, suitIdx)
            }
            bubbles = bmap
        }

        statusText = when (v.phase) {
            KwPhase.AUCTION -> when {
                v.toMove == 0 -> tr("Your bid", "Jouw bod")
                else -> tr("${seatName(v.toMove)} is bidding…", "${seatName(v.toMove)} biedt…")
            }
            KwPhase.TROEL_CHOICE -> if (v.toMove == 0)
                tr("Troel: keep trump (8) or switch (9)", "Troel: behoud troef (8) of kies (9)")
            else tr("${seatName(v.toMove)} chooses Troel trump…", "${seatName(v.toMove)} kiest troeltroef…")
            KwPhase.DISCARD -> if (v.toMove == 0)
                tr("Small Misère: tap 1 card to discard face-down", "Kleine miserie: leg 1 kaart blind weg")
            else tr("${seatName(v.toMove)} is discarding…", "${seatName(v.toMove)} legt een kaart weg…")
            KwPhase.PLAY -> if (v.toMove == 0)
                tr("Your turn", "Jouw beurt")
            else tr("${seatName(v.toMove)}'s turn", "Beurt van ${seatName(v.toMove)}")
            KwPhase.FINISHED -> v.contract.displayLabel()
        }
        refreshDebugHands()
    }

    private fun refreshDebugHands() {
        val g = game
        val v = view
        if (g == null || v == null || !showOpenCards) {
            debugHands = List(4) { emptyList() }
            return
        }
        val trump = if (v.contract.kind.hasTrump && v.contract.suit in 0..3) v.contract.suit else null
        debugHands = (0..3).map { s -> sortHand(maskToCards(g.hand(s)), trump) }
    }

    private fun saveCurrent() {
        val g = game ?: return
        val v = view ?: return
        if (v.sessionFinished) { saves.clear(); return }
        saves.write(buildJsonObject {
            put("state", g.save())
            put("dealsPlayed", v.dealsPlayed)
            put("targetDeals", v.targetDeals)
            put("myScore", v.totalScores.getOrElse(0) { 0 })
        })
        savedGame = readSaveSummary()
    }

    private fun readSaveSummary(): SavedSummary? {
        val o = saves.read() ?: return null
        if (o.optString("state").isEmpty()) return null
        return SavedSummary(o.optInt("dealsPlayed"), o.optInt("targetDeals"), o.optInt("myScore"))
    }

    private fun stopDirector() {
        director?.cancel()
        director = null
    }

    private fun closeGame() {
        val g = game
        game = null
        g?.close()
    }

    override fun close() {
        stopDirector()
        clearHints()
        reactionJob?.cancel()
        closeGame()
        scope.cancel()
    }
}
