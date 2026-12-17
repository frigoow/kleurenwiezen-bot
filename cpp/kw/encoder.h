#pragma once
// Neural feature encoders for Kleurenwiezen (cardbot/env.h & cardbot/bidding.h):
//   - PlayEncoder<F>: specialist card-play (+ Small Misere discard) encoder for each of the
//     4 contract families (Trump2v2, Trump1v3, ClosedLowNT, OpenMiserie) with:
//       * Suit canonicalization (trump -> suit 0 for Trump families; exact S3 symmetry layout)
//       * 4-seat per-seat rewards (kRewardSlots = 4, kSeatReward = true) normalized by role/contract scale
//       * Exact sampler marginals & fixed-relative-seat belief targets (3 classes, or 4 for ClosedLowNT)
//   - KwBidEncoder: 44-slot auction + Troel-choice encoder with explicit suit-rank features (S < C < D < H)
//     and per-seat zero-sum rewards (kSeatReward = true).

#include "agents/rule_agent.h"
#include "cardbot/game.h"
#include "kw/action.h"
#include "kw/card.h"
#include "kw/contract.h"
#include "kw/deal.h"
#include "kw/game.h"
#include "kw/observation.h"
#include "kw/sampler.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <random>

namespace kw {

// ------------------------------------------------------------------ suit canonicalization

/** Maps raw suit [0..3] to canonical suit [0..3] (trump -> 0; plain suits preserve relative order 1..3). */
constexpr int canonSuit(int raw_suit, int trump) {
    if (trump < 0 || trump >= kSuits) return raw_suit;
    if (raw_suit == trump) return 0;
    return raw_suit < trump ? (raw_suit + 1) : raw_suit;
}

/** Inverse of canonSuit(raw_suit, trump). */
constexpr int rawSuit(int canon_suit, int trump) {
    if (trump < 0 || trump >= kSuits) return canon_suit;
    if (canon_suit == 0) return trump;
    return canon_suit <= trump ? (canon_suit - 1) : canon_suit;
}

constexpr int canonCard(int card, int trump) { return makeCard(canonSuit(cardSuit(card), trump), cardRank(card)); }
constexpr int rawCard(int ccard, int trump) { return makeCard(rawSuit(cardSuit(ccard), trump), cardRank(ccard)); }

/** Contract-and-role reward scale so DMC MSE gradients stay balanced across contracts & 1v3 roles. */
inline float roleRewardScale(const Contract& c, int seat) {
    const bool decl = c.isDeclarerSide(seat);
    switch (c.kind) {
        case ContractKind::kAccept: return 16.0f;
        case ContractKind::kTroel: return 20.0f;
        case ContractKind::kSolo: return decl ? 18.0f : 6.0f;
        case ContractKind::kAbondance: {
            static constexpr float kBase[13] = {0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 15, 20, 30};
            const float b = (c.level >= 9 && c.level <= 12) ? kBase[c.level] : 15.0f;
            return (decl ? 3.0f : 1.0f) * b;
        }
        case ContractKind::kSoloSlam: return decl ? 180.0f : 60.0f;
        case ContractKind::kSmallMiserie: return decl ? 18.0f : 6.0f;
        case ContractKind::kPiccolo: return decl ? 24.0f : 8.0f;
        case ContractKind::kGrandMiserie: return decl ? 36.0f : 12.0f;
        case ContractKind::kOpenMiserie: return decl ? 72.0f : 24.0f;
        case ContractKind::kNone: return 1.0f;
    }
    return 1.0f;
}

// ------------------------------------------------------------------ shared play feature writer

struct PlayFeatures {
    // Contiguous symmetry-friendly layout:
    //   [0 .. 624)   : 12 x 52-card blocks (own_hand, own_discard, 4x played, 3x visible_other, 3x cur_trick)
    //   [624 .. 676) : 13 x 4-suit blocks  (led_suit, 4x void_mask, 4x proposed_suits, 4x bound_suits)
    //   [676 .. 738) : 62 suit-invariant scalars
    static constexpr int kStateCardBlocks = 12;
    static constexpr int kStateSuitBlocks = 13;
    static constexpr int kStateSuitOffset = kStateCardBlocks * kCards;          // 624
    static constexpr int kStateScalarOffset = kStateSuitOffset + kStateSuitBlocks * kSuits;  // 676
    static constexpr int kStateDim = kStateScalarOffset + 62;                   // 738

