package com.cardtable.kw

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.cardtable.platform.CardFace
import com.cardtable.platform.Chip
import com.cardtable.platform.ChoiceChip
import com.cardtable.platform.Gold
import com.cardtable.platform.GoldBright
import com.cardtable.platform.Ink
import com.cardtable.platform.InkDim
import com.cardtable.platform.Panel
import com.cardtable.platform.Wood
import com.cardtable.platform.suitSymbol
import com.cardtable.platform.suitTint
import com.cardtable.platform.tr

private val TutGreen = Color(0xFF7BE09B)
private val TutRed = Color(0xFFE07A6E)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KwTutorialScreen(
    fourColor: Boolean,
    english: Boolean,
    onToggleLanguage: () -> Unit,
    onOpenScoreSheet: () -> Unit,
    onStartGame: () -> Unit,
    onBack: () -> Unit,
    tutorial: KwTutorialController = remember { KwTutorialController() },
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top navigation bar
        Row(
            Modifier.widthIn(max = 580.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) {
                Text("‹ " + tr("Back", "Terug"), color = GoldBright, fontWeight = FontWeight.Bold)
            }
            Text(
                tr("TUTORIAL", "UITLEG"),
                color = GoldBright,
                fontWeight = FontWeight.Black,
                fontSize = 16.sp,
                letterSpacing = 1.6.sp,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onOpenScoreSheet) {
                Text(tr("Points", "Punten"), color = GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onToggleLanguage) {
                Text(if (english) "NL" else "EN", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Chapter selector pills
        Row(
            Modifier.widthIn(max = 580.dp).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KW_TUTORIAL_CHAPTERS.forEachIndexed { idx, ch ->
                ChoiceChip(
                    label = "${idx + 1}. ${tr(ch.titleEn, ch.titleNl)}",
                    selected = !tutorial.completed && tutorial.chapterIndex == idx,
                    onClick = { tutorial.jumpToChapter(idx) },
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Progress bar
        val progress = if (tutorial.completed) 1f else tutorial.currentGlobalStep.toFloat() / tutorial.totalSteps.toFloat()
        Column(Modifier.widthIn(max = 580.dp).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (tutorial.completed) tr("Completed!", "Voltooid!")
                    else tr(
                        "Chapter ${tutorial.chapterIndex + 1}/${KW_TUTORIAL_CHAPTERS.size} · Step ${tutorial.currentGlobalStep}/${tutorial.totalSteps}",
                        "Hoofdstuk ${tutorial.chapterIndex + 1}/${KW_TUTORIAL_CHAPTERS.size} · Stap ${tutorial.currentGlobalStep}/${tutorial.totalSteps}",
                    ),
                    color = InkDim,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
                Text("${(progress * 100).toInt()}%", color = GoldBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(5.dp).background(GoldBright))
            }
        }

        Spacer(Modifier.height(10.dp))

        if (tutorial.completed) {
            TutorialCompletedCard(
                onStartGame = onStartGame,
                onOpenScoreSheet = onOpenScoreSheet,
                onRestart = { tutorial.jumpToChapter(0) },
                onBack = onBack,
            )
            return@Column
        }

        val step = tutorial.step
        val chapter = tutorial.chapter

        // Main tutorial card content
        Column(
            Modifier.widthIn(max = 580.dp).weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = Panel,
                border = BorderStroke(1.dp, Gold.copy(alpha = 0.45f)),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr(chapter.titleEn, chapter.titleNl).uppercase(),
                        color = InkDim,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        tr(step.titleEn, step.titleNl),
                        color = GoldBright,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        tr(step.bodyEn, step.bodyNl),
                        color = Ink,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )

                    when (val kind = step.kind) {
                        is TutStepKind.Info -> {
                            if (kind.showSuitStrip) {
                                Spacer(Modifier.height(2.dp))
                                SuitPriorityStrip()
                            }
                            if (kind.showcaseCards.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                TutorialCardRow(
                                    cards = kind.showcaseCards,
                                    fourColor = fourColor,
                                    legal = emptySet(),
                                    selectedCard = null,
                                    solvedCard = null,
                                    onTap = null,
                                )
                            }
                            if (kind.highlightNoteEn.isNotEmpty()) {
                                Surface(
                                    Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = Gold.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, Gold.copy(alpha = 0.45f)),
                                ) {
                                    Text(
                                        tr(kind.highlightNoteEn, kind.highlightNoteNl),
                                        color = GoldBright,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                        }

                        is TutStepKind.Quiz -> {
                            if (kind.showSuitStrip) {
                                SuitPriorityStrip()
                            }
                            if (kind.hand.isNotEmpty()) {
                                Text(
                                    tr("Your hand:", "Jouw hand:"),
                                    color = InkDim,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                TutorialCardRow(
                                    cards = kind.hand,
                                    fourColor = fourColor,
                                    legal = emptySet(),
                                    selectedCard = null,
                                    solvedCard = null,
                                    onTap = null,
                                )
                            }
                            Text(
                                tr(kind.promptEn, kind.promptNl),
                                color = GoldBright,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                kind.options.forEach { opt ->
                                    val selected = tutorial.selectedOptionId == opt.id
                                    val borderCol = when {
                                        selected && opt.correct -> TutGreen
                                        selected && !opt.correct -> TutRed
                                        else -> Gold.copy(alpha = 0.55f)
                                    }
                                    val bgCol = when {
                                        selected && opt.correct -> TutGreen.copy(alpha = 0.20f)
                                        selected && !opt.correct -> TutRed.copy(alpha = 0.20f)
                                        else -> Gold.copy(alpha = 0.12f)
                                    }
                                    val txtCol = when {
                                        opt.suit != null -> suitTint(opt.suit, fourColor, onDark = true)
                                        selected && opt.correct -> TutGreen
                                        else -> Ink
                                    }
                                    Surface(
                                        modifier = Modifier.clickable { tutorial.selectOption(opt) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = bgCol,
                                        border = BorderStroke(if (selected) 2.dp else 1.dp, borderCol),
                                    ) {
                                        Text(
                                            tr(opt.labelEn, opt.labelNl),
                                            color = txtCol,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                        )
                                    }
                                }
                            }
                        }

                        is TutStepKind.CardTap -> {
                            if (kind.trumpSuit != null) {
                                val sym = engineSuit(kind.trumpSuit)?.let { suitSymbol(it) } ?: ""
                                Chip(tr("Trump: $sym", "Troef: $sym"), GoldBright)
                            }
                            if (kind.trickCards.isNotEmpty()) {
                                Surface(
                                    Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Black.copy(alpha = 0.30f),
                                    border = BorderStroke(1.dp, Gold.copy(alpha = 0.35f)),
                                ) {
                                    Column(
                                        Modifier.padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            tr("Cards on the table", "Kaarten op tafel"),
                                            color = InkDim,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            kind.trickCards.forEach { tc ->
                                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                    Text(
                                                        tr(tc.seatLabelEn, tc.seatLabelNl),
                                                        color = Ink,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                    Spacer(Modifier.height(4.dp))
                                                    CardFace(tc.card, fourColor, Modifier, 54.dp, 76.dp, small = true)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                tr(kind.promptEn, kind.promptNl),
                                color = GoldBright,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            TutorialCardRow(
                                cards = kind.hand,
                                fourColor = fourColor,
                                legal = kind.legal,
                                selectedCard = tutorial.pickedCard,
                                solvedCard = if (tutorial.solved) tutorial.pickedCard else null,
                                onTap = tutorial::tapCard,
                            )
                        }
                    }

                    // Feedback banner for interactive steps
                    tutorial.feedbackText()?.let { msg ->
                        val col = if (tutorial.feedbackPositive) TutGreen else TutRed
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = col.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, col.copy(alpha = 0.7f)),
                        ) {
                            Text(
                                (if (tutorial.feedbackPositive) "✓ " else "✗ ") + msg,
                                color = Ink,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Bottom Prev / Next bar
        Row(
            Modifier.widthIn(max = 580.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = tutorial::prev, enabled = !tutorial.isFirstStep) {
                Text(
                    "‹ " + tr("Previous", "Vorige"),
                    color = if (tutorial.isFirstStep) InkDim.copy(alpha = 0.4f) else Ink,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (!tutorial.canAdvance) {
                Text(
                    tr("Try the step above to continue", "Los de oefening op om verder te gaan"),
                    color = InkDim,
                    fontSize = 11.sp,
                )
            }
            Button(
                onClick = tutorial::next,
                enabled = tutorial.canAdvance,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoldBright,
                    contentColor = Wood,
                    disabledContainerColor = Color.White.copy(alpha = 0.12f),
                    disabledContentColor = InkDim,
                ),
            ) {
                Text(
                    if (tutorial.isLastStep) tr("Finish", "Afronden") else tr("Next ›", "Volgende ›"),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun TutorialCardRow(
    cards: List<Int>,
    fourColor: Boolean,
    legal: Set<Int>,
    selectedCard: Int?,
    solvedCard: Int?,
    onTap: ((Int) -> Unit)?,
) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val n = cards.size
        if (n == 0) return@BoxWithConstraints
        val cardW = (maxWidth / 6.2f).coerceIn(48.dp, 68.dp)
        val cardH = cardW * 1.42f
        val maxSpan = (maxWidth - cardW).coerceAtLeast(0.dp)
        val step = if (n > 1) minOf(cardW * 0.78f, maxSpan / (n - 1)) else 0.dp
        val totalW = cardW + step * (n - 1)

        Box(Modifier.width(totalW).height(cardH + 16.dp)) {
            cards.forEachIndexed { idx, card ->
                val isInteractive = onTap != null
                val playable = isInteractive && card in legal
                val isSolved = solvedCard == card
                val isPicked = selectedCard == card
                val lift = when {
                    isSolved -> (-12).dp
                    isPicked -> (-8).dp
                    playable -> (-4).dp
                    else -> 0.dp
                }
                Box(Modifier.offset(x = step * idx, y = 12.dp + lift).zIndex(idx.toFloat())) {
                    CardFace(
                        card = card,
                        fourColor = fourColor,
                        modifier = Modifier,
                        width = cardW,
                        height = cardH,
                        enabled = !isInteractive || playable,
                        recommended = isSolved,
                        glow = playable,
                        onClick = if (playable) ({ onTap(card) }) else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun TutorialCompletedCard(
    onStartGame: () -> Unit,
    onOpenScoreSheet: () -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(
        Modifier.widthIn(max = 520.dp).fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Panel,
        border = BorderStroke(1.5.dp, GoldBright),
    ) {
        Column(
            Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                tr("READY FOR THE TABLE!", "KLAAR VOOR DE TAFEL!"),
                color = GoldBright,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.5.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                tr(
                    "You now know the suit hierarchy, dynamic proposals, Wait & Pass Parôle, Troel, Misère & Piccolo, free discards, and zero-sum scoring. Remember: you can tap 'Points' in the top bar anytime during a game!",
                    "Je kent nu de kleurvolgorde, vragen & meegaan, wachten & Pass Parôle, Troel, miserie & piccolo, geen koopplicht en de nulsom-puntentelling. Tip: tik tijdens het spelen altijd op 'Punten' in de bovenbalk!",
                ),
                color = Ink,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onStartGame,
                colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Wood),
            ) {
                Text(tr("Start playing now", "Start meteen een spel"), fontWeight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceChip(tr("View Score Sheet", "Bekijk Puntenrooster"), selected = false, onClick = onOpenScoreSheet)
                ChoiceChip(tr("Restart", "Opnieuw"), selected = false, onClick = onRestart)
            }
            TextButton(onClick = onBack) {
                Text(tr("Back to lobby", "Terug naar lobby"), color = InkDim)
            }
        }
    }
}
