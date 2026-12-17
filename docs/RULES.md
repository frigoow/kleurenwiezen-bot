# Kleurenwiezen -- engine rules

The rules the engine implements. The default profile (`Config::pagat()`) follows
John McLeod's **Kleurenwiezen / Whist à la Couleur** ruleset on
[pagat.com/boston/kleurenwiezen.html](https://www.pagat.com/boston/kleurenwiezen.html)
(aligned with Whisthub's standard zero-sum ruleset). Common regional alternatives
from Pagat's *Variations* section are exposed as explicit flags in `Config` so
the rules remain configurable without rewriting the engine.

Dutch/Flemish terms are kept in *italics*.

---

## 1. Players, deck, suits, dealing

- **4 players** (seats `0..3`), clockwise (`(s + 1) % 4`). Each player ultimately
  plays for themselves; alliances (2v2, 1v3, or independent negative contracts)
  are formed per deal by the auction.
- **52 cards**: 4 suits × 13 ranks (`2, 3, 4, 5, 6, 7, 8, 9, 10, J, Q, K, A`),
  ranking high-to-low `A > K > Q > J > 10 > 9 > 8 > 7 > 6 > 5 > 4 > 3 > 2`.
- **Bidding suit order** (low to high):
  `Spades (♠ = 0) < Clubs (♣ = 1) < Diamonds (♦ = 2) < Hearts (♥ = 3)`.
  When two bids of the same type and trick level compete, the higher-ranking
  suit outranks the lower-ranking suit.
- **Dealing**: 13 cards to each player (4-5-4 / 4-4-5 packets; uniform random
  deal for training and evaluation). No card is turned up. Dealer rotates
  clockwise after a played deal; on an all-pass (*rondpas*), cards are thrown in
  and the same dealer deals again. First speaker is dealer's left (`(dealer + 1) % 4`).

---

## 2. Contract ladder and zero-sum scoring (`Config::pagat()`)

Every deal is **strictly zero-sum** across the 4 seats ($\sum_{s=0}^3 \text{score}[s] = 0$):
- **2v2** (*Accept*, *Troel*): each winner gets `+P`, each loser gets `-P`.
- **1v3** (*Solo*, *Abondance*, *Solo Slam*, single *Misère* / *Piccolo*):
  declarer gets `+3P` and each defender `-P` on make; declarer gets `-3P` and
  each defender `+P` on fail.
- **Simultaneous negative contracts** (*Small Misère*, *Piccolo*, *Grand Misère*,
  *Open Misère*): each declarer's contract is scored independently as a 1v3
  contract and summed across all 4 seats.

Ascending contract ladder (suit tiebreak `♠ < ♣ < ♦ < ♥` on suit contracts):

| Rank | Contract | Type | Target | Base `P` | Overtricks | Undertricks |
|---:|---|---|---:|---:|---|---|
| 1 | `Accept 8` (*Samengaan 8*) | 2v2 trump | 8 | 8 | `+3, +3, +3, +3, +10` (13→30) | `+3` each |
| 2 | `Solo 5` | 1v3 trump | 5 | 3 | `+1, +1, +1` (max 8→6) | `+1` each |
| 3 | `Accept 9` | 2v2 trump | 9 | 11 | `+3, +3, +3, +10` (13→30) | `+3` each |
| 4 | `Solo 6` | 1v3 trump | 6 | 4 | `+1, +1` (max 8→6) | `+1` each |
| 5 | `Accept 10` | 2v2 trump | 10 | 14 | `+3, +3, +10` (13→30) | `+3` each |
| 6 | `Solo 7` | 1v3 trump | 7 | 5 | `+1` (max 8→6) | `+1` each |
| 7 | `Accept 11` | 2v2 trump | 11 | 17 | `+3, +10` (13→30) | `+3` each |
| 8 | `Small Misère` (*Kleine miserie*) | NT 1v3 (multi) | 0 / 12 | 6 | — | — |
| 9 | `Accept 12` | 2v2 trump | 12 | 20 | `+10` (13→30) | `+3` each |
| 10 | `Solo 8` | 1v3 trump | 8 | 7 | — | `+1` each |
| 11 | `Piccolo` | NT 1v3 (multi) | exact 1 | 8 | — | — |
| 12 | `Accept 13` | 2v2 trump | 13 | 30 | — | `+3` each |
| 13 | `Abondance 9` | 1v3 trump | 9 | 10 | — *(optional Whisthub flag)* | — |
| 14 | `Troel` / `Royal Troel` | 2v2 trump | 8 (9 if switch) | 16 | 13 tricks → 30 | — |
| 15 | `Grand Misère` (*Grote miserie*) | NT 1v3 (multi) | 0 / 13 | 12 | — | — |
| 16 | `Abondance 10` | 1v3 trump | 10 | 15 | — | — |
| 17 | `Abondance 11` | 1v3 trump | 11 | 20 | — | — |
| 18 | `Open Misère` (*Blote miserie*) | NT 1v3 (multi) | 0 / 13 | 24 | — | — |
| 19 | `Abondance 12` | 1v3 trump | 12 | 30 | — | — |
| 20 | `Solo Slam` (*Soloslim*) | 1v3 trump | 13 | 60 | — | — |

Notes:
- On failed `Accept` or `Solo`, **every** undertrick adds to the base score (e.g.
  failed `Solo 6` with 5 tricks pays `4 + 1 = 5` to each opponent; failed
  `Accept 8` with 7 tricks pays `8 + 3 = 11` each).
- In `Solo`, there is no bonus above 8 tricks (`Solo 5..7` cap at `P = 6`;
  `Solo 8` pays `7`).
- In `Troel`, failure pays `P = 16` regardless of undertricks; winning all 13
  tricks pays `P = 30`.
- In `Abondance`, `Small/Grand/Open Misère`, `Piccolo`, and `Solo Slam`, scores
  are fixed (optional `abondance_overtricks` flag enables Whisthub's overtrick
  scaling up to 12→30).

---

## 3. Auction (3 stages)

### Stage 1: Troel announcement (automatic from dealt hands)
- A player holding **3 Aces** must announce *Troel*; the holder of the **4th Ace**
  responds "with me" (the 4th Ace's suit stays hidden until Troel is played).
- A player holding **4 Aces** (*Royal Troel* / *Troela*) calls the **highest
  Heart** missing from their hand; its holder responds "with me" (both partner
  and called card are public).
- If Troel occurs, Stage 2 begins at dealer's left with only contracts **strictly
  higher than Troel** legal (`Grand Misère`, `Abondance 10`, `Abondance 11`,
  `Open Misère`, `Abondance 12`, `Solo Slam`, or `Pass`). Both Troel partners
  may participate and overbid their own Troel. If all 4 pass, Troel is played
  and the Troel partner makes the **Troel trump choice**:
  - Keep default trump (suit of called card, target **8**, partner leads the
    called card on trick 1), or
  - Switch trump to any of the other 3 suits (target **9**, Troel caller leads
    the **Ace of the chosen trump suit** on trick 1).

### Stage 2: Proposals, partnerships, and initial contracts (when no Troel)
Action proceeds clockwise from dealer's left, skipping already-committed seats
(passed, in an active partnership, or committed to Solo/Abondance/Slam/Negative),
until every seat is committed (or all 4 pass → redeal):

1. **Pass**: permanently leaves the auction.
2. **Wait** (*Wachten*): legal **only** for dealer's left on their very first
   turn. On their next turn they may **only** accept a currently live proposal
   or pass (cannot propose, bid Solo, or join Misère/Piccolo).
3. **Proposal** (*Vraag*): name a suit `s`. Legal iff:
   - Seat has made no prior bid other than proposals (and did not Wait),
   - No other seat currently has a live proposal in `s`, and `s` has not been
     accepted or taken as Solo by anyone,
   - At least one other seat can legally accept a proposal (not passed, not
     already in a partnership, not committed to Solo/Abondance/Slam/Negative),
   - Seat has proposed `s` at most once before (`max_proposals_per_suit = 2`),
   - Seat holds at least one card in `s`.
   - A proposal expires when the turn returns to the proposer without acceptance.
4. **Acceptance** (*Meegaan*): accept another seat's live proposal in `s`
   (must hold ≥1 card in `s`). Forms partnership `(proposer, acceptor)` bound to
   `s`, starting at the minimum `Accept` level (≥8) needed to outrank the current
   highest contract (with suit tiebreak). The **acceptor** speaks for the pair.
5. **Solo (`5..8`)**: legal in suit `s` (at the minimum Solo level needed to
   outrank the current highest contract, if ≤ 8, and `s` not taken by another
   partnership/Solo) only when:
   - Seat previously proposed `s` and it expired unaccepted, OR
   - No other seat can legally accept a proposal, OR
   - Seat's partner broke their `s` partnership by passing.
   - Binds seat to Solo in `s` (cannot change suit or contract type).
6. **Negative contracts** (`Small Misère`, `Piccolo`, `Grand Misère`, `Open Misère`):
   legal for any seat that has not passed, did not Wait, is not bound to a suit
   (accepted partnership, Solo, or Abondance/Slam), provided no **strictly higher**
   contract stands. Multiple seats may bid the same negative contract
   simultaneously. Bidding a negative contract binds the seat to negative
   contracts (can later raise to a higher negative contract or pass).
7. **Abondance (`9..12`) and Solo Slam**: legal **only on a player's first turn
   to speak** (must hold ≥1 card of chosen trump, and strictly outrank any
   standing bid; may jump directly to 10/11/12). Binds the seat to that suit
   (may later raise to a higher Abondance or Solo Slam in the **same** suit, or pass).

### Stage 3: Raising bids
Begins once every seat is committed (all remaining contenders hold competing
contracts). Proceeding clockwise, skipping passed seats, the current highest
bidder(s), and the non-speaking member of a partnership:
- A competing **partnership speaker** must raise to the minimum `Accept` level
  (≤13) in their bound suit that outranks the highest contract, **Pass**
  (breaking the partnership; their partner remains bound to the suit and may
  pivot to Solo or pass), or — if the required level is **≥ 11** and the speaker
  is the original acceptor — say **`Pass Parôle`**, handing speaking rights to
  the original proposer (who must then bid that level or pass; if they pass, the
  original acceptor remains bound to the suit and may pivot to Solo or pass).
- A competing **Solo** bidder raises to the minimum Solo (≤8) in their suit or passes.
- A competing **Abondance** bidder raises to any higher Abondance (≤12) or Solo
  Slam in the same suit, or passes.
- A competing **Negative** bidder raises to a negative contract equal to or
  strictly higher than the standing bid, or passes.
- Auction ends when all non-winning contenders have passed (all remaining active
  bidders share the same highest negative contract, or a single winner remains).

---

## 4. Pre-play and Card Play

- **Kleine Miserie discard**: Before trick 1, all 4 players select 1 card from
  their 13-card hand to discard face-down. Play then lasts **12 tricks**.
- **Opening lead**:
  - *Accept*, *Solo*, *Misère*, *Piccolo*: player to dealer's left (`(dealer + 1) % 4`).
  - *Abondance*, *Solo Slam*: declarer.
  - *Troel* (default trump, target 8): `troel_partner` **must lead the called card**
    (their Ace, or the called Heart in Royal Troel).
  - *Troel* (switched trump, target 9): `troel_caller` **must lead the Ace of
    the chosen trump suit**.
- **Trick legality**: Must follow led suit if able; if void, any card is legal
  (no obligation to trump or overtrump). Highest trump wins, else highest card
  of the led suit. Winner of trick leads next trick.
- **Open Misère reveal**: Immediately after trick 1 completes, every *Open
  Misère* declarer's remaining 12 cards become publicly visible to all players.
- **Early termination**: For single-declarer *Misère* / *Open Misère*, play may
  end early once the declarer wins a trick (optional for search/training; full
  12/13 tricks always valid and yield identical scores). For *Piccolo* (1 declarer),
  a 2nd trick guarantees failure.

---

## 5. `Config` flags

| Flag | Default (`Config::pagat()`) | Alternative |
|---|---|---|
| `allow_solo5` | `true` | `false` (Solo starts at 6) |
| `allow_piccolo` | `true` | `false` |
| `allow_troel` | `true` | `false` |
| `allow_royal_troel` | `true` | `false` (3 Aces only) |
| `allow_pass_parole` | `true` | `false` |
| `max_proposals_per_suit` | `2` | `1` or `3` |
| `abondance_overtricks` | `false` | `true` (Whisthub: up to 12→30) |
| `slam_accept_score` | `30` | `26` |
| `early_terminate_miserie` | `false` | `true` (stop when all miseries busted) |
