package com.cardtable.kw

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cardtable.platform.Suit
import com.cardtable.platform.tr

// Suit indices matching C++ / KwDeck: 0=Spades, 1=Clubs, 2=Diamonds, 3=Hearts
private const val TUT_S = 0
private const val TUT_C = 1
private const val TUT_D = 2
private const val TUT_H = 3

// Rank indices matching Rank.entries: 0=2 .. 8=10, 9=J, 10=Q, 11=K, 12=A
private const val R2 = 0
private const val R3 = 1
private const val R4 = 2
private const val R5 = 3
private const val R6 = 4
private const val R7 = 5
private const val R8 = 6
private const val R9 = 7
private const val R10 = 8
private const val RJ = 9
private const val RQ = 10
private const val RK = 11
private const val RA = 12

private fun kwCard(suit: Int, rank: Int): Int = suit * 13 + rank

data class TutQuizOption(
    val id: String,
    val labelEn: String,
    val labelNl: String,
    val suit: Suit? = null,
    val correct: Boolean = false,
    val feedbackEn: String,
    val feedbackNl: String,
)

data class TutPlayedCard(val seatLabelEn: String, val seatLabelNl: String, val card: Int)

sealed class TutStepKind {
    /** Informational step with optional visual card showcase or suit hierarchy strip. */
    data class Info(
        val showSuitStrip: Boolean = false,
        val showcaseCards: List<Int> = emptyList(),
        val highlightNoteEn: String = "",
        val highlightNoteNl: String = "",
    ) : TutStepKind()

    /** Multiple-choice bidding or rules quiz with optional visible hand. */
    data class Quiz(
        val hand: List<Int> = emptyList(),
        val promptEn: String,
        val promptNl: String,
        val options: List<TutQuizOption>,
        val showSuitStrip: Boolean = false,
    ) : TutStepKind()

    /** Interactive card tap step (either Small Misère 1-card discard or trick card play). */
    data class CardTap(
        val hand: List<Int>,
        val legal: Set<Int>,
        val trickCards: List<TutPlayedCard> = emptyList(),
        val trumpSuit: Int? = null,
        val acceptedCards: Set<Int>,
        val promptEn: String,
        val promptNl: String,
        val successEn: String,
        val successNl: String,
        val wrongEn: String,
        val wrongNl: String,
    ) : TutStepKind()
}

data class TutStep(
    val id: String,
    val titleEn: String,
    val titleNl: String,
    val bodyEn: String,
    val bodyNl: String,
    val kind: TutStepKind,
)

data class TutChapter(
    val id: String,
    val titleEn: String,
    val titleNl: String,
    val subtitleEn: String,
    val subtitleNl: String,
    val steps: List<TutStep>,
)

