# Kleurenwiezen Bot -- Architecture & Training Plan

A full C++17, PyTorch, and Kotlin Multiplatform (Android + desktop) bot for
**Kleurenwiezen** (Pagat / Whisthub rules, [RULES.md](RULES.md)), built on
[cardbot-framework](https://github.com/frigoow/cardbot-framework).

---

## 1. Framework Reuse & 4-Seat Extensions

Kleurenwiezen combines Bridge's 52-card trick structure, Bulgarian Belot's
multi-contract specialist stack, and dynamic 4-player zero-sum partnerships
(adjacent 2v2, opposite 2v2, 1v3, and simultaneous multi-player Misère/Piccolo).

Required `cardbot-framework` generalizations (backward-compatible with Manille,
Belote, and Bridge):
- **`BatchEnv` & `DMCTrainer` (`env.h`, `python.h`, `dmc.py`):** 4-seat reward
  slots (`kRewardSlots = 4`, `kSeatReward = true`), indexing terminal returns by
  acting seat rather than fixed team `{0, 1}`.
- **`BidEnv` (`bidding.h`):** per-seat counterfactual payoff lookup
  (`kSeatReward = true`), since partnerships are formed *during* the auction.
- **`eval.h`:** `duelSeats` (4-table cyclic duplicate: 1 A vs 3 B rotated across
  all 4 seats) and `duelBalanced2v2` (6-table balanced 2 A vs 2 B duplicate across
  all $\binom{4}{2} = 6$ seatings), cancelling deal luck completely and testing
  mixed-partner compatibility.
- **`sampler.h`:** `HiddenDeal<13>::sampleWeightedBatch` synced from Bridge.

---

## 2. Specialist Contract Families (4 Play Stacks + 1 BidNet)

Splitting card play by objective & visibility avoids interference across
contradictory heuristics (maximizing vs minimizing tricks, hidden vs exposed
hands):

| Family | Contracts | Symmetry | Special Mechanics |
|---|---|---|---|
| **1. Trump 2v2** | `Accept 8..13`, `Troel`, `Royal Troel` | $S_3$ (6×) plain suits | Dynamic partner seat (`1/2/3`), Troel Ace pinning/placements |
| **2. Trump / NT 1v3** | `Solo 5..8`, `Abondance 9..12`, `Solo Slam` | $S_3$ (6×) plain suits | Upsample rare Abondance/Slam; role-normalized DMC targets |
| **3. Closed Low-Trick (NT)** | `Small Misère` (+discard), `Piccolo`, `Grand Misère` | Gated $S_4$ | Ply-0 discard action in Small Misère; 4-bucket sampler (3 hidden discards); multi-declarer bitmask |
| **4. Open Misère (NT)** | `Open Misère` | Gated $S_4$ | Exposed declarer hand(s) after trick 1; `HiddenDeal<13>` 2-seat fast path / 0-sampling for 2+ open hands |

Network sizing (proven on 52-card Bridge & 32-card Belot):
- **`QGRU`** per family with training-only `52×3` (or `52×4` for Small Misère)
  auxiliary card-ownership head (discarded on binary export).
- **`BeliefNet`** per family (residual over exact `HiddenDeal<13>::marginals()`
  + auction history).
- **`512×256 FastPolicy`** (~1.8 MB/family) for fast C++ CRN rollouts (`T ≈ 0.5`).
- **`BidNet`** with explicit suit-rank features (`s / 3` for `♠ < ♣ < ♦ < ♥`),
  trained with 1-pass streaming EMA + paired-advantage loss over `Pass` on mixed
  tables (`50%` self-play / `25%` `RuleBidder` / `25%` variants).
- Pure C++ binary weights (~35–45 MB total, zero ONNX Runtime).

---

## 3. Search, Sampling, and Exact Endgames

- **Hard-constraint `KwSampler`:**
  - Suit voids from failing to follow suit.
  - `Troel`: 3-Ace placement mixture (`addPlacement`) before 4th Ace is shown, or
    exact pinning once revealed; Royal Troel pins all 4 Aces + called Heart.
  - `Open Misère`: exposed hands removed from hidden pool → 2-seat fast path
    (1 declarer) or deterministic world (2+ declarers for defenders).
  - `Small Misère`: exact 4-bucket DP (3 hidden hands of 12 + 3 hidden discards)
    so unseen discards are handled rigorously without bias.
- **Exact Endgame (`cardbot::EndgameSolver`):**
  - Works dynamically for **all 2-team contracts** (opposite 2v2, **adjacent
    2v2**, and all **1v3** contracts) — unlike standard Bridge DDS which hard-codes
    `seat % 2`.
  - Single-player Misère / Open Misère uses fast 1-bit boolean alpha-beta with
    immediate terminal cutoff on the first trick won.
  - Multi-player Misère / Piccolo (2+ declarers) uses stochastic CRN `FastPolicy`
    rollouts + `QGRU` root blend all the way to the last trick.
- **Test-time Bidding Search (BMCS-lite):** Fast-exit on clear bids (`< 1 ms`),
  64–128 world Bayesian auction-weighted rollouts on close high-stakes bids.

---

## 4. Milestones

| Milestone | Scope | Gate |
|---|---|---|
| **M0** | 4-seat `cardbot-framework`, `RULES.md`, C++ engine (`cpp/kw/`), sampler, unit & brute-force tests, `RuleBidder`/`RulePlayer`, ISMCTS, `kw_duel` | All Pagat Example 1–8 tests pass; brute-force sampler check; `rule` >> `random`, `ismcts` > `rule` on 4-table cyclic duel |
| **M1** | Python module `kw_cpp` (4 specialist `BatchEnv`s + `BidEnv`), DMC + `BeliefNet` + `FastPolicy` training | Each family beats `ISMCTS-1000` on fixed-contract duplicate |
| **M2** | Counterfactual `BidNet` (mixed-table streaming EMA) + full-deal card-play refit | Beats `RuleBidder` on 4-table cyclic & 6-table balanced duplicates |
| **M3** | Expert Iteration (Families 1 & 2) + BMCS-lite bidding + OOS endgame handoff tuning | Paired gains verified on unseen deals |
| **M4** | KMP Android & desktop app (`app/` on `:platform`, `kw_api.h` + JNI, NL/EN, hints, offscreen PNG tests) | `< 60 ms/card` Strong tier on 4 cores; signed APK + desktop installers |
