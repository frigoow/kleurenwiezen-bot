package com.cardtable.kw

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.cardtable.platform.AnimatedReactionBubble
import com.cardtable.platform.CardBack
import com.cardtable.platform.CardFace
import com.cardtable.platform.Chip
import com.cardtable.platform.ChoiceChip
import com.cardtable.platform.DealerBadge
import com.cardtable.platform.DealerPill
import com.cardtable.platform.FeltTable
import com.cardtable.platform.FloatingPrompt
import com.cardtable.platform.Gold
import com.cardtable.platform.GoldBright
import com.cardtable.platform.Ink
import com.cardtable.platform.InkDim
import com.cardtable.platform.LobbyCard
import com.cardtable.platform.LocalAppTheme
import com.cardtable.platform.LocalDeck
import com.cardtable.platform.ModeButton
import com.cardtable.platform.Overlay
import com.cardtable.platform.Panel
import com.cardtable.platform.ProfileDialog
import com.cardtable.platform.SpeechBubble
import com.cardtable.platform.TableDecor
import com.cardtable.platform.Tail
import com.cardtable.platform.ThemePicker
import com.cardtable.platform.Wood
import com.cardtable.platform.formatFixed
import com.cardtable.platform.suitTint
import com.cardtable.platform.tableBackdrop
import com.cardtable.platform.tr

private val PositiveGreen = Color(0xFF7BE09B)
private val NegativeRed = Color(0xFFE07A6E)
private val PartnerTeal = Color(0xFF6DD6C8)