    static constexpr int kPlyDim = 66;     // [0..52) canon card, [52..56) rel seat, [56..60) slot, [60..66) flags
    static constexpr int kMaxPlies = 52;
    static constexpr int kActionDim = 64;  // [0..52) canon card, [52..56) canon suit, [56..64) scalars
    static constexpr int kMaxLegal = 13;
    static constexpr int kPolicyDim = 52;

    static int activeTrump(const Deal& d) { return hasTrump(d.contract.kind) ? d.contract.suit : kNoTrump; }

    static int encodeStateAndHistory(const Deal& d, int seat, float* state, float* history) {
        const int trump = activeTrump(d);
        const Observation obs = Observation::fromDeal(d, seat);

        auto setCardBlock = [&](int block_idx, Mask mask) {
            float* dst = state + block_idx * kCards;
            while (mask) {
                const int c = lowestCard(mask);
                dst[canonCard(c, trump)] = 1.0f;
                mask &= mask - 1;
            }
        };

        // Block 0: own hand; Block 1: own discard
        setCardBlock(0, obs.own_hand);
        if (obs.own_discard != kNoCard) state[kCards + canonCard(obs.own_discard, trump)] = 1.0f;

        // Blocks 2..5: played cards by relative seat 0..3
        for (int rel = 0; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            setCardBlock(2 + rel, obs.played_by[std::size_t(s)]);
        }

        // Blocks 6..8: visible hands of relative seats 1..3 (Open Misere after trick 1)
        for (int rel = 1; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            if (obs.hand_visible[std::size_t(s)]) setCardBlock(6 + (rel - 1), obs.visible_hands[std::size_t(s)]);
        }

        // Blocks 9..11: current trick cards by relative seat 1..3
        for (int i = 0; i < obs.trick_len; ++i) {
            const int ts = obs.trick_seats[std::size_t(i)];
            const int tc = obs.trick_cards[std::size_t(i)];
            const int rel = (ts - seat + kPlayers) % kPlayers;
            if (rel >= 1 && rel < kPlayers && tc != kNoCard) {
                state[(9 + (rel - 1)) * kCards + canonCard(tc, trump)] = 1.0f;
            }
        }

        // Suit blocks [624..676): 13 x 4
        int sb = kStateSuitOffset;
        if (obs.trick_len > 0 && obs.trick_cards[0] != kNoCard) {
            state[sb + canonSuit(cardSuit(obs.trick_cards[0]), trump)] = 1.0f;
        }
        sb += kSuits;
        // 4 x void masks by relative seat 0..3
        for (int rel = 0; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            for (int raw_s = 0; raw_s < kSuits; ++raw_s) {
                if ((obs.void_mask[std::size_t(s)] >> raw_s) & 1) state[sb + canonSuit(raw_s, trump)] = 1.0f;
            }
            sb += kSuits;
        }
        // 4 x auction proposed-suit masks by relative seat 0..3
        std::array<std::uint8_t, kPlayers> prop_mask{}, commit_suit_mask{}, flags_mask{};
        for (const auto& ev : obs.bid_history) {
            const int a = ev.action;
            const std::size_t es = std::size_t(ev.seat);
            if (a == kActPass) flags_mask[es] |= 1u;
            else if (a == kActWait) flags_mask[es] |= 2u;
            else if (a == kActSmallMiserie || a == kActPiccolo || a == kActGrandMiserie || a == kActOpenMiserie)
                flags_mask[es] |= 4u;
            else if (a >= kActProposeBase && a < kActProposeBase + kSuits)
                prop_mask[es] |= std::uint8_t(1u << (a - kActProposeBase));
            else if (a >= kActAcceptBase && a < kActAcceptBase + kSuits)
                commit_suit_mask[es] |= std::uint8_t(1u << (a - kActAcceptBase));
            else if (a >= kActSoloBase && a < kActSoloBase + kSuits)
                commit_suit_mask[es] |= std::uint8_t(1u << (a - kActSoloBase));
            else if (a >= kActAbondanceBase && a < kActAbondanceBase + 16)
                commit_suit_mask[es] |= std::uint8_t(1u << ((a - kActAbondanceBase) % kSuits));
            else if (a >= kActSoloSlamBase && a < kActSoloSlamBase + kSuits)
                commit_suit_mask[es] |= std::uint8_t(1u << (a - kActSoloSlamBase));
        }
        for (int rel = 0; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            for (int raw_s = 0; raw_s < kSuits; ++raw_s) {
                if ((prop_mask[std::size_t(s)] >> raw_s) & 1) state[sb + canonSuit(raw_s, trump)] = 1.0f;
            }
            sb += kSuits;
        }
        for (int rel = 0; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            for (int raw_s = 0; raw_s < kSuits; ++raw_s) {
                if ((commit_suit_mask[std::size_t(s)] >> raw_s) & 1) state[sb + canonSuit(raw_s, trump)] = 1.0f;
            }
            sb += kSuits;
        }

        // Suit-invariant scalars [676..738)
        int o = kStateScalarOffset;
        state[o++] = float(obs.trick_len) / 3.0f;
        if (obs.trick_len > 0) {
            const int wi = RuleAgent::currentWinnerIndex(d);
            const int ws = obs.trick_seats[std::size_t(wi)];
            state[o + (ws - seat + kPlayers) % kPlayers] = 1.0f;
        }
        o += 4;
        state[o + int(obs.contract.kind)] = 1.0f;
        o += 10;
        state[o++] = float(obs.contract.level) / 13.0f;
        for (int rel = 0; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            state[o + rel] = obs.contract.isDeclarerSide(s) ? 1.0f : 0.0f;
        }
        o += 4;
        if (obs.contract.kind == ContractKind::kAccept || obs.contract.kind == ContractKind::kTroel) {
            int partner = -1;
            if (seat == obs.contract.declarer) partner = obs.contract.partner;
            else if (seat == obs.contract.partner) partner = obs.contract.declarer;
            else {
                for (int s = 0; s < kPlayers; ++s) {
                    if (s != seat && !obs.contract.isDeclarerSide(s)) partner = s;
                }
            }
            if (partner >= 0) state[o + (partner - seat + kPlayers) % kPlayers] = 1.0f;
        }
        o += 4;
        state[o + (obs.dealer - seat + kPlayers) % kPlayers] = 1.0f;
        o += 4;
        int decl_tricks = 0;
        for (int rel = 0; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            state[o + rel] = float(obs.tricks_won[std::size_t(s)]) / 13.0f;
            if (obs.contract.isDeclarerSide(s)) decl_tricks += obs.tricks_won[std::size_t(s)];
        }
        o += 4;
        state[o++] = float(decl_tricks) / 13.0f;
        const int needed = std::max(0, obs.contract.level - decl_tricks);
        state[o++] = float(needed) / 13.0f;
        state[o++] = float(d.tricksRemaining()) / 13.0f;

        state[o++] = (obs.phase == Phase::kDiscard) ? 1.0f : 0.0f;
        state[o++] = obs.open_miserie_visible ? 1.0f : 0.0f;
        state[o++] = obs.has_troel ? 1.0f : 0.0f;
        state[o++] = obs.troel_royal ? 1.0f : 0.0f;
        state[o++] = obs.contract.troel_switched ? 1.0f : 0.0f;
        state[o++] = (trump < kSuits) ? (float(trump) / 3.0f) : -1.0f;

        if (obs.troel_caller >= 0) state[o + (obs.troel_caller - seat + kPlayers) % kPlayers] = 1.0f;
        o += 4;
        if (obs.troel_partner >= 0) state[o + (obs.troel_partner - seat + kPlayers) % kPlayers] = 1.0f;
        o += 4;

        for (int rel = 0; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            const std::uint8_t fm = flags_mask[std::size_t(s)];
            state[o++] = (fm & 1u) ? 1.0f : 0.0f;
            state[o++] = (fm & 2u) ? 1.0f : 0.0f;
            state[o++] = (fm & 4u) ? 1.0f : 0.0f;
        }
        state[o++] = (obs.tricks_won[std::size_t(seat)] > 0) ? 1.0f : 0.0f;

        // Play history [n_plies, kPlyDim]
        const int n_plies = std::min(kMaxPlies, int(obs.play_history.size()));
        int cur_led_suit = kNoTrump;
        int cur_win_card = kNoCard;
        for (int p = 0; p < n_plies; ++p) {
            const auto& ev = obs.play_history[std::size_t(p)];
            const int slot = p % kPlayers;
            const int trick = p / kPlayers;
            if (slot == 0) {
                cur_led_suit = cardSuit(ev.card);
                cur_win_card = ev.card;
            }
            const bool beats = (slot == 0) || RuleAgent::cardBeats(ev.card, cur_win_card, cur_led_suit, trump);
            if (beats) cur_win_card = ev.card;

            float* row = history + std::size_t(p) * kPlyDim;
            row[canonCard(ev.card, trump)] = 1.0f;
            row[52 + (ev.seat - seat + kPlayers) % kPlayers] = 1.0f;
            row[56 + slot] = 1.0f;
            row[60] = float(trick) / 13.0f;
            row[61] = (cardSuit(ev.card) == cur_led_suit) ? 1.0f : 0.0f;
            row[62] = (cardSuit(ev.card) == trump) ? 1.0f : 0.0f;
            row[63] = beats ? 1.0f : 0.0f;
            row[64] = (slot == 0) ? 1.0f : 0.0f;
            row[65] = (trick >= 1 && obs.contract.kind == ContractKind::kOpenMiserie) ? 1.0f : 0.0f;
        }
        return n_plies;
    }

