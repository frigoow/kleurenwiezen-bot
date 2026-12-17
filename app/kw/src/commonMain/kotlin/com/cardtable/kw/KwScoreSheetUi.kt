package com.cardtable.kw

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.zIndex
import com.cardtable.platform.ChoiceChip
import com.cardtable.platform.Gold
import com.cardtable.platform.GoldBright
import com.cardtable.platform.Ink
import com.cardtable.platform.InkDim
import com.cardtable.platform.Panel
import com.cardtable.platform.Suit
import com.cardtable.platform.suitSymbol
import com.cardtable.platform.suitTint
import com.cardtable.platform.tr

private val SheetGreen = Color(0xFF7BE09B)
private val SheetRed = Color(0xFFE07A6E)

/** One rung on Pagat's 20-step ascending Kleurenwiezen contract ladder. */
data class LadderRung(
    val rankIndex: Int,
    val kind: KwContractKind,
    val level: Int,
    val nameEn: String,
    val nameNl: String,
    val modeTag: String,
    val base: Int,
    val overEn: String,
    val overNl: String,
    val underEn: String,
    val underNl: String,
)

val KW_LADDER: List<LadderRung> = listOf(
    LadderRung(1, KwContractKind.ACCEPT, 8, "Accept 8", "Samen 8", "2v2", 8, "+3/trk (13→30)", "+3/sl (13→30)", "+3/under", "+3/ondersl."),
    LadderRung(2, KwContractKind.SOLO, 5, "Solo 5", "Solo 5", "1v3", 3, "+1/trk (max 6)", "+1/sl (max 6)", "+1/under", "+1/ondersl."),
    LadderRung(3, KwContractKind.ACCEPT, 9, "Accept 9", "Samen 9", "2v2", 11, "+3/trk (13→30)", "+3/sl (13→30)", "+3/under", "+3/ondersl."),
    LadderRung(4, KwContractKind.SOLO, 6, "Solo 6", "Solo 6", "1v3", 4, "+1/trk (max 6)", "+1/sl (max 6)", "+1/under", "+1/ondersl."),
    LadderRung(5, KwContractKind.ACCEPT, 10, "Accept 10", "Samen 10", "2v2", 14, "+3/trk (13→30)", "+3/sl (13→30)", "+3/under", "+3/ondersl."),
    LadderRung(6, KwContractKind.SOLO, 7, "Solo 7", "Solo 7", "1v3", 5, "+1/trk (max 6)", "+1/sl (max 6)", "+1/under", "+1/ondersl."),
    LadderRung(7, KwContractKind.ACCEPT, 11, "Accept 11", "Samen 11", "2v2", 17, "+3/trk (13→30)", "+3/sl (13→30)", "+3/under", "+3/ondersl."),
    LadderRung(8, KwContractKind.SMALL_MISERIE, 0, "Small Misère", "Kleine miserie", "NT*", 6, "0/12 (1 disc.)", "0/12 (1 weg)", "fixed", "vast"),
    LadderRung(9, KwContractKind.ACCEPT, 12, "Accept 12", "Samen 12", "2v2", 20, "13→30", "13→30", "+3/under", "+3/ondersl."),
    LadderRung(10, KwContractKind.SOLO, 8, "Solo 8", "Solo 8", "1v3", 7, "—", "—", "+1/under", "+1/ondersl."),
    LadderRung(11, KwContractKind.PICCOLO, 1, "Piccolo", "Piccolo", "NT*", 8, "exact 1 trk", "exact 1 slag", "fixed", "vast"),
    LadderRung(12, KwContractKind.ACCEPT, 13, "Accept 13", "Samen 13", "2v2", 30, "—", "—", "+3/under", "+3/ondersl."),
    LadderRung(13, KwContractKind.ABONDANCE, 9, "Abondance 9", "Abondance 9", "1v3", 10, "lead; fixed", "komt uit; vast", "fixed", "vast"),
    LadderRung(14, KwContractKind.TROEL, 8, "Troel (8/9)", "Troel (8/9)", "2v2", 16, "13→30", "13→30", "fixed", "vast"),
    LadderRung(15, KwContractKind.GRAND_MISERIE, 0, "Grand Misère", "Grote miserie", "NT*", 12, "0/13 trk", "0/13 sl", "fixed", "vast"),
    LadderRung(16, KwContractKind.ABONDANCE, 10, "Abondance 10", "Abondance 10", "1v3", 15, "lead; fixed", "komt uit; vast", "fixed", "vast"),
    LadderRung(17, KwContractKind.ABONDANCE, 11, "Abondance 11", "Abondance 11", "1v3", 20, "lead; fixed", "komt uit; vast", "fixed", "vast"),
    LadderRung(18, KwContractKind.OPEN_MISERIE, 0, "Open Misère", "Blote miserie", "NT*", 24, "open after T1", "open na sl. 1", "fixed", "vast"),
    LadderRung(19, KwContractKind.ABONDANCE, 12, "Abondance 12", "Abondance 12", "1v3", 30, "lead; fixed", "komt uit; vast", "fixed", "vast"),
    LadderRung(20, KwContractKind.SOLO_SLAM, 13, "Solo Slam", "Soloslim", "1v3", 60, "all 13 trk", "alle 13 sl.", "fixed", "vast"),
)