val KW_TUTORIAL_CHAPTERS: List<TutChapter> = listOf(
    // Chapter 1: Deck & Suit Hierarchy
    TutChapter(
        id = "deck_suits",
        titleEn = "Deck & Suit Hierarchy",
        titleNl = "Kaarten & Kleurvolgorde",
        subtitleEn = "52 cards, tricks only, and ♥ > ♦ > ♣ > ♠",
        subtitleNl = "52 kaarten, enkel slagen, en ♥ > ♦ > ♣ > ♠",
        steps = listOf(
            TutStep(
                id = "c1_intro",
                titleEn = "52 Cards — Only Tricks Count",
                titleNl = "52 Kaarten — Enkel Slagen Tellen",
                bodyEn = "Kleurenwiezen uses a full 52-card deck (13 cards per player). Unlike Manille or Belote, individual cards have NO point values: only the number of tricks you win matters. Aces are highest (A > K > Q > J > 10 > … > 2).",
                bodyNl = "Kleurenwiezen wordt gespeeld met 52 kaarten (13 per speler). Anders dan bij Manille of Belote hebben kaarten GEEN puntenwaarde: enkel het aantal gehaalde slagen telt. Aas is het hoogst (A > H > D > B > 10 > … > 2).",
                kind = TutStepKind.Info(
                    showSuitStrip = true,
                    showcaseCards = listOf(
                        kwCard(TUT_H, RA),
                        kwCard(TUT_D, RK),
                        kwCard(TUT_C, RQ),
                        kwCard(TUT_S, RJ),
                        kwCard(TUT_H, R10),
                        kwCard(TUT_S, R2),
                    ),
                    highlightNoteEn = "In bidding, Hearts outranks Diamonds, Clubs, and Spades (♥ > ♦ > ♣ > ♠).",
                    highlightNoteNl = "Bij het bieden gaat Harten boven Ruiten, Klaveren en Schoppen (♥ > ♦ > ♣ > ♠).",
                ),
            ),
            TutStep(
                id = "c1_quiz",
                titleEn = "Outbidding with a Lower Suit",
                titleNl = "Overbieden met een Lagere Kleur",
                bodyEn = "At the same trick level, a higher-ranking suit beats a lower-ranking suit. To outbid a higher suit with a lower suit, you must bid at least one trick higher.",
                bodyNl = "Op hetzelfde aantal slagen wint een hogere kleur van een lagere kleur. Wil je met een lagere kleur overbieden, dan moet je minstens één slag hoger bieden.",
                kind = TutStepKind.Quiz(
                    showSuitStrip = true,
                    promptEn = "North & East bid Accept 8 ♥. You want to beat them in Spades (♠). What is the minimum Accept bid?",
                    promptNl = "Noord & Oost bieden Samen 8 ♥. Jij wilt overbieden in Schoppen (♠). Wat is het minimumbod?",
                    options = listOf(
                        TutQuizOption(
                            id = "acc8s",
                            labelEn = "Accept 8 ♠",
                            labelNl = "Samen 8 ♠",
                            suit = Suit.SPADES,
                            correct = false,
                            feedbackEn = "Too low! Hearts (♥) outranks Spades (♠), so 8 ♠ does not beat 8 ♥.",
                            feedbackNl = "Te laag! Harten (♥) staat boven Schoppen (♠), dus Samen 8 ♠ klopt Samen 8 ♥ niet.",
                        ),
                        TutQuizOption(
                            id = "acc9s",
                            labelEn = "Accept 9 ♠",
                            labelNl = "Samen 9 ♠",
                            suit = Suit.SPADES,
                            correct = true,
                            feedbackEn = "Spot on! Since ♠ is lower than ♥, you need 9 tricks in Spades to outbid 8 Hearts.",
                            feedbackNl = "Juist! Omdat ♠ lager is dan ♥, heb je 9 slagen in Schoppen nodig om 8 Harten te overbieden.",
                        ),
                        TutQuizOption(
                            id = "acc10s",
                            labelEn = "Accept 10 ♠",
                            labelNl = "Samen 10 ♠",
                            suit = Suit.SPADES,
                            correct = false,
                            feedbackEn = "Legal, but unnecessary — you only need 9 ♠ to beat 8 ♥, not 10.",
                            feedbackNl = "Niet nodig — 9 ♠ is al genoeg om 8 ♥ te overbieden.",
                        ),
                    ),
                ),
            ),
        ),
    ),

    // Chapter 2: Proposals & Dynamic Partners
    TutChapter(
        id = "proposals",
        titleEn = "Asking & Joining Partners",
        titleNl = "Vragen & Meegaan",
        subtitleEn = "Temporary 2v2 teams — even with your neighbour",
        subtitleNl = "Tijdelijke koppels — ook met de speler naast jou",
        steps = listOf(
            TutStep(
                id = "c2_intro",
                titleEn = "Everyone Plays for Themselves",
                titleNl = "Iedereen voor Zich, Tijdelijke Koppels",
                bodyEn = "There are no fixed teams! One player proposes a trump suit (Ask / Vragen) looking for a partner to take 8+ tricks together. ANY other player — opposite or right beside them — can accept (Join / Meegaan). The acceptor then speaks for the pair.",
                bodyNl = "Er zijn geen vaste teams! Eén speler stelt een troefkleur voor (Vragen) om samen 8+ slagen te halen. EENDER welke andere speler — tegenover of naast je — mag Meegaan. De meegaander voert daarna het woord voor het paar.",
                kind = TutStepKind.Info(
                    highlightNoteEn = "Tip: You can propose each suit at most twice, and partners earn equal points (+P each) or lose equal points (−P each).",
                    highlightNoteNl = "Tip: Je mag dezelfde kleur hoogstens 2× vragen. Partners winnen (+P elk) of verliezen (−P elk) altijd evenveel.",
                ),
            ),
            TutStep(
                id = "c2_bid",
                titleEn = "Join a Strong Proposal",
                titleNl = "Meegaan met een Sterke Vraag",
                bodyEn = "North opened with Ask ♦ (Vraag ♦). Look at your hand below: you hold ♦A K 9 4 plus side Aces!",
                bodyNl = "Noord opent met Vraag ♦. Bekijk je kaarten hieronder: je hebt ♦A H 9 4 én twee zij-azen!",
                kind = TutStepKind.Quiz(
                    hand = listOf(
                        kwCard(TUT_S, RK), kwCard(TUT_S, R8),
                        kwCard(TUT_D, RA), kwCard(TUT_D, RK), kwCard(TUT_D, R9), kwCard(TUT_D, R4),
                        kwCard(TUT_C, RA), kwCard(TUT_C, R7),
                        kwCard(TUT_H, RA), kwCard(TUT_H, R6),
                    ),
                    promptEn = "North asked Diamonds (♦). What is your best bid?",
                    promptNl = "Noord vroeg Ruiten (♦). Wat is jouw beste bod?",
                    options = listOf(
                        TutQuizOption(
                            id = "join_d",
                            labelEn = "Join ♦ (8)",
                            labelNl = "Mee ♦ (8)",
                            suit = Suit.DIAMONDS,
                            correct = true,
                            feedbackEn = "Excellent! With ♦A K 9 4 and two outside Aces, joining North for 8+ tricks in Diamonds is a powerhouse.",
                            feedbackNl = "Uitstekend! Met ♦A H 9 4 en twee zij-azen is Meegaan in Ruiten een ijzersterk bod.",
                        ),
                        TutQuizOption(
                            id = "ask_s",
                            labelEn = "Ask ♠",
                            labelNl = "Vraag ♠",
                            suit = Suit.SPADES,
                            correct = false,
                            feedbackEn = "You only have 2 Spades — never propose a 2-card suit when partner already asked your 4-card ♦A K!",
                            feedbackNl = "Je hebt maar 2 Schoppen — vraag geen korte kleur als Noord net jouw 4-kaart ♦A H vroeg!",
                        ),
                        TutQuizOption(
                            id = "pass",
                            labelEn = "Pass",
                            labelNl = "Pas",
                            correct = false,
                            feedbackEn = "Passing leaves a huge 2v2 game on the table — and you cannot re-enter once you pass!",
                            feedbackNl = "Met Pas verlaat je de biedronde definitief en laat je een prachtig spel liggen!",
                        ),
                    ),
                ),
            ),
        ),
    ),

    // Chapter 3: Wait, Solo & Pass Parole
    TutChapter(
        id = "wait_solo",
        titleEn = "Wait, Solo & Pass Parôle",
        titleNl = "Wachten, Solo & Pass Parôle",
        subtitleEn = "First-speaker finesse and going alone",
        subtitleNl = "Slim bieden als eerste spreker of alleen spelen",
        steps = listOf(
            TutStep(
                id = "c3_intro",
                titleEn = "Three Classic Flemish Auction Moves",
                titleNl = "Drie Typische Biedregels",
                bodyEn = "• Wait (Wachten): Only the first speaker may skip turn 1 without passing, keeping the option to Join someone's proposal on turn 2.\n" +
                    "• Solo 5–8: Unlocks if nobody accepted your proposal, if your partner passed and broke the pair, or if no potential partner remains.\n" +
                    "• Pass Parôle: At 11+ tricks, the acceptor may hand bidding control back to the original proposer.",
                bodyNl = "• Wachten: Enkel de eerste spreker mag beurt 1 overslaan zonder te passen, om in beurt 2 mee te gaan met een vraag.\n" +
                    "• Solo 5–8: Mag zodra niemand meeging met jouw vraag, je partner paste, of niemand nog vrij is.\n" +
                    "• Pass Parôle: Vanaf 11 slagen mag de meegaander het woord teruggeven aan de oorspronkelijke vrager.",
                kind = TutStepKind.Info(
                    highlightNoteEn = "Important: If everyone passes after you choose Wait, your turn comes back — you can still Pass or Join if someone asked.",
                    highlightNoteNl = "Let op: Als je kiest voor Wachten, mag je in ronde 2 enkel Meegaan met een open vraag of Pas zeggen.",
                ),
            ),
            TutStep(
                id = "c3_quiz",
                titleEn = "When to Choose Wait",
                titleNl = "Wanneer Kies Je Wachten?",
                bodyEn = "You sit left of the dealer (first speaker). You have a solid supporting hand (three Kings and Aces spread across suits) with no 5-card suit of your own.",
                bodyNl = "Je zit links van de deler (eerste spreker). Je hebt een degelijke steunhand (azen en heren verspreid) maar geen lange eigen troefkleur.",
                kind = TutStepKind.Quiz(
                    promptEn = "Which action lets you stay alive to join another player's proposal?",
                    promptNl = "Welke actie houdt jou in het spel om later mee te gaan met iemand anders?",
                    options = listOf(
                        TutQuizOption(
                            id = "wait",
                            labelEn = "Wait",
                            labelNl = "Wachten",
                            correct = true,
                            feedbackEn = "Right! Wait keeps you in the auction so you can Join a proposal on your second turn.",
                            feedbackNl = "Juist! Met Wachten blijf je in de biedronde om in je volgende beurt mee te gaan.",
                        ),
                        TutQuizOption(
                            id = "pass",
                            labelEn = "Pass",
                            labelNl = "Pas",
                            correct = false,
                            feedbackEn = "Passing eliminates you permanently from the auction.",
                            feedbackNl = "Met Pas ben je meteen definitief uit de biedronde.",
                        ),
                        TutQuizOption(
                            id = "pp",
                            labelEn = "Pass Parôle",
                            labelNl = "Pass Parôle",
                            correct = false,
                            feedbackEn = "Pass Parôle is only available inside an active partnership at 11+ tricks.",
                            feedbackNl = "Pass Parôle bestaat enkel binnen een koppel vanaf 11 slagen.",
                        ),
                    ),
                ),
            ),
        ),
    ),

    // Chapter 4: Troel & Royal Troel
    TutChapter(
        id = "troel",
        titleEn = "Troel & Royal Troel",
        titleNl = "Troel & Troela",
        subtitleEn = "Mandatory call with 3 or 4 Aces",
        subtitleNl = "Verplicht spel bij 3 of 4 Azen",
        steps = listOf(
            TutStep(
                id = "c4_intro",
                titleEn = "Stage 1 — Automatic Ace Partnership",
                titleNl = "Fase 1 — Automatisch Koppel op Azen",
                bodyEn = "Holding 3 Aces requires calling Troel: the holder of the 4th Ace automatically becomes your partner, and that Ace's suit is default trump for 8 tricks (partner leads that Ace). With 4 Aces (Royal Troel / Troela), the highest missing Heart is called instead!",
                bodyNl = "Met exact 3 azen meld je verplicht Troel: wie de 4e aas heeft wordt automatisch je partner, met die kleur als standaardtroef voor 8 slagen (partner komt uit met die aas). Met 4 azen (Troela) wordt de hoogste ontbrekende hartenkaart geroepen!",
                kind = TutStepKind.Info(
                    showcaseCards = listOf(
                        kwCard(TUT_H, RA),
                        kwCard(TUT_D, RA),
                        kwCard(TUT_C, RA),
                        kwCard(TUT_S, RA),
                    ),
                    highlightNoteEn = "Troel sits high on the ladder (#14, 16 pts each) — only Grand Misère, Abondance 10+, Open Misère, or Solo Slam can overbid it.",
                    highlightNoteNl = "Troel staat hoog op de ladder (#14, 16 ptn elk) — enkel Grote miserie, Abondance 10+, Blote miserie of Soloslim mag overbieden.",
                ),
            ),
            TutStep(
                id = "c4_choice",
                titleEn = "Partner's Troel Trump Choice",
                titleNl = "Troefkeuze van de Troel-Partner",
                bodyEn = "West called Troel (holding ♥A, ♦A, ♣A) and called your ♠A. You only have two Spades, but a massive 6-card Heart suit!",
                bodyNl = "West meldde Troel (met ♥A, ♦A, ♣A) en riep jouw ♠A. Je hebt maar 2 Schoppen, maar wel een gigantische 6-kaart in Harten!",
                kind = TutStepKind.Quiz(
                    hand = listOf(
                        kwCard(TUT_S, RA), kwCard(TUT_S, R3),
                        kwCard(TUT_D, RK), kwCard(TUT_D, R4),
                        kwCard(TUT_C, R6),
                        kwCard(TUT_H, RK), kwCard(TUT_H, RQ), kwCard(TUT_H, RJ), kwCard(TUT_H, R10), kwCard(TUT_H, R9), kwCard(TUT_H, R7),
                    ),
                    promptEn = "Keep Spades for 8 tricks, or switch trump to Hearts for 9 tricks (West leads ♥A)?",
                    promptNl = "Behoud je Schoppen (8 slagen), of kies je Harten als troef (9 slagen, West komt uit met ♥A)?",
                    options = listOf(
                        TutQuizOption(
                            id = "switch_h",
                            labelEn = "Switch ♥ (9)",
                            labelNl = "Kies ♥ (9)",
                            suit = Suit.HEARTS,
                            correct = true,
                            feedbackEn = "Brilliant! West leads ♥A right into your ♥K Q J 10 9 7 — you own almost every trump and cruise to 9+ tricks!",
                            feedbackNl = "Knap gezien! West komt uit met ♥A op jouw ♥H D B 10 9 7 — jullie beheersen alle troeven en halen vlot 9+ slagen!",
                        ),
                        TutQuizOption(
                            id = "keep_s",
                            labelEn = "Keep ♠ (8)",
                            labelNl = "Behoud ♠ (8)",
                            suit = Suit.SPADES,
                            correct = false,
                            feedbackEn = "With only ♠A 3, your opponents likely hold 8+ trumps and could ruff your Hearts! Switching to ♥ is much stronger.",
                            feedbackNl = "Met enkel ♠A 3 zitten de meeste troeven bij de tegenstanders en worden je Harten gekocht! Kies ♥ is veel sterker.",
                        ),
                    ),
                ),
            ),
        ),
    ),

    // Chapter 5: Misere & Piccolo
    TutChapter(
        id = "miserie",
        titleEn = "Misère & Piccolo",
        titleNl = "Miserie & Piccolo",
        subtitleEn = "Discard smartly and duck every trick",
        subtitleNl = "Slim weggooien en onderduiken zonder troef",
        steps = listOf(
            TutStep(
                id = "c5_discard",
                titleEn = "Small Misère: Face-Down Discard",
                titleNl = "Kleine Miserie: 1 Kaart Blind Wegleggen",
                bodyEn = "In Small Misère (Kleine miserie), there is NO trump and you must win 0 tricks across 12 tricks. First, every player discards 1 card face-down.",
                bodyNl = "Bij Kleine miserie is er GEEN troef en moet je 0 slagen halen over 12 slagen. Eerst legt elke speler 1 kaart blind weg.",
                kind = TutStepKind.CardTap(
                    hand = listOf(
                        kwCard(TUT_S, R2), kwCard(TUT_S, R4), kwCard(TUT_S, R6),
                        kwCard(TUT_D, R3), kwCard(TUT_D, R5),
                        kwCard(TUT_C, RA),
                        kwCard(TUT_H, R2), kwCard(TUT_H, R4),
                    ),
                    legal = setOf(
                        kwCard(TUT_S, R2), kwCard(TUT_S, R4), kwCard(TUT_S, R6),
                        kwCard(TUT_D, R3), kwCard(TUT_D, R5),
                        kwCard(TUT_C, RA),
                        kwCard(TUT_H, R2), kwCard(TUT_H, R4),
                    ),
                    acceptedCards = setOf(kwCard(TUT_C, RA)),
                    promptEn = "Tap the 1 card you should discard face-down!",
                    promptNl = "Tik de 1 kaart aan die je blind moet wegleggen!",
                    successEn = "Perfect! Dropping the bare ♣A removes a guaranteed losing trick and gives you a Club void for throwing off high cards later.",
                    successNl = "Perfect! Door de droge ♣A weg te leggen vermijd je een zekere slag én ben je meteen renonce in Klaveren.",
                    wrongEn = "Watch out — you still hold the bare ♣A! If anyone leads Clubs, ♣A is forced to win the trick. Tap ♣A.",
                    wrongNl = "Opgelet — je houdt de droge ♣A over! Als iemand Klaveren speelt, moet je die slag pakken. Tik op ♣A.",
                ),
            ),
            TutStep(
                id = "c5_duck",
                titleEn = "Duck Under Higher Cards",
                titleNl = "Duik Onder Hogere Kaarten",
                bodyEn = "Grand Misère (Grote miserie, No Trump): West led ♥7 and North played ♥Q. Remember you must follow suit — avoid taking the trick!",
                bodyNl = "Grote miserie (Zonder troef): West speelde ♥7 en Noord legde ♥D. Kleur volgen is verplicht — pak deze slag niet!",
                kind = TutStepKind.CardTap(
                    hand = listOf(
                        kwCard(TUT_S, R2),
                        kwCard(TUT_C, R3),
                        kwCard(TUT_H, RK), kwCard(TUT_H, R4),
                    ),
                    legal = setOf(kwCard(TUT_H, RK), kwCard(TUT_H, R4)),
                    trickCards = listOf(
                        TutPlayedCard("West", "West", kwCard(TUT_H, R7)),
                        TutPlayedCard("North", "Noord", kwCard(TUT_H, RQ)),
                    ),
                    acceptedCards = setOf(kwCard(TUT_H, R4)),
                    promptEn = "Tap the right Heart to follow suit safely.",
                    promptNl = "Tik de juiste Hartenkaart om veilig kleur te volgen.",
                    successEn = "Nice duck! Playing ♥4 stays safely under North's ♥Q (and in Open Misère, declarer's 12 cards are laid open after trick 1!).",
                    successNl = "Mooi gedoken! Met ♥4 blijf je veilig onder de ♥D van Noord (en bij Blote miserie liggen de 12 kaarten na slag 1 open!).",
                    wrongEn = "Careful! ♥K beats ♥Q and makes you win the trick — instantly busting your Misère! Tap ♥4 instead.",
                    wrongNl = "Pas op! ♥H slaat ♥D en dan pak je de slag — meteen nat op miserie! Tik op ♥4.",
                ),
            ),
        ),
    ),

    // Chapter 6: Abondance, Solo Slam & No Forced Trump
    TutChapter(
        id = "abondance_play",
        titleEn = "Abondance & Free Discards",
        titleNl = "Abondance & Geen Koopplicht",
        subtitleEn = "First-turn rule, declarer leads, no forced trump",
        subtitleNl = "Eerste-beurt regel, bieder komt uit, geen koopplicht",
        steps = listOf(
            TutStep(
                id = "c6_intro",
                titleEn = "Abondance (9–12) & Solo Slam (13)",
                titleNl = "Abondance (9–12) & Soloslim (13)",
                bodyEn = "Abondance 9–12 and Solo Slam (all 13 tricks) are 1v3 trump contracts where the declarer leads Trick 1. You can ONLY bid them on your very first auction turn (and raise in the same suit later). In card play, you must follow suit — but if void, you are NEVER forced to trump or overtrump!",
                bodyNl = "Abondance 9–12 en Soloslim (alle 13 slagen) zijn 1-tegen-3 troefspellen waarbij de bieder zelf uitkomt. Je mag ze ENKEL in je allereerste biedbeurt bieden (later verhogen in dezelfde kleur mag wel). Tijdens het spelen is kleur volgen verplicht, maar er is NOOIT koop- of overtroefplicht!",
                kind = TutStepKind.Info(
                    highlightNoteEn = "No forced trump is a signature rule of Kleurenwiezen — protect your high trumps when you cannot beat a trick!",
                    highlightNoteNl = "Geen koopplicht is typisch voor Kleurenwiezen — spaar je hoge troeven wanneer je de slag toch niet kan winnen!",
                ),
            ),
            TutStep(
                id = "c6_play",
                titleEn = "Save Your Trump King!",
                titleNl = "Spaar Je Troefheer!",
                bodyEn = "East is playing Abondance 9 ♥ (Hearts is trump) and leads ♠A. West is void in Spades and already trumped with ♥A! You are also void in Spades.",
                bodyNl = "Oost speelt Abondance 9 ♥ (Harten is troef) en speelt ♠A. West kan niet volgen en koopt al met ♥A! Jij hebt ook geen Schoppen.",
                kind = TutStepKind.CardTap(
                    hand = listOf(
                        kwCard(TUT_D, R2),
                        kwCard(TUT_C, R4),
                        kwCard(TUT_H, RK),
                    ),
                    legal = setOf(kwCard(TUT_D, R2), kwCard(TUT_C, R4), kwCard(TUT_H, RK)),
                    trickCards = listOf(
                        TutPlayedCard("East", "Oost", kwCard(TUT_S, RA)),
                        TutPlayedCard("West", "West", kwCard(TUT_H, RA)),
                    ),
                    trumpSuit = TUT_H,
                    acceptedCards = setOf(kwCard(TUT_D, R2), kwCard(TUT_C, R4)),
                    promptEn = "You have no Spades. Tap a card to keep ♥K alive!",
                    promptNl = "Je hebt geen Schoppen. Tik een kaart om ♥H te sparen!",
                    successEn = "Smart defense! Because Kleurenwiezen has NO forced trump rule, sloughing a small side card saves your ♥K as a future boss trump!",
                    successNl = "Slim verdedigd! Omdat er in Kleurenwiezen GEEN koopplicht is, gooi je een kleintje weg en blijft je ♥H de hoogste troef!",
                    wrongEn = "Don't throw ♥K under West's ♥A! In Kleurenwiezen you are NOT forced to trump — discard ♦2 or ♣4 instead.",
                    wrongNl = "Gooi ♥H niet onder de ♥A van West! In Kleurenwiezen is er geen koopplicht — gooi ♦2 of ♣4 weg.",
                ),
            ),
        ),
    ),

    // Chapter 7: Zero-Sum Scoring & Simultaneous Misere
    TutChapter(
        id = "scoring",
        titleEn = "Zero-Sum Scoring",
        titleNl = "Nulsom Puntentelling",
        subtitleEn = "2v2 vs 1v3 payouts & simultaneous Misère",
        subtitleNl = "2v2 vs 1v3 punten & dubbele miserie",
        steps = listOf(
            TutStep(
                id = "c7_intro",
                titleEn = "Every Deal Sums to Zero",
                titleNl = "Elk Deeltje Telt Op tot Nul",
                bodyEn = "• 2v2 (Accept / Troel): winners earn +P each, losers pay −P each.\n" +
                    "• 1v3 (Solo / Abondance / Misère / Piccolo / Slam): declarer wins +3P (each opponent −P) or loses −3P (each opponent +P).\n" +
                    "• Simultaneous Misère / Piccolo: each bidder is scored independently and the results are added together!\n" +
                    "Tip: Tap 'Points' / 'Punten' in the top bar anytime during a game to view the live 20-rung score sheet.",
                bodyNl = "• 2v2 (Samen / Troel): winnaars krijgen +P elk, verliezers betalen −P elk.\n" +
                    "• 1v3 (Solo / Abondance / Miserie / Piccolo / Soloslim): speler wint +3P (elke tegenspeler −P) of verliest −3P (elke tegenspeler +P).\n" +
                    "• Gelijktijdige Miserie / Piccolo: elke bieder wordt afzonderlijk afgerekend en opgeteld!\n" +
                    "Tip: Tik tijdens het spelen altijd op 'Punten' in de bovenbalk voor het live puntenrooster.",
                kind = TutStepKind.Info(
                    highlightNoteEn = "Failed Accept & Solo count every undertrick including the 1st (e.g. Solo 6 making 5 = base 4 + 1 = 5 per opponent).",
                    highlightNoteNl = "Bij mislukte Samen of Solo telt elke onderslag mee, ook de eerste (bv. Solo 6 met 5 slagen = basis 4 + 1 = 5 per tegenspeler).",
                ),
            ),
            TutStep(
                id = "c7_quiz",
                titleEn = "Double Small Misère Puzzle",
                titleNl = "Dubbele Kleine Miserie Puzzel",
                bodyEn = "Both YOU and EAST bid Small Misère (base 6 per opponent). You win 0 tricks (success!), while East wins 1 trick (busted!).",
                bodyNl = "Zowel JIJ als OOST bieden Kleine miserie (basis 6 per tegenspeler). Jij haalt 0 slagen (geslaagd!), maar Oost pakt 1 slag (nat!).",
                kind = TutStepKind.Quiz(
                    promptEn = "What is your total net score for this deal?",
                    promptNl = "Wat is jouw totale nettoscore voor dit deeltje?",
                    options = listOf(
                        TutQuizOption(
                            id = "p18",
                            labelEn = "+18",
                            labelNl = "+18",
                            correct = false,
                            feedbackEn = "Close! You get +18 for your own Small Misère, PLUS +6 from East failing their Small Misère!",
                            feedbackNl = "Bijna! Je krijgt +18 voor je eigen Kleine miserie, PLUS +6 omdat Oost nat ging!",
                        ),
                        TutQuizOption(
                            id = "p24",
                            labelEn = "+24",
                            labelNl = "+24",
                            correct = true,
                            feedbackEn = "Spot on! +18 (your win) + 6 (from East's loss) = +24! East gets −24, and West & North break even at 0.",
                            feedbackNl = "Helemaal juist! +18 (jouw winst) + 6 (verlies van Oost) = +24! Oost krijgt −24, West & Noord staan op 0.",
                        ),
                        TutQuizOption(
                            id = "p12",
                            labelEn = "+12",
                            labelNl = "+12",
                            correct = false,
                            feedbackEn = "Both contracts score independently: you earn +18 from your success AND +6 as a defender against East!",
                            feedbackNl = "Beide spellen tellen apart: je verdient +18 met jouw winst ÉN +6 als tegenspeler van Oost!",
                        ),
                    ),
                ),
            ),
        ),
    ),
)