    static void encodeAction(const Deal& d, int seat, int action, float* out) {
        if (!isCardAction(action)) return;
        const int trump = activeTrump(d);
        const int cc = canonCard(action, trump);
        const int cs = cardSuit(cc);
        const int rs = cardSuit(action);
        const int rank = cardRank(action);
        const Mask h = d.hands[std::size_t(seat)];
        const Mask sb = suitBits(h, rs);

        out[cc] = 1.0f;
        out[52 + cs] = 1.0f;
        out[56] = float(rank) / 12.0f;
        out[57] = (rs == trump) ? 1.0f : 0.0f;
        const bool is_disc = (d.phase == Phase::kDiscard);
        const bool has_lead = (!is_disc && d.trick_len > 0 && d.trick_cards[0] != kNoCard);
        const int led_suit = has_lead ? cardSuit(d.trick_cards[0]) : kNoTrump;
        out[58] = (has_lead && rs == led_suit) ? 1.0f : 0.0f;
        bool beats = false;
        bool partner_win = false;
        if (has_lead) {
            const int wi = RuleAgent::currentWinnerIndex(d);
            const int wc = d.trick_cards[std::size_t(wi)];
            const int ws = d.trick_seats[std::size_t(wi)];
            beats = RuleAgent::cardBeats(action, wc, led_suit, trump);
            partner_win = (d.contract.isTwoTeam() && d.contract.isDeclarerSide(ws) == d.contract.isDeclarerSide(seat));
        }
        out[59] = beats ? 1.0f : 0.0f;
        out[60] = (sb != 0 && highestCard(sb) == rank) ? 1.0f : 0.0f;
        out[61] = (sb != 0 && lowestCard(sb) == rank) ? 1.0f : 0.0f;
        out[62] = is_disc ? 1.0f : 0.0f;
        out[63] = partner_win ? 1.0f : 0.0f;
    }