/** One completed deal line on the live session paper scorepad. */
data class SessionDealRow(
    val dealNo: Int,
    val contractLabel: String,
    val dealScores: List<Int>,
    val totalScores: List<Int>,
)

private fun activeRungIndex(kind: KwContractKind, level: Int): Int {
    if (kind == KwContractKind.NONE) return 0
    if (kind == KwContractKind.TROEL) return 14
    return KW_LADDER.firstOrNull { it.kind == kind && (it.level == level || kind.isNegative || kind == KwContractKind.SOLO_SLAM) }
        ?.rankIndex ?: 0
}

/**
 * Quick overlay shortcut accessible with 1 tap from the game HUD or Lobby:
 *   - Tab 1 ("Payouts" / "Puntenrooster"): full 20-rung ascending contract ladder with live
 *     highlight of the standing bid / active contract, suit tiebreak strip, and 2v2 vs 1v3 payout guide.
 *   - Tab 2 ("Scorepad" / "Scoreblad"): live 4-column deal-by-deal paper score sheet for the current session.
 */
@Composable
fun ScoreSheetOverlay(
    currentKind: KwContractKind,
    currentLevel: Int,
    currentSuit: Int,
    seatNames: List<String>,
    sessionRows: List<SessionDealRow>,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableStateOf(if (initialTab == 1 && sessionRows.isNotEmpty()) 1 else 0) }
    val activeRank = activeRungIndex(currentKind, currentLevel)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(30f)
            .background(Color(0xCC000000))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 520.dp)
                .fillMaxHeight(0.86f)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                ),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF141822),
            border = BorderStroke(1.5.dp, Gold.copy(alpha = 0.85f)),
            shadowElevation = 18.dp,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Panel.copy(alpha = 0.88f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                // Header
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr("SCORE SHEET & LADDER", "PUNTENROOSTER & VOLGORDE"),
                            color = GoldBright,
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp,
                            letterSpacing = 1.2.sp,
                        )
                        Text(
                            tr("Lowest to highest · zero-sum per deal", "Van laag naar hoog · nulsom per deel"),
                            color = InkDim,
                            fontSize = 10.sp,
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text(tr("Close", "Sluiten"), color = GoldBright, fontWeight = FontWeight.Bold)
                    }
                }

                // Tabs (if session has deals, allow flipping between Payout Ladder & Paper Scorepad)
                if (sessionRows.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(tr("Payouts & Ladder", "Puntenrooster"), selected = tab == 0, onClick = { tab = 0 })
                        ChoiceChip(
                            tr("Scorepad (${sessionRows.size})", "Scoreblad (${sessionRows.size})"),
                            selected = tab == 1,
                            onClick = { tab = 1 },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (tab == 0) {
                    // Suit bidding order strip: Hearts > Diamonds > Clubs > Spades
                    SuitPriorityStrip(highlightSuit = if (currentSuit in 0..3) currentSuit else -1)
                    Spacer(Modifier.height(6.dp))

                    // Zero-sum legend
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.28f),
                    ) {
                        Text(
                            tr(
                                "2v2: winners +P each, losers −P each.   1v3 / NT*: declarer ±3P, each opponent ∓P.   *Multiple Misère/Piccolo scored independently.",
                                "2v2: winnaars +P elk, verliezers −P elk.   1v3 / ZT*: speler ±3P, elke tegenspeler ∓P.   *Meerdere miseries/piccolo's apart geteld.",
                            ),
                            color = InkDim,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))

                    // Column headers
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                        Text("#", color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(20.dp))
                        Text(tr("Contract", "Spel"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.3f))
                        Text(tr("Type", "Type"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp), textAlign = TextAlign.Center)
                        Text(tr("Base", "Basis"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(46.dp), textAlign = TextAlign.End)
                        Text(tr("Over / Notes", "Over / Extra"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.1f), textAlign = TextAlign.End)
                    }
                    HorizontalDivider(color = Gold.copy(alpha = 0.35f))

                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        KW_LADDER.forEach { rung ->
                            val isCurrent = activeRank > 0 && rung.rankIndex == activeRank
                            val isBelow = activeRank > 0 && rung.rankIndex < activeRank
                            val rowBg = when {
                                isCurrent -> GoldBright.copy(alpha = 0.22f)
                                rung.rankIndex % 2 == 0 -> Color.White.copy(alpha = 0.03f)
                                else -> Color.Transparent
                            }
                            val textCol = when {
                                isCurrent -> GoldBright
                                isBelow -> InkDim.copy(alpha = 0.55f)
                                else -> Ink
                            }
                            val valCol = when {
                                isCurrent -> GoldBright
                                isBelow -> InkDim.copy(alpha = 0.55f)
                                else -> SheetGreen
                            }
                            val payoutText = if (rung.modeTag == "2v2") "${rung.base}" else "${rung.base} (×3)"
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(rowBg, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 4.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${rung.rankIndex}", color = InkDim, fontSize = 10.sp, modifier = Modifier.width(20.dp))
                                Text(
                                    tr(rung.nameEn, rung.nameNl) + if (isCurrent) " ◀" else "",
                                    color = textCol,
                                    fontSize = 12.sp,
                                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    modifier = Modifier.weight(1.3f),
                                )
                                Text(
                                    if (rung.modeTag == "NT*") tr("NT*", "ZT*") else rung.modeTag,
                                    color = InkDim,
                                    fontSize = 10.sp,
                                    modifier = Modifier.width(34.dp),
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    payoutText,
                                    color = valCol,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(46.dp),
                                    textAlign = TextAlign.End,
                                )
                                Text(
                                    tr(rung.overEn, rung.overNl),
                                    color = if (isCurrent) Ink else InkDim,
                                    fontSize = 10.sp,
                                    modifier = Modifier.weight(1.1f),
                                    textAlign = TextAlign.End,
                                )
                            }
                        }
                    }
                } else {
                    // Live session 4-column paper scorepad
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text("#", color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Text(tr("Contract", "Spel"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.3f))
                        for (s in 0..3) {
                            Text(
                                seatNames.getOrElse(s) { "P$s" }.take(6),
                                color = if (s == 0) GoldBright else InkDim,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(0.7f),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                    HorizontalDivider(color = Gold.copy(alpha = 0.4f))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        sessionRows.forEach { row ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${row.dealNo}", color = InkDim, fontSize = 11.sp, modifier = Modifier.width(24.dp))
                                Text(row.contractLabel, color = Ink, fontSize = 11.sp, modifier = Modifier.weight(1.3f))
                                for (s in 0..3) {
                                    val ds = row.dealScores.getOrElse(s) { 0 }
                                    val ts = row.totalScores.getOrElse(s) { 0 }
                                    Column(Modifier.weight(0.7f), horizontalAlignment = Alignment.End) {
                                        Text(
                                            (if (ds > 0) "+" else "") + "$ds",
                                            color = when { ds > 0 -> SheetGreen; ds < 0 -> SheetRed; else -> InkDim },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            (if (ts > 0) "+" else "") + "$ts",
                                            color = InkDim,
                                            fontSize = 9.sp,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SuitPriorityStrip(highlightSuit: Int = -1) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = Color.Black.copy(alpha = 0.30f),
        border = BorderStroke(0.8.dp, Gold.copy(alpha = 0.35f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr("Suits:", "Kleuren:"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            val ordered = listOf(
                3 to Pair(Suit.HEARTS, tr("Hearts", "Harten")),
                2 to Pair(Suit.DIAMONDS, tr("Diamonds", "Ruiten")),
                1 to Pair(Suit.CLUBS, tr("Clubs", "Klaveren")),
                0 to Pair(Suit.SPADES, tr("Spades", "Schoppen")),
            )
            ordered.forEachIndexed { idx, (engSuit, pair) ->
                val active = engSuit == highlightSuit
                Text(
                    "${suitSymbol(pair.first)} ${pair.second}",
                    color = if (active) GoldBright else suitTint(pair.first, onDark = true),
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Black else FontWeight.Bold,
                )
                if (idx < 3) Text(">", color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Dialog displaying the full chronological bidding history of the current deal. */
@Composable
fun AuctionHistoryDialog(
    v: KwView,
    seatName: (Int) -> String,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(30f)
            .background(Color(0xCC000000))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 380.dp)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                ),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF141822),
            border = BorderStroke(1.5.dp, Gold.copy(alpha = 0.8f)),
            shadowElevation = 16.dp,
        ) {
            Column(Modifier.background(Panel.copy(alpha = 0.88f)).padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr("AUCTION LOG", "BIEDVERLOOP"),
                        color = GoldBright,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text(tr("Close", "Sluiten"), color = GoldBright) }
                }
                if (v.hasTroel) {
                    Text(
                        tr(
                            "Stage 1: ${seatName(v.troelCaller)} announced ${if (v.troelRoyal) "Royal Troel (4 Aces)" else "Troel (3 Aces)"} with ${seatName(v.troelPartner)}",
                            "Fase 1: ${seatName(v.troelCaller)} meldde ${if (v.troelRoyal) "Troela (4 Azen)" else "Troel (3 Azen)"} met ${seatName(v.troelPartner)}",
                        ),
                        color = GoldBright,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                if (v.bidHistory.isEmpty()) {
                    Text(tr("No bids yet.", "Nog geen biedingen."), color = InkDim, fontSize = 12.sp)
                } else {
                    Column(Modifier.height(260.dp).verticalScroll(rememberScrollState())) {
                        v.bidHistory.forEachIndexed { idx, ev ->
                            val suit = actionSuit(ev.action)
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${idx + 1}.", color = InkDim, fontSize = 11.sp, modifier = Modifier.width(24.dp))
                                Text(
                                    seatName(ev.seat),
                                    color = if (ev.seat == 0) GoldBright else Ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(76.dp),
                                )
                                Text(
                                    actionLabel(ev.action, ev.level),
                                    color = suit?.let { suitTint(it, onDark = true) } ?: Ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Complete bilingual Kleurenwiezen Rules screen accessible from Lobby & in-game menu. */
@Composable
fun KwRulesScreen(
    english: Boolean = false,
    onToggleLanguage: (() -> Unit)? = null,
    onOpenScoreSheet: () -> Unit,
    onStartTutorial: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Text("‹ " + tr("Back", "Terug"), color = GoldBright, fontWeight = FontWeight.Bold)
            }
            Text(
                tr("KLEURENWIEZEN RULES", "SPELREGELS KLEURENWIEZEN"),
                color = GoldBright,
                fontWeight = FontWeight.Black,
                fontSize = 16.sp,
                letterSpacing = 1.5.sp,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onOpenScoreSheet) {
                Text(tr("Points", "Punten"), color = GoldBright, fontWeight = FontWeight.Bold)
            }
            if (onToggleLanguage != null) {
                TextButton(onClick = onToggleLanguage) {
                    Text(if (english) "NL" else "EN", color = Ink, fontWeight = FontWeight.Bold)
                }
            }
        }

        Column(
            Modifier.widthIn(max = 560.dp).weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SuitPriorityStrip()

            RuleCard(
                title = tr("1. Basics & Dynamic Alliances", "1. Basis & Dynamische Partners"),
                body = tr(
                    "4 players, standard 52-card deck (13 cards each, dealt clockwise). Cards rank A > K > Q > J > 10 > … > 2. Everyone plays for their own score, forming temporary 2v2 partnerships (even with a player sitting next to you!), 1v3 solo contracts, or independent Misère/Piccolo contracts each deal.",
                    "4 spelers, volledig spel van 52 kaarten (13 per speler, in wijzerzin gedeeld). Kaartvolgorde: A > H > D > B > 10 > … > 2. Iedereen speelt voor eigen rekening en vormt per deeltje tijdelijke 2-tegen-2 teams (ook met iemand naast jou!), 1-tegen-3 solo's of onafhankelijke miseries/piccolo's.",
                ),
            )
            RuleCard(
                title = tr("2. Stage 1 — Troel & Royal Troel", "2. Fase 1 — Troel & Troela"),
                body = tr(
                    "Holding 3 Aces requires announcing Troel: whoever holds the 4th Ace becomes your partner automatically (default trump = 4th Ace's suit, target 8 tricks, partner leads that Ace). Holding all 4 Aces (Royal Troel) calls the highest missing Heart. Partner may instead switch trump to another suit — target rises to 9 tricks and the Troel bidder leads the Ace of that trump suit. Only contracts higher than Troel (Grand Misère, Abondance 10+, Open Misère, Solo Slam) can overbid Troel.",
                    "Wie exact 3 azen heeft, meldt verplicht Troel: de bezitter van de 4e aas wordt automatisch partner (troef = kleur van de 4e aas, doel 8 slagen, partner komt uit met die aas). Bij 4 azen (Troela) wordt de hoogste ontbrekende hartenkaart geroepen. De partner mag ook een andere troef kiezen: dan is het doel 9 slagen en komt de troel-bieder uit met de troefaas. Enkel spellen hoger dan Troel (Grote miserie, Abondance 10+, Blote miserie, Soloslim) mogen overbieden.",
                ),
            )
            RuleCard(
                title = tr("3. Stage 2 & 3 — Bidding, Wait & Pass Parôle", "3. Fase 2 & 3 — Bieden, Wachten & Pass Parôle"),
                body = tr(
                    "• Pass: leaves the auction permanently.\n" +
                        "• Wait (first speaker only): skip turn 1 and reserve the right to accept a live proposal on turn 2 (or pass).\n" +
                        "• Ask (Proposal): name a trump suit (max 2× per suit) seeking a partner for 8+ tricks.\n" +
                        "• Join (Accept): accept a live proposal; the acceptor speaks for the pair at the minimum level needed to beat the standing bid (Hearts > Diamonds > Clubs > Spades).\n" +
                        "• Pass Parôle: at 11+ tricks, the acceptor may hand bidding control back to the original proposer.\n" +
                        "• Solo (5–8): allowed if your proposal went unaccepted, your partner broke the pair by passing, or no potential partner remains.\n" +
                        "• Abondance (9–12) & Solo Slam (13): may ONLY be bid on your very first turn (and raised in the same suit later).",
                    "• Pas: je verlaat de biedronde definitief.\n" +
                        "• Wachten (enkel eerste spreker): sla je 1e beurt over en ga in beurt 2 mee met een open vraag (of pas).\n" +
                        "• Vragen: stel een troefkleur voor (max 2× per kleur) om samen 8+ slagen te halen.\n" +
                        "• Meegaan: vorm een koppel; de meegaander biedt namens het paar op het minimum aantal slagen om het hoogste bod te overtroeven (♥ > ♦ > ♣ > ♠).\n" +
                        "• Pass Parôle: vanaf 11 slagen mag de meegaander het woord doorgeven aan de vrager.\n" +
                        "• Solo (5–8): mag als niemand meeging, je partner paste en het koppel brak, of niemand nog vrij is.\n" +
                        "• Abondance (9–12) & Soloslim (13): mogen ENKEL bij je allereerste beurt geboden worden (later verhogen in dezelfde kleur mag wel).",
                ),
            )
            RuleCard(
                title = tr("4. Misère & Piccolo (No Trump)", "4. Miserie & Piccolo (Zonder Troef)"),
                body = tr(
                    "• Small Misère: every player discards 1 card face-down, then play 12 tricks — declarer must win 0 tricks.\n" +
                        "• Piccolo: 13 tricks, no trump — declarer must win EXACTLY 1 trick.\n" +
                        "• Grand Misère: 13 tricks, no trump — declarer must win 0 tricks.\n" +
                        "• Open Misère: same as Grand Misère, but declarer lays their remaining 12 cards face-up after trick 1!\n" +
                        "Multiple players may bid the same negative contract simultaneously; each succeeds or fails independently.",
                    "• Kleine miserie: elke speler legt 1 kaart blind weg; daarna 12 slagen zonder troef — doel is 0 slagen.\n" +
                        "• Piccolo: 13 slagen zonder troef — doel is EXACT 1 slag.\n" +
                        "• Grote miserie: 13 slagen zonder troef — doel is 0 slagen.\n" +
                        "• Blote miserie: zoals grote miserie, maar na slag 1 legt de speler alle 12 resterende kaarten open op tafel!\n" +
                        "Meerdere spelers mogen tegelijk dezelfde miserie of piccolo spelen; ieder wordt afzonderlijk afgerekend.",
                ),
            )
            RuleCard(
                title = tr("5. Card Play & Leading", "5. Kaartspel & Uitkomen"),
                body = tr(
                    "You must follow the led suit if able. If void, you may play ANY card — unlike Manille or Belote, there is NO obligation to trump or overtrump! Highest trump wins, otherwise highest card of the led suit.\n" +
                        "Opening lead: dealer's left for Accept, Solo, Misère & Piccolo; declarer for Abondance & Solo Slam; partner's called card (8) or caller's trump Ace (9) for Troel.",
                    "Kleur volgen is altijd verplicht. Kan je niet volgen, dan mag je eender welke kaart spelen — anders dan bij Manille of Belote is er GEEN koop- of overtroefplicht! De hoogste troef wint, anders de hoogste kaart van de gevraagde kleur.\n" +
                        "Uitkomen: speler links van deler bij Samen, Solo, Miserie & Piccolo; bieder zelf bij Abondance & Soloslim; de opgeroepen kaart (8) of troefaas (9) bij Troel.",
                ),
            )
            RuleCard(
                title = tr("6. Zero-Sum Scoring", "6. Nulsom Puntentelling"),
                body = tr(
                    "Every deal sums to 0 across the 4 seats. In 2v2 contracts winners earn +P each and losers pay −P each. In 1v3 contracts the lone declarer wins +3P (each defender −P) or loses −3P (each defender +P). Failed Accept and Solo contracts count ALL undertricks, including the first (e.g. Solo 6 making 5 pays 4 + 1 = 5 per opponent). Tap 'Points' above for the full 20-rung table.",
                    "Elk deeltje telt op tot 0 over de 4 spelers. Bij 2v2 krijgen winnaars +P elk en verliezers −P elk. Bij 1v3 krijgt de speler +3P (elke tegenspeler −P) of verliest −3P (elke tegenspeler +P). Bij mislukte Samen of Solo telt ELKE onderslag mee, ook de eerste (bv. Solo 6 met 5 slagen kost 4 + 1 = 5 aan elke tegenspeler). Tik bovenaan op 'Punten' voor het volledige rooster.",
                ),
            )

            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            ) {
                ChoiceChip(tr("Open Score Sheet", "Open Puntenrooster"), selected = false, onClick = onOpenScoreSheet)
                ChoiceChip(tr("Interactive Tutorial ›", "Interactieve Uitleg ›"), selected = true, onClick = onStartTutorial)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun RuleCard(title: String, body: String) = Surface(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    color = Panel,
    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
) {
    Column(Modifier.padding(14.dp)) {
        Text(title, color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.height(5.dp))
        Text(body, color = Ink, fontSize = 12.sp, lineHeight = 17.sp)
    }
}