/** Stateful controller driving the 7-chapter interactive Kleurenwiezen tutorial. */
class KwTutorialController {
    var chapterIndex by mutableStateOf(0); private set
    var stepIndex by mutableStateOf(0); private set
    var solved by mutableStateOf(false); private set
    var feedbackEn by mutableStateOf<String?>(null); private set
    var feedbackNl by mutableStateOf<String?>(null); private set
    var feedbackPositive by mutableStateOf(false); private set
    var selectedOptionId by mutableStateOf<String?>(null); private set
    var pickedCard by mutableStateOf<Int?>(null); private set
    var completed by mutableStateOf(false); private set

    val chapter: TutChapter get() = KW_TUTORIAL_CHAPTERS[chapterIndex]
    val step: TutStep get() = chapter.steps[stepIndex]

    val totalSteps: Int = KW_TUTORIAL_CHAPTERS.sumOf { it.steps.size }
    val currentGlobalStep: Int
        get() = KW_TUTORIAL_CHAPTERS.take(chapterIndex).sumOf { it.steps.size } + stepIndex + 1

    val isInteractive: Boolean get() = step.kind !is TutStepKind.Info
    val canAdvance: Boolean get() = !isInteractive || solved
    val isFirstStep: Boolean get() = chapterIndex == 0 && stepIndex == 0
    val isLastStep: Boolean get() = chapterIndex == KW_TUTORIAL_CHAPTERS.lastIndex && stepIndex == chapter.steps.lastIndex