    static int actionSlot(const Deal& d, int action) { return canonCard(action, activeTrump(d)); }

    /**
     * Writes belief targets [52] and exact sampler marginals [52, n_classes] in canonical card order.
     * Classes 0..2 are fixed relative seats (seat+1)%4, (seat+2)%4, (seat+3)%4;
     * when n_classes == 4 (ClosedLowNT), class 3 is the hidden Small Misere discard bucket.
     */
    static void encodeBelief(const Deal& d, int seat, int n_classes, std::int8_t* targets, float* marginals) {
        const int trump = activeTrump(d);
        const Observation obs = Observation::fromDeal(d, seat);
        const KwSampler samp(obs);
        const auto raw_marg = samp.cardMarginals();

        std::fill(targets, targets + kCards, std::int8_t(-1));
        std::fill(marginals, marginals + kCards * n_classes, 0.0f);

        for (int c : samp.unseenCards()) {
            const int cc = canonCard(c, trump);
            // Ground-truth owner in fixed relative-seat indexing
            std::int8_t tgt = -1;
            for (int rel = 1; rel < kPlayers; ++rel) {
                const int s = (seat + rel) % kPlayers;
                if (d.hands[std::size_t(s)] & cardBit(c)) {
                    tgt = std::int8_t(rel - 1);
                    break;
                }
            }
            if (tgt < 0 && n_classes == 4) {
                for (int s = 0; s < kPlayers; ++s) {
                    if (s != seat && d.discards[std::size_t(s)] == c) {
                        tgt = 3;
                        break;
                    }
                }
            }
            targets[cc] = tgt;

            // Exact marginals mapped from sampler slot k -> fixed relative seat (hiddenSeats()[k] - seat + 4) % 4 - 1
            float* mrow = marginals + cc * n_classes;
            double sum_seats = 0.0;
            for (int k = 0; k < samp.numHiddenSeats(); ++k) {
                const int hs = samp.hiddenSeats()[std::size_t(k)];
                const int rel_slot = ((hs - seat + kPlayers) % kPlayers) - 1;
                const double p = raw_marg[std::size_t(c)][std::size_t(k)];
                mrow[rel_slot] = float(p);
                sum_seats += p;
            }
            if (n_classes == 4) {
                mrow[3] = float(std::max(0.0, 1.0 - sum_seats));
            }
        }
    }
};

// ------------------------------------------------------------------ specialist PlayEncoder<F>

/**
 * Specialist BatchEnv encoder for contract family F (docs/PLAN.md):
 *   - Family::kTrump2v2    (Accept 8..13, Troel)
 *   - Family::kTrump1v3    (Solo 5..8, Abondance 9..12, Solo Slam)
 *   - Family::kClosedLowNT (Small Misere incl. discard, Piccolo, Grand Misere)
 *   - Family::kOpenMiserie (Open Misere)
 */
template <Family F>
struct PlayEncoder {
    static constexpr int kStateDim = PlayFeatures::kStateDim;
    static constexpr int kPlyDim = PlayFeatures::kPlyDim;
    static constexpr int kMaxPlies = PlayFeatures::kMaxPlies;
    static constexpr int kActionDim = PlayFeatures::kActionDim;
    static constexpr int kMaxLegal = PlayFeatures::kMaxLegal;
    static constexpr int kPolicyDim = PlayFeatures::kPolicyDim;
    static constexpr int kRewardSlots = kPlayers;
    static constexpr bool kSeatReward = true;
    static constexpr int kBeliefCards = kCards;
    static constexpr int kBeliefSeats = (F == Family::kClosedLowNT) ? 4 : 3;