@Composable
fun KwRoot(
    platform: KwPlatform,
    onController: (KwController) -> Unit = {},
    initialOverlay: String? = null,
    initialScoreSheet: Boolean = false,
) {
    MaterialTheme {
        val controller = remember { KwController(platform).also(onController) }
        DisposableEffect(controller) { onDispose { controller.close() } }
        var overlayScreen by remember { mutableStateOf(initialOverlay) }
        var scoreSheetOpen by remember { mutableStateOf(initialScoreSheet) }
        var scoreSheetInitialTab by remember { mutableStateOf(0) }
        val english = controller.english // read here so language switches recompose every screen

        val d = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f)),
            LocalAppTheme provides controller.theme,
            LocalDeck provides KwDeck,
        ) {
            Box(Modifier.fillMaxSize().tableBackdrop().systemBarsPadding()) {
                when {
                    overlayScreen == "rules" -> KwRulesScreen(
                        english = english,
                        onToggleLanguage = { controller.setEnglishLanguage(!english) },
                        onOpenScoreSheet = { scoreSheetInitialTab = 0; scoreSheetOpen = true },
                        onStartTutorial = { overlayScreen = "tutorial" },
                        onBack = { overlayScreen = null },
                    )
                    overlayScreen == "tutorial" -> KwTutorialScreen(
                        fourColor = controller.fourColor,
                        english = english,
                        onToggleLanguage = { controller.setEnglishLanguage(!english) },
                        onOpenScoreSheet = { scoreSheetInitialTab = 0; scoreSheetOpen = true },
                        onStartGame = { overlayScreen = null; controller.start(numDeals = 0) },
                        onBack = { overlayScreen = null },
                    )
                    overlayScreen == "stats" -> KwStatsScreen(
                        profileName = controller.profileName,
                        stats = controller.stats,
                        recentDeals = controller.recentDeals,
                        english = english,
                        onToggleLanguage = { controller.setEnglishLanguage(!english) },
                        onReset = controller::resetStats,
                        onBack = { overlayScreen = null },
                    )
                    controller.inGame -> GameScreen(
                        c = controller,
                        onOpenScoreSheet = { tab -> scoreSheetInitialTab = tab; scoreSheetOpen = true },
                        onOpenRules = { overlayScreen = "rules" },
                        onOpenTutorial = { overlayScreen = "tutorial" },
                    )
                    else -> LobbyScreen(
                        c = controller,
                        onOpenStats = { overlayScreen = "stats" },
                        onOpenRules = { overlayScreen = "rules" },
                        onOpenTutorial = { overlayScreen = "tutorial" },
                        onOpenScoreSheet = { scoreSheetInitialTab = 0; scoreSheetOpen = true },
                    )
                }

                if (scoreSheetOpen) {
                    val v = if (controller.inGame) controller.view else null
                    val liveKind = when {
                        v == null -> KwContractKind.NONE
                        v.contract.kind != KwContractKind.NONE -> v.contract.kind
                        else -> v.highestKind
                    }
                    val liveLevel = when {
                        v == null -> 0
                        v.contract.kind != KwContractKind.NONE -> v.contract.level
                        else -> v.highestLevel
                    }
                    val liveSuit = when {
                        v == null -> 4
                        v.contract.kind != KwContractKind.NONE -> v.contract.suit
                        else -> v.highestSuit
                    }
                    ScoreSheetOverlay(
                        currentKind = liveKind,
                        currentLevel = liveLevel,
                        currentSuit = liveSuit,
                        seatNames = (0..3).map { controller.seatName(it) },
                        sessionRows = controller.sessionRows,
                        initialTab = scoreSheetInitialTab,
                        onDismiss = { scoreSheetOpen = false },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- lobby ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LobbyScreen(
    c: KwController,
    onOpenStats: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenTutorial: () -> Unit,
    onOpenScoreSheet: () -> Unit,
) {
    var profileDialog by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "KLEURENWIEZEN",
            color = GoldBright,
            fontSize = 26.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 3.sp,
            textAlign = TextAlign.Center,
        )
        Text(
            tr("Belgian Colour Whist · Pagat Rules", "Belgisch Kleurenwiezen · Standaardregels"),
            color = InkDim,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(14.dp))

        // Profile selector
        LobbyCard(
            step = "1",
            title = tr("PLAYER", "SPELER"),
            name = c.profileName,
            sub = tr(
                "${c.stats["deals"]} deals · net ${signedInt(c.stats["net_points"])} pts",
                "${c.stats["deals"]} deeltjes · netto ${signedInt(c.stats["net_points"])} ptn",
            ),
            onClick = { profileDialog = true },
        )

        // Resume saved session if present
        c.savedGame?.let { saved ->
            Spacer(Modifier.height(10.dp))
            LobbyCard(
                step = "▶",
                title = tr("CONTINUE", "VERDER SPELEN"),
                name = tr("Resume saved table", "Hervat bewaarde tafel"),
                sub = if (saved.targetDeals > 0)
                    tr("Deal ${saved.dealsPlayed}/${saved.targetDeals} · ${signedInt(saved.myScore)} pts",
                        "Deel ${saved.dealsPlayed}/${saved.targetDeals} · ${signedInt(saved.myScore)} ptn")
                else
                    tr("${saved.dealsPlayed} deals played · ${signedInt(saved.myScore)} pts",
                        "${saved.dealsPlayed} gespeeld · ${signedInt(saved.myScore)} ptn"),
                onClick = { c.resume() },
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ModeButton(
                title = tr("Open Table", "Vrij Spel"),
                sub = tr("Play as many deals\nas you like", "Speel zoveel deeltjes\nals je wilt"),
                modifier = Modifier.weight(1f),
                onClick = { c.start(numDeals = 0) },
            )
            ModeButton(
                title = tr("12 Deals", "12 Deeltjes"),
                sub = tr("Short tournament\nzero-sum session", "Korte sessie met\neindklassement"),
                modifier = Modifier.weight(1f),
                onClick = { c.start(numDeals = 12) },
            )
        }

        // Quick Kleurenwiezen guide & reference shortcuts
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickLinkButton(tr("Tutorial", "Uitleg"), Modifier.weight(1f), onOpenTutorial)
            QuickLinkButton(tr("Rules", "Spelregels"), Modifier.weight(1f), onOpenRules)
            QuickLinkButton(tr("Score Sheet", "Punten"), Modifier.weight(1f), onOpenScoreSheet)
        }

        Spacer(Modifier.height(14.dp))
        // Bot strength (ISMCTS cardplayer)
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Text(tr("Bot strength (ISMCTS)", "Sterkte bots (ISMCTS)"), color = Ink, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val labels = listOf(
                    tr("Easy", "Makkelijk"),
                    tr("Normal", "Normaal"),
                    tr("Strong", "Sterk"),
                )
                labels.forEachIndexed { i, lbl ->
                    ChoiceChip(lbl, selected = c.level == i, onClick = { c.setBotLevel(i) })
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        ThemePicker(selectedId = c.theme.id, choose = c::chooseTheme)

        Spacer(Modifier.height(12.dp))
        // Language & table options
        FlowRow(
            Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip("Nederlands", selected = !c.english, onClick = { c.setEnglishLanguage(false) })
            ChoiceChip("English", selected = c.english, onClick = { c.setEnglishLanguage(true) })
            ChoiceChip(
                tr("4-color deck", "4-kleuren"),
                selected = c.fourColor,
                onClick = { c.setFourColorDeck(!c.fourColor) },
            )
            ChoiceChip(
                tr("Reactions", "Reacties"),
                selected = c.smileys,
                onClick = { c.setSmileysEnabled(!c.smileys) },
            )
        }

        Spacer(Modifier.height(14.dp))
        KwStatsSummary(
            stats = c.stats,
            recentDeals = c.recentDeals,
            onOpenFull = onOpenStats,
        )

        Spacer(Modifier.height(10.dp))
        Text(
            tr(
                "Card play: ISMCTS (120 / 500 / 1600) · Bidding: Rule",
                "Kaartspel: ISMCTS (120 / 500 / 1600) · Bieden: Basis",
            ),
            color = InkDim.copy(alpha = 0.6f),
            fontSize = 10.sp,
        )
    }

    if (profileDialog) {
        ProfileDialog(
            profiles = c.profiles,
            activeId = c.activeProfileId,
            close = { profileDialog = false },
            select = c::selectProfile,
            create = c::createProfile,
            rename = c::renameProfile,
            delete = c::deleteProfile,
        )
    }
}

@Composable
private fun QuickLinkButton(label: String, modifier: Modifier, onClick: () -> Unit) = Surface(
    modifier = modifier.clickable(onClick = onClick),
    shape = RoundedCornerShape(12.dp),
    color = Panel,
    border = BorderStroke(1.dp, Gold.copy(alpha = 0.45f)),
) {
    Text(
        label,
        color = GoldBright,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
    )
}

// ---------------------------------------------------------------- table ----

@Composable
private fun GameScreen(
    c: KwController,
    onOpenScoreSheet: (Int) -> Unit,
    onOpenRules: () -> Unit,
    onOpenTutorial: () -> Unit,
) {
    val v = c.view ?: return
    var menuOpen by remember { mutableStateOf(false) }
    var lastTrickDialog by remember { mutableStateOf(false) }
    var auctionLogDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        // Top HUD bar: navigation, clickable contract/bid log, 1-tap Score Sheet shortcut, hint & menu
        TopBar(
            c = c,
            v = v,
            onMenu = { menuOpen = true },
            onLastTrick = { lastTrickDialog = true },
            onAuctionLog = { auctionLogDialog = true },
            onScoreSheet = { onOpenScoreSheet(0) },
            menuContent = {
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(tr("Score Sheet & Ladder", "Puntenrooster & Scoreblad")) },
                        onClick = { onOpenScoreSheet(0); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Auction Log", "Biedverloop")) },
                        onClick = { auctionLogDialog = true; menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Rules", "Spelregels")) },
                        onClick = { onOpenRules(); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Interactive Tutorial", "Interactieve Uitleg")) },
                        onClick = { onOpenTutorial(); menuOpen = false },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Text(tr(
                                if (c.fourColor) "2-color deck" else "4-color deck",
                                if (c.fourColor) "2-kleuren spel" else "4-kleuren spel",
                            ))
                        },
                        onClick = { c.setFourColorDeck(!c.fourColor); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(tr(
                                if (c.smileys) "Mute reactions" else "Enable reactions",
                                if (c.smileys) "Verberg reacties" else "Toon reacties",
                            ))
                        },
                        onClick = { c.setSmileysEnabled(!c.smileys); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(tr(
                                if (c.showOpenCards) "Hide open cards" else "Show open cards",
                                if (c.showOpenCards) "Verberg open kaarten" else "Toon open kaarten",
                            ))
                        },
                        onClick = { c.toggleOpenCards(); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(tr(
                                if (c.animations) "Faster pace" else "Normal pace",
                                if (c.animations) "Sneller spelen" else "Rustiger tempo",
                            ))
                        },
                        onClick = { c.setAnimationsEnabled(!c.animations); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = { Text(if (c.english) "Nederlands" else "English") },
                        onClick = { c.setEnglishLanguage(!c.english); menuOpen = false },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(tr("New deal", "Nieuw spel")) },
                        onClick = { c.start(v.targetDeals); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Back to lobby", "Naar lobby")) },
                        onClick = { c.lobby(); menuOpen = false },
                    )
                }
            },
        )

        // Felt table with 4 seats, open misere racks, trick cards, and auction prompt
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)) {
            FeltTable(Modifier.fillMaxSize()) {
                if (c.theme.style == "cafe") TableDecor(cheers = c.cheers)

                val w = maxWidth
                val h = maxHeight
                val trickCardW = (minOf(w, h) * 0.17f).coerceIn(50.dp, 82.dp)
                val trickCardH = trickCardW * 1.42f

                // Top seat (seat 2)
                SeatArea(
                    c = c,
                    v = v,
                    seat = 2,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                    bubbleTail = Tail.BottomStart,
                    horizontalOpenRack = true,
                )
                // Left seat (seat 1 — clockwise: South=0 -> West=1 -> North=2 -> East=3)
                SeatArea(
                    c = c,
                    v = v,
                    seat = 1,
                    modifier = Modifier.align(Alignment.CenterStart).offset(y = (-96).dp).padding(start = 6.dp),
                    bubbleTail = Tail.Start,
                    horizontalOpenRack = false,
                )
                // Right seat (seat 3)
                SeatArea(
                    c = c,
                    v = v,
                    seat = 3,
                    modifier = Modifier.align(Alignment.CenterEnd).offset(y = (-96).dp).padding(end = 6.dp),
                    bubbleTail = Tail.BottomEnd,
                    horizontalOpenRack = false,
                )

                // Center: played trick cards OR auction prompt
                if (c.asking == KwPhase.AUCTION || c.asking == KwPhase.TROEL_CHOICE) {
                    Box(Modifier.align(Alignment.Center).padding(horizontal = 10.dp).zIndex(5f)) {
                        AuctionPrompt(c, v)
                    }
                } else if (c.trickCards.isNotEmpty()) {
                    TrickCenter(
                        cards = c.trickCards,
                        seats = c.trickSeats,
                        fourColor = c.fourColor,
                        cardW = trickCardW,
                        cardH = trickCardH,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    Surface(
                        modifier = Modifier.align(Alignment.Center),
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Black.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, Gold.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            c.statusText,
                            color = Ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                // South (you) status chips: dealer pill, role, live trick-target progress, auction bubble
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (v.dealer == 0) DealerPill()
                    seatRoleLabel(v, 0)?.let { (lbl, col) -> Chip(lbl, col) }
                    if (v.phase == KwPhase.PLAY) {
                        trickTargetChip(v)?.let { (lbl, col) -> Chip(lbl, col) }
                    }
                    c.bubbles[0]?.let { b ->
                        SpeechBubble(b.text, b.suit?.let { suitTint(engineSuit(it)) } ?: Wood, tail = null)
                    }
                }
            }

            // Deal finished overlay
            if (c.dealOver) {
                DealResultOverlay(
                    c = c,
                    v = v,
                    onOpenScorepad = { onOpenScoreSheet(1) },
                )
            }
        }

        // Discard prompt banner for Small Misere
        if (c.asking == KwPhase.DISCARD) {
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                shape = RoundedCornerShape(10.dp),
                color = Panel.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, GoldBright),
            ) {
                Text(
                    tr("Small Misère: tap 1 card to discard face-down", "Kleine miserie: tik 1 kaart om blind weg te leggen"),
                    color = GoldBright,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 5.dp, horizontal = 8.dp),
                )
            }
        }

        // Human 13-card hand bar
        PlayerHandBar(c, v)
    }

    if (auctionLogDialog) {
        AuctionHistoryDialog(
            v = v,
            seatName = c::seatName,
            onDismiss = { auctionLogDialog = false },
        )
    }

    if (lastTrickDialog && c.lastTrickCards.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { lastTrickDialog = false },
            confirmButton = { TextButton(onClick = { lastTrickDialog = false }) { Text(tr("Close", "Sluiten")) } },
            title = { Text(tr("Last trick", "Vorige slag")) },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    c.lastTrickCards.zip(c.lastTrickSeats).forEach { (card, seat) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(c.seatName(seat), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            CardFace(card, c.fourColor, Modifier, 52.dp, 74.dp, small = true)
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun TopBar(
    c: KwController,
    v: KwView,
    onMenu: () -> Unit,
    onLastTrick: () -> Unit,
    onAuctionLog: () -> Unit,
    onScoreSheet: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.42f),
        border = BorderStroke(0.5.dp, Gold.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = c::lobby, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                    Text("‹ " + tr("Lobby", "Lobby"), color = GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(3.dp))
                // Clickable Contract / Standing Bid chip -> opens Auction Log
                val headerContract = when {
                    v.contract.kind != KwContractKind.NONE -> v.contract.displayLabel()
                    else -> standingBidLabel(v.highestKind, v.highestLevel, v.highestSuit)
                }
                Box(Modifier.clickable(onClick = onAuctionLog)) {
                    Chip(headerContract, GoldBright)
                }
                Spacer(Modifier.weight(1f))
                // Handy 1-tap Score Sheet overlay shortcut!
                Surface(
                    modifier = Modifier.clickable(onClick = onScoreSheet),
                    shape = RoundedCornerShape(8.dp),
                    color = Gold.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Gold.copy(alpha = 0.6f)),
                ) {
                    Text(
                        tr("Pts", "Punten"),
                        color = GoldBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (c.lastTrickCards.isNotEmpty()) {
                    TextButton(onClick = onLastTrick, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                        Text(tr("Last", "Vorige"), color = Ink, fontSize = 11.sp)
                    }
                }
                if (v.toMove == 0 && v.legal.size >= 2) {
                    TextButton(
                        onClick = c::requestHint,
                        enabled = !c.thinkingHint,
                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp),
                    ) {
                        Text(
                            if (c.thinkingHint) "…" else tr("Hint", "Tip"),
                            color = GoldBright,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Box {
                    TextButton(onClick = onMenu, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)) {
                        Text("☰", color = Ink, fontSize = 16.sp)
                    }
                    menuContent()
                }
            }
            // Compact 4-player cumulative zero-sum scoreboard (tapping opens Scorepad)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onScoreSheet)
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                for (s in 0..3) {
                    val sc = v.totalScores.getOrElse(s) { 0 }
                    val col = when {
                        sc > 0 -> PositiveGreen
                        sc < 0 -> NegativeRed
                        else -> InkDim
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            c.seatName(s) + ": ",
                            color = if (s == v.toMove) GoldBright else InkDim,
                            fontSize = 11.sp,
                            fontWeight = if (s == v.toMove) FontWeight.Bold else FontWeight.Normal,
                        )
                        Text(signedInt(sc), color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun trickTargetChip(v: KwView): Pair<String, Color>? {
    val c = v.contract
    if (c.kind == KwContractKind.NONE) return null
    val myTricks = v.tricksWon.getOrElse(0) { 0 }
    if (c.kind.isNegative) {
        if (!c.isDeclarerSide(0)) {
            return tr("$myTricks trk", "$myTricks sl") to InkDim
        }
        return if (c.kind == KwContractKind.PICCOLO) {
            when {
                myTricks == 1 -> tr("Piccolo 1/1 ✓", "Piccolo 1/1 ✓") to PositiveGreen
                myTricks > 1 -> tr("Busted ($myTricks)", "Nat ($myTricks)") to NegativeRed
                else -> tr("Piccolo 0/1", "Piccolo 0/1") to GoldBright
            }
        } else {
            if (myTricks == 0) tr("Safe (0)", "Veilig (0)") to PositiveGreen
            else tr("Busted ($myTricks)", "Nat ($myTricks)") to NegativeRed
        }
    }
    if (c.kind == KwContractKind.ACCEPT || c.kind == KwContractKind.TROEL) {
        val humanOnDecl = c.isDeclarerSide(0)
        val declTricks = (0..3).filter { c.isDeclarerSide(it) }.sumOf { v.tricksWon.getOrElse(it) { 0 } }
        val defTricks = (0..3).filter { !c.isDeclarerSide(it) }.sumOf { v.tricksWon.getOrElse(it) { 0 } }
        return if (humanOnDecl) {
            val col = if (declTricks >= c.level) PositiveGreen else GoldBright
            tr("Team $declTricks/${c.level}", "Samen $declTricks/${c.level}") to col
        } else {
            val need = 14 - c.level
            val col = if (defTricks >= need) PositiveGreen else GoldBright
            tr("Def. $defTricks/$need", "Tegen $defTricks/$need") to col
        }
    }
    // 1v3 Trump (Solo, Abondance, Solo Slam)
    val declTricks = v.tricksWon.getOrElse(c.declarer) { 0 }
    return if (c.declarer == 0) {
        val col = if (declTricks >= c.level) PositiveGreen else GoldBright
        tr("$declTricks/${c.level} trk", "$declTricks/${c.level} sl") to col
    } else {
        val defTricks = (0..3).filter { it != c.declarer }.sumOf { v.tricksWon.getOrElse(it) { 0 } }
        val need = 14 - c.level
        val col = if (defTricks >= need) PositiveGreen else GoldBright
        tr("Def. $defTricks/$need", "Tegen $defTricks/$need") to col
    }
}

@Composable
private fun seatRoleLabel(v: KwView, seat: Int): Pair<String, Color>? {
    val c = v.contract
    if (c.kind == KwContractKind.NONE) {
        if (v.hasTroel && (seat == v.troelCaller || seat == v.troelPartner)) {
            return (if (seat == v.troelCaller) "Troel" else tr("With Troel", "Mee Troel")) to GoldBright
        }
        return null
    }
    if (c.kind == KwContractKind.ACCEPT || c.kind == KwContractKind.TROEL) {
        val humanOnDecl = c.isDeclarerSide(0)
        val sameTeamAsHuman = c.isDeclarerSide(seat) == humanOnDecl
        return when {
            seat != 0 && sameTeamAsHuman -> tr("Partner", "Partner") to PartnerTeal
            c.isDeclarerSide(seat) -> tr("Decl.", "Speler") to GoldBright
            else -> null
        }
    }
    if (c.kind.isNegative) {
        if (c.isDeclarerSide(seat)) {
            val won = v.tricksWon.getOrElse(seat) { 0 }
            val busted = if (c.kind == KwContractKind.PICCOLO) won >= 2 else won >= 1
            val lbl = if (c.kind == KwContractKind.PICCOLO) "Piccolo" else tr("Misère", "Miserie")
            return (if (busted) "$lbl ✗" else lbl) to (if (busted) NegativeRed else GoldBright)
        }
        return null
    }
    return if (seat == c.declarer) "Solo" to GoldBright else null
}

@Composable
private fun SeatArea(
    c: KwController,
    v: KwView,
    seat: Int,
    modifier: Modifier,
    bubbleTail: Tail,
    horizontalOpenRack: Boolean,
) {
    val isTurn = v.toMove == seat && !c.dealOver
    val openMask = v.visibleHands.getOrElse(seat) { 0L }
    val openCards = when {
        openMask != 0L -> sortHand(maskToCards(openMask), null)
        c.showOpenCards -> c.debugHands.getOrElse(seat) { emptyList() }
        else -> emptyList()
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedReactionBubble(c.reactions[seat])
        c.bubbles[seat]?.let { b ->
            SpeechBubble(b.text, b.suit?.let { suitTint(engineSuit(it)) } ?: Wood, tail = bubbleTail)
            Spacer(Modifier.height(4.dp))
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.Black.copy(alpha = if (isTurn) 0.65f else 0.40f),
            border = BorderStroke(if (isTurn) 2.dp else 1.dp, if (isTurn) GoldBright else Gold.copy(alpha = 0.4f)),
        ) {
            Row(
                Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (v.dealer == seat) DealerBadge()
                Text(
                    c.seatName(seat),
                    color = if (isTurn) GoldBright else Ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (v.phase == KwPhase.PLAY) {
                    Text("${v.tricksWon.getOrElse(seat) { 0 }}", color = GoldBright, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        seatRoleLabel(v, seat)?.let { (lbl, col) ->
            Spacer(Modifier.height(2.dp))
            Chip(lbl, col)
        }
        Spacer(Modifier.height(3.dp))
        if (openCards.isNotEmpty()) {
            val cw = if (horizontalOpenRack) 34.dp else 30.dp
            val ch = cw * 1.40f
            val overlap = (-14).dp
            if (horizontalOpenRack) {
                Row(horizontalArrangement = Arrangement.spacedBy(overlap)) {
                    openCards.forEach { card -> CardFace(card, c.fourColor, Modifier, cw, ch, small = true) }
                }
            } else {
                val mid = (openCards.size + 1) / 2
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(horizontalArrangement = Arrangement.spacedBy(overlap)) {
                        openCards.take(mid).forEach { card -> CardFace(card, c.fourColor, Modifier, cw, ch, small = true) }
                    }
                    if (mid < openCards.size) {
                        Row(horizontalArrangement = Arrangement.spacedBy(overlap)) {
                            openCards.drop(mid).forEach { card -> CardFace(card, c.fourColor, Modifier, cw, ch, small = true) }
                        }
                    }
                }
            }
        } else {
            val cnt = c.handCounts.getOrElse(seat) { 0 }
            if (cnt > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CardBack(Modifier, 22.dp, 31.dp)
                    Text("$cnt", color = InkDim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TrickCenter(
    cards: List<Int>,
    seats: List<Int>,
    fourColor: Boolean,
    cardW: Dp,
    cardH: Dp,
    modifier: Modifier,
) {
    Box(modifier.size(cardW * 2.7f, cardH * 2.0f), contentAlignment = Alignment.Center) {
        cards.zip(seats).forEachIndexed { idx, (card, seat) ->
            val dx = when (seat) { 1 -> -cardW * 0.65f; 3 -> cardW * 0.65f; else -> 0.dp }
            val dy = when (seat) { 2 -> -cardH * 0.38f; 0 -> cardH * 0.38f; else -> 0.dp }
            CardFace(
                card = card,
                fourColor = fourColor,
                modifier = Modifier.offset(dx, dy).zIndex(idx.toFloat()),
                width = cardW,
                height = cardH,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuctionPrompt(c: KwController, v: KwView) {
    var showHighSpecials by remember { mutableStateOf(false) }
    val legal = c.legal
    val title = if (v.phase == KwPhase.TROEL_CHOICE) tr("TROEL TRUMP", "TROEL TROEF") else tr("YOUR BID", "JOUW BOD")
    val sub = if (v.hasTroel && v.phase == KwPhase.AUCTION) {
        tr("Troel announced — pass or overbid", "Troel aangekondigd — pas of overbied")
    } else ""

    val primaryBids = legal.filter { a ->
        a == KW_ACT_PASS || a == KW_ACT_WAIT || a == KW_ACT_PASS_PAROLE ||
            a in KW_ACT_PROPOSE_BASE until KW_ACT_PROPOSE_BASE + 4 ||
            a in KW_ACT_ACCEPT_BASE until KW_ACT_ACCEPT_BASE + 4 ||
            a in KW_ACT_SOLO_BASE until KW_ACT_SOLO_BASE + 4 ||
            a == KW_ACT_TROEL_KEEP ||
            a in KW_ACT_TROEL_SWITCH_BASE until KW_ACT_TROEL_SWITCH_BASE + 4
    }
    val miserieBids = legal.filter { a ->
        a == KW_ACT_SMALL_MISERIE || a == KW_ACT_PICCOLO || a == KW_ACT_GRAND_MISERIE || a == KW_ACT_OPEN_MISERIE
    }
    val highBids = legal.filter { a ->
        a in KW_ACT_ABONDANCE_BASE until KW_ACT_SOLO_SLAM_BASE + 4
    }

    FloatingPrompt(title = title, sub = sub) {
        Column(
            Modifier.widthIn(max = 286.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (primaryBids.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    primaryBids.forEach { act -> BidActionButton(c, act) }
                }
            }
            if (miserieBids.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    miserieBids.forEach { act -> BidActionButton(c, act) }
                }
            }
            if (highBids.isNotEmpty()) {
                TextButton(
                    onClick = { showHighSpecials = !showHighSpecials },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        if (showHighSpecials) tr("Hide Abondance / Slam ▲", "Verberg Abondance / Soloslim ▲")
                        else tr("Abondance / Solo Slam (${highBids.size}) ▼", "Abondance / Soloslim (${highBids.size}) ▼"),
                        color = GoldBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (showHighSpecials) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        highBids.forEach { act -> BidActionButton(c, act) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BidActionButton(c: KwController, action: Int) {
    val isHintPick = c.hintPick == action
    val hintVal = c.hints[action]
    val suit = actionSuit(action)
    val label = actionLabel(action)
    val textColor = when {
        isHintPick -> Wood
        suit != null -> suitTint(suit, c.fourColor, onDark = true)
        action == KW_ACT_PASS -> InkDim
        else -> Ink
    }
    val bg = when {
        isHintPick -> GoldBright
        action == KW_ACT_PASS -> Color.White.copy(alpha = 0.08f)
        else -> Gold.copy(alpha = 0.16f)
    }
    Surface(
        modifier = Modifier.clickable { c.humanAct(action) },
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(if (isHintPick) 2.dp else 1.dp, if (isHintPick) GoldBright else Gold.copy(alpha = 0.55f)),
    ) {
        Column(
            Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (hintVal != null) {
                Text(
                    (if (hintVal >= 0) "+" else "") + formatFixed(hintVal, 1),
                    color = if (isHintPick) Wood else GoldBright,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun PlayerHandBar(c: KwController, v: KwView) {
    val cards = c.hand
    val canTapCard = (c.asking == KwPhase.PLAY || c.asking == KwPhase.DISCARD)
    val legalSet = if (canTapCard) c.legal.toSet() else emptySet()

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (cards.isEmpty()) {
            Spacer(Modifier.height(82.dp))
            return@BoxWithConstraints
        }
        val n = cards.size
        val cardW = (maxWidth / 7.2f).coerceIn(48.dp, 76.dp)
        val cardH = cardW * 1.42f
        val maxSpan = (maxWidth - cardW).coerceAtLeast(0.dp)
        val step = if (n > 1) minOf(cardW * 0.72f, maxSpan / (n - 1)) else 0.dp
        val totalW = cardW + step * (n - 1)

        Box(Modifier.width(totalW).height(cardH + 20.dp)) {
            cards.forEachIndexed { idx, card ->
                val playable = canTapCard && card in legalSet
                val isPick = c.hintPick == card
                val hintVal = c.hints[card]
                val lift = when {
                    isPick -> (-14).dp
                    playable -> (-8).dp
                    else -> 0.dp
                }
                Box(Modifier.offset(x = step * idx, y = 14.dp + lift).zIndex(idx.toFloat())) {
                    CardFace(
                        card = card,
                        fourColor = c.fourColor,
                        modifier = Modifier,
                        width = cardW,
                        height = cardH,
                        enabled = !canTapCard || playable,
                        recommended = isPick,
                        glow = playable,
                        onClick = if (playable) ({ c.humanAct(card) }) else null,
                    )
                    if (hintVal != null && playable) {
                        Surface(
                            modifier = Modifier.align(Alignment.TopCenter).offset(y = (-12).dp),
                            shape = RoundedCornerShape(6.dp),
                            color = if (isPick) GoldBright else Panel,
                            border = BorderStroke(1.dp, Gold),
                        ) {
                            Text(
                                (if (hintVal >= 0) "+" else "") + formatFixed(hintVal, 1),
                                color = if (isPick) Wood else GoldBright,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DealResultOverlay(
    c: KwController,
    v: KwView,
    onOpenScorepad: () -> Unit,
) {
    val title = if (v.sessionFinished) tr("SESSION COMPLETE", "SESSIE AFGELOPEN") else v.contract.displayLabel().uppercase()
    val sub = if (v.contract.kind == KwContractKind.NONE) {
        tr("Everyone passed — same dealer deals again", "Rondpas — dezelfde deler deelt opnieuw")
    } else {
        tr("Deal #${v.dealsPlayed} zero-sum results", "Resultaat deel #${v.dealsPlayed}")
    }

    Overlay(title = title, sub = sub) {
        for (s in 0..3) {
            val dSc = v.dealScores.getOrElse(s) { 0 }
            val tSc = v.totalScores.getOrElse(s) { 0 }
            val trk = v.tricksWon.getOrElse(s) { 0 }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(c.seatName(s), color = if (s == 0) GoldBright else Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (v.contract.kind != KwContractKind.NONE) {
                    Text(tr("$trk trk", "$trk sl"), color = InkDim, fontSize = 12.sp, modifier = Modifier.width(46.dp), textAlign = TextAlign.End)
                }
                Text(
                    signedInt(dSc),
                    color = when { dSc > 0 -> PositiveGreen; dSc < 0 -> NegativeRed; else -> InkDim },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(50.dp),
                    textAlign = TextAlign.End,
                )
                Text(
                    "(${signedInt(tSc)})",
                    color = InkDim,
                    fontSize = 12.sp,
                    modifier = Modifier.width(58.dp),
                    textAlign = TextAlign.End,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (c.sessionRows.isNotEmpty()) {
                TextButton(onClick = onOpenScorepad) {
                    Text(tr("Scorepad", "Scoreblad"), color = GoldBright, fontWeight = FontWeight.Bold)
                }
            }
            if (v.sessionFinished) {
                Button(
                    onClick = { c.start(v.targetDeals) },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Wood),
                ) { Text(tr("Play again", "Opnieuw spelen"), fontWeight = FontWeight.Bold) }
                TextButton(onClick = c::lobby) { Text(tr("Lobby", "Lobby"), color = Ink) }
            } else {
                Button(
                    onClick = c::nextDeal,
                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Wood),
                ) { Text(tr("Next deal", "Volgend deel"), fontWeight = FontWeight.Bold) }
            }
        }
    }
}

private fun signedInt(x: Int): String = if (x > 0) "+$x" else "$x"
