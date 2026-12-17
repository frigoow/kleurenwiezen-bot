package com.cardtable.kw

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cardtable.platform.Gold
import com.cardtable.platform.GoldBright
import com.cardtable.platform.Ink
import com.cardtable.platform.InkDim
import com.cardtable.platform.Panel
import com.cardtable.platform.StatCell
import com.cardtable.platform.StatLine
import com.cardtable.platform.StatSection
import com.cardtable.platform.Stats
import com.cardtable.platform.Suit
import com.cardtable.platform.formatFixed
import com.cardtable.platform.suitSymbol
import com.cardtable.platform.suitTint
import com.cardtable.platform.tr

private val StatsGreen = Color(0xFF7BE09B)
private val StatsRed = Color(0xFFE07A6E)
private val StatsGold = Color(0xFFF0C75E)

/** Compact summary card shown in the Lobby; tapping opens the full [KwStatsScreen]. */
@Composable
fun KwStatsSummary(
    stats: Stats,
    recentDeals: List<KwDealRecord>,
    onOpenFull: () -> Unit,
) {
    val deals = stats["deals"]
    val won = stats["deals_won"]
    val net = stats["net_points"]

    Surface(
        modifier = Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clickable(onClick = onOpenFull),
        shape = RoundedCornerShape(14.dp),
        color = Panel,
        border = BorderStroke(1.dp, Gold.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr("STATISTICS", "STATISTIEKEN"),
                    color = InkDim,
                    fontSize = 10.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    tr("Full details ›", "Alle statistieken ›"),
                    color = GoldBright,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (deals == 0) {
                Text(
                    tr("No deals completed yet — play your first hand!", "Nog geen deeltjes gespeeld — speel je eerste spel!"),
                    color = InkDim,
                    fontSize = 12.sp,
                )
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    StatCell(tr("Deals", "Deeltjes"), "$deals")
                    StatCell(tr("Win %", "Winst %"), stats.rate("deals_won", "deals"))
                    StatCell(tr("Net pts", "Netto ptn"), signedPts(net))
                    StatCell(tr("Avg / deal", "Gem./deel"), avgPtsFormatted(stats))
                }
                // Win / Loss proportion bar
                val winFrac = (won.toFloat() / deals.toFloat()).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(StatsRed.copy(alpha = 0.55f)),
                ) {
                    Box(Modifier.fillMaxWidth(winFrac).height(6.dp).background(StatsGreen))
                }
                // Recent deal pills
                if (recentDeals.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tr("Recent:", "Recent:"), color = InkDim, fontSize = 10.sp)
                        recentDeals.takeLast(8).forEach { rec ->
                            val col = when {
                                rec.myScore > 0 -> StatsGreen
                                rec.myScore < 0 -> StatsRed
                                else -> InkDim
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = col.copy(alpha = 0.16f),
                                border = BorderStroke(0.7.dp, col.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    signedPts(rec.myScore),
                                    color = col,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Extensive bilingual Kleurenwiezen Statistics & Recent Deals screen. */
@Composable
fun KwStatsScreen(
    profileName: String,
    stats: Stats,
    recentDeals: List<KwDealRecord>,
    english: Boolean,
    onToggleLanguage: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header
        Row(Modifier.widthIn(max = 580.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Text("‹ " + tr("Back", "Terug"), color = GoldBright, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tr("STATISTICS", "STATISTIEKEN"),
                    color = GoldBright,
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    letterSpacing = 1.6.sp,
                )
                Text(profileName, color = InkDim, fontSize = 11.sp)
            }
            TextButton(onClick = onToggleLanguage) {
                Text(if (english) "NL" else "EN", color = Ink, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { confirmReset = true }, enabled = stats["deals"] > 0 || stats["passed_deals"] > 0) {
                Text(
                    tr("Reset", "Wis"),
                    color = if (stats["deals"] > 0 || stats["passed_deals"] > 0) StatsRed else InkDim.copy(alpha = 0.4f),
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Column(
            Modifier.widthIn(max = 580.dp).weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (stats["deals"] == 0 && stats["passed_deals"] == 0) {
                Spacer(Modifier.height(24.dp))
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Panel,
                    border = BorderStroke(1.dp, Gold.copy(alpha = 0.35f)),
                ) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            tr("No statistics recorded yet", "Nog geen statistieken verzameld"),
                            color = GoldBright,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr(
                                "Complete deals at the table to track your win rate, zero-sum score curve, contracts, roles, Misère records, and ISMCTS bot matchups.",
                                "Speel deeltjes aan tafel om je winstpercentage, nulsom-scoreverloop, contracten, rollen, miserie-records en ISMCTS-resultaten bij te houden.",
                            ),
                            color = InkDim,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                return@Column
            }

            // 1. Overview KPIs
            StatSection(tr("Overview", "Overzicht")) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    StatCell(tr("Deals", "Deeltjes"), "${stats["deals"]}")
                    StatCell(tr("Win %", "Winst %"), stats.rate("deals_won", "deals"))
                    StatCell(tr("Net score", "Netto ptn"), signedPts(stats["net_points"]))
                    StatCell(tr("Avg / deal", "Gem./deel"), avgPtsFormatted(stats))
                }
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Spacer(Modifier.height(4.dp))
                StatLine(
                    tr("Won / Lost / Even", "Gewonnen / Verloren / Gelijk"),
                    "${stats["deals_won"]} / ${stats["deals_lost"]} / ${stats["deals_even"]}",
                )
                StatLine(tr("Best single deal", "Beste deeltje"), signedPts(stats["best_deal"]))
                val worst = -stats["worst_deal_abs"]
                StatLine(tr("Worst single deal", "Slechtste deeltje"), signedPts(worst))
                StatLine(
                    tr("Current / Best win streak", "Huidige / Langste winstreeks"),
                    "${stats["deal_streak"]} / ${stats["best_deal_streak"]}",
                )
                StatLine(
                    tr("Avg tricks won / deal", "Gem. slagen per deel"),
                    stats.avg("tricks_total", "deals"),
                )
                StatLine(tr("Pass-out deals", "Rondpassen"), "${stats["passed_deals"]}")
                if (stats["sessions"] > 0) {
                    StatLine(
                        tr("12-deal sessions won", "Gewonnen sessies (12)"),
                        "${stats["sessions_won"]}/${stats["sessions"]}",
                        stats.rate("sessions_won", "sessions"),
                    )
                    StatLine(tr("Best session score", "Beste sessiescore"), signedPts(stats["best_session_score"]))
                }
                StatLine(tr("Hints used", "Tips gebruikt"), "${stats["hints_used"]}")
            }

            // 2. Cumulative Net Score Curve (recent deals)
            if (recentDeals.size >= 2) {
                StatSection(tr("Recent Score Trend (Last ${recentDeals.size} Deals)", "Scoreverloop (Laatste ${recentDeals.size} Deeltjes)")) {
                    CumulativeScoreChart(recentDeals)
                }
            }

            // 3. Contract Breakdown (all 9 Kleurenwiezen contracts)
            StatSection(tr("By Contract Type", "Per Speltype")) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    Text(tr("Contract", "Spel"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.4f))
                    Text(tr("Played", "Gesp."), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(42.dp), textAlign = TextAlign.End)
                    Text(tr("Win%", "Winst"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
                    Text(tr("Bid", "Geb."), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
                    Text(tr("Net", "Netto"), color = InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(50.dp), textAlign = TextAlign.End)
                }
                HorizontalDivider(color = Gold.copy(alpha = 0.25f))
                val contractKinds = listOf(
                    KwContractKind.ACCEPT,
                    KwContractKind.SOLO,
                    KwContractKind.TROEL,
                    KwContractKind.ABONDANCE,
                    KwContractKind.SMALL_MISERIE,
                    KwContractKind.PICCOLO,
                    KwContractKind.GRAND_MISERIE,
                    KwContractKind.OPEN_MISERIE,
                    KwContractKind.SOLO_SLAM,
                )
                contractKinds.forEach { k ->
                    val key = contractStatKey(k)
                    val played = stats["ct_${key}_deals"]
                    val net = stats["ct_${key}_net"]
                    val bid = stats["ct_${key}_bid"]
                    val made = stats["ct_${key}_bid_made"]
                    val netCol = when { net > 0 -> StatsGreen; net < 0 -> StatsRed; else -> InkDim }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            contractTypeName(k),
                            color = if (played > 0) Ink else InkDim.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                            fontWeight = if (played > 0) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1.4f),
                        )
                        Text("$played", color = InkDim, fontSize = 11.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.End)
                        Text(
                            if (played > 0) stats.rate("ct_${key}_won", "ct_${key}_deals") else "–",
                            color = if (played > 0) GoldBright else InkDim.copy(alpha = 0.45f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(44.dp),
                            textAlign = TextAlign.End,
                        )
                        Text(
                            if (bid > 0) "$made/$bid" else "–",
                            color = InkDim,
                            fontSize = 11.sp,
                            modifier = Modifier.width(48.dp),
                            textAlign = TextAlign.End,
                        )
                        Text(
                            if (played > 0) signedPts(net) else "–",
                            color = if (played > 0) netCol else InkDim.copy(alpha = 0.45f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(50.dp),
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }

            // 4. Role Breakdown
            StatSection(tr("By Table Role", "Per Rol aan Tafel")) {
                listOf(
                    Triple("declarer", tr("Declarer / Soloist", "Bieder / Alleen"), KW_ROLE_DECLARER),
                    Triple("partner", tr("Partner (2v2)", "Partner (2v2)"), KW_ROLE_PARTNER),
                    Triple("defender", tr("Defender", "Tegenspeler"), KW_ROLE_DEFENDER),
                ).forEach { (rk, label, _) ->
                    val n = stats["role_${rk}_deals"]
                    val net = stats["role_${rk}_net"]
                    val pct = stats.rate("role_${rk}_won", "role_${rk}_deals")
                    StatLine(label, if (n > 0) "$n · $pct" else "0", if (n > 0) signedPts(net) else "–")
                }
            }

            // 5. Trump Suit & No-Trump Breakdown
            StatSection(tr("By Trump Suit", "Per Troefkleur")) {
                val rows = listOf(
                    Triple("suit_3", "${suitSymbol(Suit.HEARTS)} ${tr("Hearts", "Harten")}", suitTint(Suit.HEARTS, onDark = true)),
                    Triple("suit_2", "${suitSymbol(Suit.DIAMONDS)} ${tr("Diamonds", "Ruiten")}", suitTint(Suit.DIAMONDS, onDark = true)),
                    Triple("suit_1", "${suitSymbol(Suit.CLUBS)} ${tr("Clubs", "Klaveren")}", suitTint(Suit.CLUBS, onDark = true)),
                    Triple("suit_0", "${suitSymbol(Suit.SPADES)} ${tr("Spades", "Schoppen")}", suitTint(Suit.SPADES, onDark = true)),
                    Triple("suit_nt", tr("No Trump (Misère/Piccolo)", "Zonder troef (Miserie/Piccolo)"), GoldBright),
                )
                rows.forEach { (sk, lbl, col) ->
                    val n = stats["${sk}_deals"]
                    val net = stats["${sk}_net"]
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(lbl, color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            if (n > 0) "$n · ${stats.rate("${sk}_won", "${sk}_deals")}" else "0",
                            color = Ink,
                            fontSize = 12.sp,
                        )
                        Text(
                            if (n > 0) "  ${signedPts(net)}" else "  –",
                            color = when { net > 0 -> StatsGreen; net < 0 -> StatsRed; else -> InkDim },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.widthIn(min = 48.dp),
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }

            // 6. Milestones & Kleurenwiezen Specials
            StatSection(tr("Kleurenwiezen Highlights", "Bijzondere Prestaties")) {
                StatLine(
                    tr("Misères made / bid", "Miseries geslaagd / geboden"),
                    "${stats["miseries_made"]} / ${stats["miseries_bid"]}",
                    stats.rate("miseries_made", "miseries_bid"),
                )
                StatLine(
                    tr("Piccolos made / bid", "Piccolo's geslaagd / geboden"),
                    "${stats["piccolos_made"]} / ${stats["piccolos_bid"]}",
                    stats.rate("piccolos_made", "piccolos_bid"),
                )
                StatLine(tr("Opponent Misères busted", "Tegenstander nat gezet op miserie"), "${stats["miseries_set"]}")
                StatLine(
                    tr("Troel won / played", "Troel gewonnen / gespeeld"),
                    "${stats["troels_won"]} / ${stats["troels_played"]}",
                    stats.rate("troels_won", "troels_played"),
                )
                StatLine(tr("Royal Troels seen (4 Aces)", "Troela's gezien (4 Azen)"), "${stats["royal_troels"]}")
                StatLine(
                    tr("Abondances made / bid", "Abondances geslaagd / geboden"),
                    "${stats["abondances_made"]} / ${stats["abondances_bid"]}",
                    stats.rate("abondances_made", "abondances_bid"),
                )
                StatLine(tr("13-trick Slams won", "13-slagen Slams gewonnen"), "${stats["slams_won"]}")
                StatLine(tr("Simultaneous Misère deals", "Gelijktijdige miserie-deeltjes"), "${stats["simultaneous_miseries"]}")
            }

            // 7. By Bot Strength (ISMCTS Card Player)
            StatSection(tr("By Bot Strength (ISMCTS Card Player)", "Per Botsterkte (ISMCTS Kaartspeler)")) {
                val levels = listOf(
                    0 to tr("Easy · ISMCTS 120", "Makkelijk · ISMCTS 120"),
                    1 to tr("Normal · ISMCTS 500", "Normaal · ISMCTS 500"),
                    2 to tr("Strong · ISMCTS 1600", "Sterk · ISMCTS 1600"),
                )
                levels.forEach { (lvl, lbl) ->
                    val n = stats["lvl_${lvl}_deals"]
                    val net = stats["lvl_${lvl}_net"]
                    val pct = stats.rate("lvl_${lvl}_won", "lvl_${lvl}_deals")
                    StatLine(lbl, if (n > 0) "$n · $pct" else "0", if (n > 0) signedPts(net) else "–")
                }
            }

            // 8. Recent Deals Log
            if (recentDeals.isNotEmpty()) {
                StatSection(tr("Recent Deals", "Recente Deeltjes")) {
                    recentDeals.asReversed().take(20).forEach { rec ->
                        val scCol = when {
                            rec.myScore > 0 -> StatsGreen
                            rec.myScore < 0 -> StatsRed
                            else -> InkDim
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1.3f)) {
                                Text(rec.contractLabel(), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    roleLabel(rec.role) +
                                        if (rec.multiCount >= 2) " · ×${rec.multiCount}" else "",
                                    color = InkDim,
                                    fontSize = 10.sp,
                                )
                            }
                            Text(
                                tr("${rec.myTricks} trk", "${rec.myTricks} sl"),
                                color = InkDim,
                                fontSize = 11.sp,
                                modifier = Modifier.width(46.dp),
                                textAlign = TextAlign.End,
                            )
                            Text(
                                signedPts(rec.myScore),
                                color = scCol,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.width(50.dp),
                                textAlign = TextAlign.End,
                            )
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            confirmButton = {
                TextButton(onClick = { onReset(); confirmReset = false }) {
                    Text(tr("Reset", "Wissen"), color = StatsRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(tr("Cancel", "Annuleren"))
                }
            },
            title = { Text(tr("Reset statistics?", "Statistieken wissen?")) },
            text = {
                Text(
                    tr(
                        "All lifetime counters and recent deal history for $profileName will be cleared. This cannot be undone.",
                        "Alle statistieken en recente deeltjes voor $profileName worden definitief gewist.",
                    ),
                )
            },
        )
    }
}

@Composable
private fun CumulativeScoreChart(deals: List<KwDealRecord>) {
    val cumulative = remember(deals) {
        val pts = ArrayList<Int>(deals.size + 1)
        pts.add(0)
        var acc = 0
        for (d in deals) {
            acc += d.myScore
            pts.add(acc)
        }
        pts
    }
    val minV = cumulative.minOrNull() ?: 0
    val maxV = cumulative.maxOrNull() ?: 0
    val latest = cumulative.lastOrNull() ?: 0
    val lineColor = if (latest >= 0) StatsGreen else StatsRed

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                tr("Peak: ${signedPts(maxV)}", "Piek: ${signedPts(maxV)}"),
                color = StatsGreen,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                tr("Net (${deals.size}): ${signedPts(latest)}", "Netto (${deals.size}): ${signedPts(latest)}"),
                color = lineColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                tr("Low: ${signedPts(minV)}", "Laagste: ${signedPts(minV)}"),
                color = StatsRed,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .padding(10.dp),
        ) {
            val lo = minOf(minV, 0).toFloat()
            val hi = maxOf(maxV, 0).toFloat()
            val span = (hi - lo).coerceAtLeast(10f)
            fun yOf(v: Float): Float = size.height * (1f - (v - lo) / span)
            fun xOf(i: Int): Float = if (cumulative.size <= 1) 0f else size.width * i.toFloat() / (cumulative.size - 1)

            // Zero baseline
            val zeroY = yOf(0f)
            drawLine(
                color = Color.White.copy(alpha = 0.22f),
                start = Offset(0f, zeroY),
                end = Offset(size.width, zeroY),
                strokeWidth = 1.5f,
            )

            // Line + subtle fill
            val line = Path()
            val area = Path()
            cumulative.forEachIndexed { idx, v ->
                val x = xOf(idx)
                val y = yOf(v.toFloat())
                if (idx == 0) {
                    line.moveTo(x, y)
                    area.moveTo(x, zeroY)
                    area.lineTo(x, y)
                } else {
                    line.lineTo(x, y)
                    area.lineTo(x, y)
                }
            }
            area.lineTo(xOf(cumulative.lastIndex), zeroY)
            area.close()

            drawPath(
                path = area,
                brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)),
            )
            drawPath(
                path = line,
                color = lineColor,
                style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            // Latest dot
            val lx = xOf(cumulative.lastIndex)
            val ly = yOf(latest.toFloat())
            drawCircle(color = StatsGold, radius = 5f, center = Offset(lx, ly))
        }
    }
}