    Config cfg = Config::pagat();
    int max_deal_tries = (F == Family::kOpenMiserie) ? 96 : 256;  // cap rejection sampling before fallback

    KwGame newGame(std::mt19937_64& rng) const {
        for (int tries = 0; tries < max_deal_tries; ++tries) {
            KwGame g = KwGame::make(rng(), int(rng() % kPlayers), cfg);
            // Let BatchEnv's autoAction / bid model resolve the auction; return deal as soon as we hit family F
            // Note: when BatchEnv uses a custom auto_agent (learned BidNet), BatchEnv::advance() runs it after
            // newGame()! So for default RuleBidder pre-filtering we check under RuleBidder only if max_deal_tries > 1.
            if (max_deal_tries == 1) return g;
            Deal probe = g.deal;
            while (!probe.finished() && (probe.phase == Phase::kAuction || probe.phase == Phase::kTroelChoice)) {
                probe.apply(RuleAgent::chooseBid(probe));
            }
            if (!probe.finished() && probe.contract.family() == F) return g;
        }
        // Fallback for ultra-rare Open Misere when no natural hand triggered in `max_deal_tries`:
        // deal a fresh hand and force a valid contract in family F so training never stalls.
        KwGame g = KwGame::make(rng(), int(rng() % kPlayers), cfg);
        while (g.deal.has_troel && F != Family::kTrump2v2) g = KwGame::make(rng(), int(rng() % kPlayers), cfg);
        if constexpr (F == Family::kOpenMiserie) {
            g.deal.apply(kActOpenMiserie);
            while (g.deal.phase == Phase::kAuction) g.deal.apply(kActPass);
        } else if constexpr (F == Family::kClosedLowNT) {
            g.deal.apply((rng() % 3 == 0) ? kActSmallMiserie : ((rng() % 2 == 0) ? kActGrandMiserie : kActPiccolo));
            while (g.deal.phase == Phase::kAuction) g.deal.apply(kActPass);
        }
        return g;
    }