    fun resetStepState() {
        solved = false
        feedbackEn = null
        feedbackNl = null
        feedbackPositive = false
        selectedOptionId = null
        pickedCard = null
    }

    fun jumpToChapter(index: Int) {
        chapterIndex = index.coerceIn(0, KW_TUTORIAL_CHAPTERS.lastIndex)
        stepIndex = 0
        completed = false
        resetStepState()
    }

    fun selectOption(option: TutQuizOption) {
        selectedOptionId = option.id
        feedbackEn = option.feedbackEn
        feedbackNl = option.feedbackNl
        feedbackPositive = option.correct
        if (option.correct) solved = true
    }

    fun tapCard(card: Int) {
        val k = step.kind as? TutStepKind.CardTap ?: return
        if (card !in k.legal) return
        pickedCard = card
        if (card in k.acceptedCards) {
            solved = true
            feedbackPositive = true
            feedbackEn = k.successEn
            feedbackNl = k.successNl
        } else {
            feedbackPositive = false
            feedbackEn = k.wrongEn
            feedbackNl = k.wrongNl
        }
    }

    fun next() {
        if (!canAdvance) return
        if (stepIndex < chapter.steps.lastIndex) {
            stepIndex++
            resetStepState()
        } else if (chapterIndex < KW_TUTORIAL_CHAPTERS.lastIndex) {
            chapterIndex++
            stepIndex = 0
            resetStepState()
        } else {
            completed = true
        }
    }

    fun prev() {
        if (completed) {
            completed = false
            return
        }
        if (stepIndex > 0) {
            stepIndex--
            resetStepState()
        } else if (chapterIndex > 0) {
            chapterIndex--
            stepIndex = chapter.steps.lastIndex
            resetStepState()
        }
    }

    fun feedbackText(): String? {
        val en = feedbackEn ?: return null
        val nl = feedbackNl ?: en
        return tr(en, nl)
    }
}