    bool learns(const KwGame& g) const {
        if (g.deal.phase == Phase::kDiscard || g.deal.phase == Phase::kPlay) {
            return g.deal.contract.family() == F;
        }
        return false;
    }

    int autoAction(const KwGame& g, std::mt19937_64&) const { return RuleAgent::act(g.deal); }

    int encode(const KwGame& g, int seat, float* state, float* history) const {
        return PlayFeatures::encodeStateAndHistory(g.deal, seat, state, history);
    }

    void encodeAction(const KwGame& g, int seat, int action, float* out) const {
        PlayFeatures::encodeAction(g.deal, seat, action, out);
    }

    int actionSlot(const KwGame& g, int /*seat*/, int action) const { return PlayFeatures::actionSlot(g.deal, action); }

    void encodeBelief(const KwGame& g, int seat, std::int8_t* targets, float* marginals) const {
        PlayFeatures::encodeBelief(g.deal, seat, kBeliefSeats, targets, marginals);
    }

    float reward(const KwGame& g, int seat) const {
        if (g.deal.contract.kind == ContractKind::kNone || g.deal.contract.family() != F) return 0.0f;
        return float(g.deal.scores[std::size_t(seat)]) / roleRewardScale(g.deal.contract, seat);
    }
};

// ------------------------------------------------------------------ Bidding Encoder

struct KwBidEncoder {
    static constexpr int kFeatDim = 154;
    static constexpr int kHistDim = 49;  // 4 rel seat + 44 bid slot + 1 level/13
    static constexpr int kMaxHist = 32;
    static constexpr int kNumBids = kNumBidActions;  // 44
    static constexpr bool kSeatReward = true;

    Config cfg = Config::pagat();

    KwGame newGame(std::mt19937_64& rng) const { return KwGame::make(rng(), int(rng() % kPlayers), cfg); }

    bool isBid(const KwGame& g) const {
        return g.deal.phase == Phase::kAuction || g.deal.phase == Phase::kTroelChoice;
    }

    int bidSlot(const KwGame& /*g*/, int /*seat*/, int action) const { return bidSlotOf(action); }

    int encode(const KwGame& g, int seat, float* feat, float* hist) const {
        const Deal& d = g.deal;
        const Mask h = d.hands[std::size_t(seat)];
        int o = 0;

        // [0..52): raw hand in ascending bidding suit order S(0) < C(1) < D(2) < H(3)
        Mask m = h;
        while (m) {
            const int c = lowestCard(m);
            feat[o + c] = 1.0f;
            m &= m - 1;
        }
        o += kCards;

        // [52..76): per-suit summary (4 x 6: len/13, A, K, Q, J, est_tricks/13)
        for (int suit = 0; suit < kSuits; ++suit) {
            const Mask sb = suitBits(h, suit);
            feat[o++] = float(popcount(sb)) / 13.0f;
            feat[o++] = (sb & (Mask(1) << kRankA)) ? 1.0f : 0.0f;
            feat[o++] = (sb & (Mask(1) << kRankK)) ? 1.0f : 0.0f;
            feat[o++] = (sb & (Mask(1) << kRankQ)) ? 1.0f : 0.0f;
            feat[o++] = (sb & (Mask(1) << kRankJ)) ? 1.0f : 0.0f;
            feat[o++] = float(RuleAgent::estimatedTricksAsTrump(h, suit)) / 13.0f;
        }

        // [76..78): Misere danger features (13-card and best-discard 12-card)
        feat[o++] = float(std::min(10.0, RuleAgent::miserieDanger(h, false))) / 10.0f;
        feat[o++] = float(std::min(10.0, RuleAgent::miserieDanger(h, true))) / 10.0f;

        // [78..82): relative dealer seat
        feat[o + (d.dealer - seat + kPlayers) % kPlayers] = 1.0f;
        o += 4;

        // [82..88): turn & Troel flags
        feat[o++] = d.first_turn[std::size_t(seat)] ? 1.0f : 0.0f;
        feat[o++] = d.has_troel ? 1.0f : 0.0f;
        feat[o++] = d.troel_royal ? 1.0f : 0.0f;
        feat[o++] = (d.troel_caller == seat) ? 1.0f : 0.0f;
        feat[o++] = (d.troel_partner == seat) ? 1.0f : 0.0f;
        feat[o++] = (d.phase == Phase::kTroelChoice) ? 1.0f : 0.0f;

        // [88..96): Troel caller & partner relative seat
        if (d.troel_caller >= 0) feat[o + (d.troel_caller - seat + kPlayers) % kPlayers] = 1.0f;
        o += 4;
        if (d.troel_partner >= 0) feat[o + (d.troel_partner - seat + kPlayers) % kPlayers] = 1.0f;
        o += 4;

        // [96..114): standing highest contract (kind 10, level/13, suit 5, explicit suit_rank s/3, rank/84)
        feat[o + int(d.highest_kind)] = 1.0f;
        o += 10;
        feat[o++] = float(d.highest_level) / 13.0f;
        feat[o + std::min(kNoTrump, std::max(0, d.highest_suit))] = 1.0f;
        o += 5;
        feat[o++] = (d.highest_suit >= 0 && d.highest_suit < kSuits) ? (float(d.highest_suit) / 3.0f) : -1.0f;
        feat[o++] = float(d.highest_rank) / 84.0f;

        // [114..154): per-relative-seat auction state (4 x 10)
        for (int rel = 0; rel < kPlayers; ++rel) {
            const int s = (seat + rel) % kPlayers;
            const auto st = d.status[std::size_t(s)];
            feat[o++] = (st == SeatStatus::kPassed) ? 1.0f : 0.0f;
            feat[o++] = (st == SeatStatus::kWaiting) ? 1.0f : 0.0f;
            feat[o++] = (st == SeatStatus::kProposed) ? 1.0f : 0.0f;
            feat[o++] = (st == SeatStatus::kPartner || st == SeatStatus::kBrokenPartner) ? 1.0f : 0.0f;
            feat[o++] = (st == SeatStatus::kSolo || st == SeatStatus::kAbondance || st == SeatStatus::kSlam) ? 1.0f : 0.0f;
            feat[o++] = (st == SeatStatus::kNegative) ? 1.0f : 0.0f;
            feat[o++] = d.is_speaker[std::size_t(s)] ? 1.0f : 0.0f;
            const int lp = d.live_prop_suit[std::size_t(s)];
            const int bs = d.bound_suit[std::size_t(s)];
            feat[o++] = (lp >= 0) ? (float(lp + 1) / 4.0f) : 0.0f;
            feat[o++] = (bs >= 0) ? (float(bs + 1) / 4.0f) : 0.0f;
            feat[o++] = float(d.seat_rank[std::size_t(s)]) / 84.0f;
        }

        // Auction history [n_hist, 49]
        const int total = int(d.bid_history.size());
        const int start = std::max(0, total - kMaxHist);
        const int n_hist = total - start;
        for (int i = 0; i < n_hist; ++i) {
            const auto& ev = d.bid_history[std::size_t(start + i)];
            float* row = hist + std::size_t(i) * kHistDim;
            row[(ev.seat - seat + kPlayers) % kPlayers] = 1.0f;
            const int slot = bidSlotOf(ev.action);
            if (slot >= 0 && slot < kNumBids) row[4 + slot] = 1.0f;
            row[48] = float(ev.level) / 13.0f;
        }
        return n_hist;
    }

    float reward(const KwGame& g, int seat) const { return float(g.deal.scores[std::size_t(seat)]) / 20.0f; }

    int baselineBid(const KwGame& g, std::mt19937_64&) const { return RuleAgent::chooseBid(g.deal); }
};

}  // namespace kw
