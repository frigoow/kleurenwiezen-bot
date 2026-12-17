#pragma once
// Complete Kleurenwiezen Deal state machine implementing Pagat's rules (docs/RULES.md):
//   Stage 1: Automatic Troel / Royal Troel detection from dealt hands
//   Stage 2: Clockwise proposals, Wait, Accept, Solo, Abondance, Negative, Solo Slam
//   Stage 3: Clockwise competitive raising, Pass Parole, broken-partnership Solo pivots
//   TroelChoice: Troel partner keeps default trump (8) or switches trump (9)
//   Discard: Small Misere 1-card face-down discard by each player
//   Play: 12-trick (Small Misere) or 13-trick play, Open Misere reveal after trick 1, exact scoring

#include "kw/action.h"
#include "kw/card.h"
#include "kw/config.h"
#include "kw/contract.h"

#include <algorithm>
#include <array>
#include <cstdint>
#include <random>
#include <stdexcept>
#include <vector>

namespace kw {

enum class Phase : std::uint8_t {
    kAuction = 0,
    kTroelChoice = 1,
    kDiscard = 2,
    kPlay = 3,
    kFinished = 4
};

enum class SeatStatus : std::uint8_t {
    kFree = 0,          // uncommitted: may propose, accept, bid special, pass (or Wait on seat 0 turn 1)
    kWaiting = 1,       // dealer's left after Wait: next turn may only accept a live proposal or pass
    kProposed = 2,      // currently holds an active proposal (expires when turn returns)
    kPartner = 3,       // committed in a 2v2 partnership
    kBrokenPartner = 4, // partner passed: bound to suit, must pivot to Solo in suit or pass
    kSolo = 5,          // committed to Solo in bound_suit
    kAbondance = 6,     // committed to Abondance in bound_suit
    kSlam = 7,          // committed to Solo Slam in bound_suit
    kNegative = 8,      // committed to a negative contract (Misere / Piccolo)
    kPassed = 9         // permanently out of the auction
};

struct BidEvent {
    int seat = -1;
    int action = kActPass;
    int level = 0;  // concrete trick level when action is Accept/Solo/Abondance/Troel
};

struct PlayEvent {
    int seat = -1;
    int card = kNoCard;
};

struct Deal {
    Config cfg = Config::pagat();
    int dealer = 0;
    Phase phase = Phase::kAuction;
    int to_move = 1;

    // Hands & cards
    std::array<Mask, kPlayers> init_hands{};
    std::array<Mask, kPlayers> hands{};
    std::array<int, kPlayers> discards{kNoCard, kNoCard, kNoCard, kNoCard};
    int discard_count = 0;

    // Stage 1: Troel public state
    bool has_troel = false;
    bool troel_royal = false;
    int troel_caller = -1;
    int troel_partner = -1;
    int troel_called_card = kNoCard;

    // Auction state
    std::array<SeatStatus, kPlayers> status{};
    std::array<bool, kPlayers> first_turn{true, true, true, true};
    std::array<std::array<std::uint8_t, kSuits>, kPlayers> prop_count{};
    std::array<std::uint8_t, kPlayers> ever_proposed_mask{};
    std::array<int, kPlayers> live_prop_suit{-1, -1, -1, -1};
    std::array<int, kPlayers> bound_suit{-1, -1, -1, -1};
    std::array<int, kPlayers> partner_of{-1, -1, -1, -1};
    std::array<bool, kPlayers> is_speaker{};
    std::array<bool, kPlayers> is_orig_acceptor{};
    std::array<bool, kPlayers> parole_used{};
    std::array<bool, kPlayers> parole_pending{};
    std::array<ContractKind, kPlayers> seat_kind{};
    std::array<int, kPlayers> seat_level{};
    std::array<int, kPlayers> seat_rank{};

    int highest_rank = 0;
    ContractKind highest_kind = ContractKind::kNone;
    int highest_suit = kNoTrump;
    int highest_level = 0;
    std::vector<BidEvent> bid_history;

    // Resolved contract & play state
    Contract contract{};
    bool open_miserie_visible = false;
    int trick_idx = 0;
    int trick_leader = 0;
    int trick_len = 0;
    std::array<int, kPlayers> trick_cards{kNoCard, kNoCard, kNoCard, kNoCard};
    std::array<int, kPlayers> trick_seats{-1, -1, -1, -1};
    std::array<int, kPlayers> tricks_won{0, 0, 0, 0};
    std::array<std::uint8_t, kPlayers> void_mask{};  // bit s = seat showed void in suit s
    std::vector<PlayEvent> play_history;

    // Terminal scores (zero-sum across seats 0..3)
    std::array<int, kPlayers> scores{0, 0, 0, 0};

    // ------------------------------------------------------------------ construction

    static Deal fromHands(const std::array<Mask, kPlayers>& dealt, int dealer_seat = 0, Config c = Config::pagat()) {
        Deal d;
        d.cfg = c;
        d.dealer = ((dealer_seat % kPlayers) + kPlayers) % kPlayers;
        d.init_hands = dealt;
        d.hands = dealt;
        d.phase = Phase::kAuction;
        d.to_move = (d.dealer + 1) % kPlayers;
        d.detectTroel();
        return d;
    }

    static Deal deal(std::uint64_t seed, int dealer_seat = 0, Config c = Config::pagat()) {
        std::mt19937_64 rng(seed);
        return deal(rng, dealer_seat, c);
    }

    static Deal deal(std::mt19937_64& rng, int dealer_seat = 0, Config c = Config::pagat()) {
        std::array<int, kCards> deck{};
        for (int i = 0; i < kCards; ++i) deck[std::size_t(i)] = i;
        std::shuffle(deck.begin(), deck.end(), rng);
        std::array<Mask, kPlayers> h{};
        for (int s = 0; s < kPlayers; ++s) {
            for (int k = 0; k < kHandSize; ++k) h[std::size_t(s)] |= cardBit(deck[std::size_t(s * kHandSize + k)]);
        }
        return fromHands(h, dealer_seat, c);
    }

    // ------------------------------------------------------------------ helpers

    bool finished() const { return phase == Phase::kFinished; }

    int totalTricks() const { return contract.totalTricks(); }

    int tricksRemaining() const {
        if (phase != Phase::kPlay) return 0;
        return totalTricks() - trick_idx;
    }

    /** Team id for 2-team contracts (0 = declarer side, 1 = defenders); seat id otherwise. */
    int team(int seat) const {
        if (contract.kind != ContractKind::kNone && contract.isTwoTeam()) {
            return contract.isDeclarerSide(seat) ? 0 : 1;
        }
        return seat;
    }

    double payoff(int seat) const { return double(scores[std::size_t(seat)]); }

    bool isUncommitted(int s) const {
        return status[std::size_t(s)] == SeatStatus::kFree || status[std::size_t(s)] == SeatStatus::kWaiting ||
               status[std::size_t(s)] == SeatStatus::kProposed;
    }

    bool anyUncommitted() const {
        for (int s = 0; s < kPlayers; ++s)
            if (isUncommitted(s)) return true;
        return false;
    }

    bool hasPotentialPartner(int seat) const {
        for (int o = 0; o < kPlayers; ++o) {
            if (o != seat && isUncommitted(o)) return true;
        }
        return false;
    }

    /** True if another seat has already committed to a partnership or Solo in `suit`. */
    bool suitTakenByOther(int seat, int suit) const {
        for (int o = 0; o < kPlayers; ++o) {
            if (o == seat) continue;
            const auto st = status[std::size_t(o)];
            if ((st == SeatStatus::kPartner || st == SeatStatus::kBrokenPartner || st == SeatStatus::kSolo) &&
                bound_suit[std::size_t(o)] == suit) {
                return true;
            }
        }
        return false;
    }

    /** Returns proposer seat of a currently live proposal in `suit` (from someone != seat), or -1. */
    int liveProposerOf(int seat, int suit) const {
        for (int o = 0; o < kPlayers; ++o) {
            if (o != seat && status[std::size_t(o)] == SeatStatus::kProposed && live_prop_suit[std::size_t(o)] == suit)
                return o;
        }
        return -1;
    }

    bool hasSuitCard(int seat, int suit) const { return suitBits(hands[std::size_t(seat)], suit) != 0; }

    // ------------------------------------------------------------------ legal actions

    std::vector<int> legalActions() const {
        std::vector<int> out;
        if (phase == Phase::kFinished) return out;
        if (phase == Phase::kAuction) {
            legalAuctionActions(out);
            return out;
        }
        if (phase == Phase::kTroelChoice) {
            out.push_back(kActTroelKeep);
            const int def_suit = cardSuit(troel_called_card);
            for (int s = 0; s < kSuits; ++s) {
                if (s != def_suit) out.push_back(actTroelSwitch(s));
            }
            return out;
        }
        if (phase == Phase::kDiscard) {
            Mask m = hands[std::size_t(to_move)];
            while (m) {
                const int c = lowestCard(m);
                out.push_back(c);
                m &= m - 1;
            }
            return out;
        }
        // Phase::kPlay
        Mask m = legalCardMask();
        while (m) {
            const int c = lowestCard(m);
            out.push_back(c);
            m &= m - 1;
        }
        return out;
    }

    Mask legalCardMask() const {
        if (phase != Phase::kPlay) return 0;
        const Mask h = hands[std::size_t(to_move)];
        // Forced opening lead in Troel:
        //   - Default trump (target 8): troel_partner must lead troel_called_card.
        //   - Switched trump (target 9): troel_caller must lead Ace of chosen trump suit.
        if (trick_idx == 0 && trick_len == 0 && contract.kind == ContractKind::kTroel) {
            const int forced = contract.troel_switched ? makeCard(contract.suit, kRankA) : contract.troel_called_card;
            if (h & cardBit(forced)) return cardBit(forced);
        }
        if (trick_len == 0) return h;
        const int led_suit = cardSuit(trick_cards[0]);
        const Mask follow = h & suitMask(led_suit);
        return follow ? follow : h;
    }

    // ------------------------------------------------------------------ apply

    void apply(int action) {
        if (phase == Phase::kFinished) throw std::logic_error("kw::Deal::apply on finished deal");
        if (phase == Phase::kAuction) {
            applyAuction(action);
            return;
        }
        if (phase == Phase::kTroelChoice) {
            applyTroelChoice(action);
            return;
        }
        if (phase == Phase::kDiscard) {
            applyDiscard(action);
            return;
        }
        applyPlay(action);
    }

private:
    void detectTroel() {
        if (!cfg.allow_troel) return;
        for (int s = 0; s < kPlayers; ++s) {
            const int aces = popcount(hands[std::size_t(s)] & kAcesMask);
            if (aces == 3) {
                has_troel = true;
                troel_royal = false;
                troel_caller = s;
                for (int o = 0; o < kPlayers; ++o) {
                    if (o != s && (hands[std::size_t(o)] & kAcesMask)) {
                        troel_partner = o;
                        troel_called_card = lowestCard(hands[std::size_t(o)] & kAcesMask);
                        break;
                    }
                }
                highest_kind = ContractKind::kTroel;
                highest_rank = contractRank(ContractKind::kTroel, 8, kSpades);
                highest_level = 8;
                highest_suit = kNoTrump;
                return;
            }
            if (aces == 4 && cfg.allow_royal_troel) {
                has_troel = true;
                troel_royal = true;
                troel_caller = s;
                int called = kNoCard;
                for (int r = kRankK; r >= kRank2; --r) {
                    const int c = makeCard(kHearts, r);
                    if (!(hands[std::size_t(s)] & cardBit(c))) {
                        called = c;
                        break;
                    }
                }
                troel_called_card = called;
                for (int o = 0; o < kPlayers; ++o) {
                    if (o != s && (hands[std::size_t(o)] & cardBit(called))) {
                        troel_partner = o;
                        break;
                    }
                }
                highest_kind = ContractKind::kTroel;
                highest_rank = contractRank(ContractKind::kTroel, 8, kSpades);
                highest_level = 8;
                highest_suit = kNoTrump;
                return;
            }
        }
    }

    void addNegativeBids(std::vector<int>& out, int min_allowed_rank) const {
        // Negative contracts allow matching an existing identical negative contract (simultaneous declarers)
        // or beating a strictly lower contract.
        auto canNeg = [&](ContractKind k) {
            const int r = contractRank(k, 0, 0);
            if (highest_kind == k) return r >= min_allowed_rank;
            return r > highest_rank && r >= min_allowed_rank;
        };
        if (canNeg(ContractKind::kSmallMiserie)) out.push_back(kActSmallMiserie);
        if (cfg.allow_piccolo && canNeg(ContractKind::kPiccolo)) out.push_back(kActPiccolo);
        if (canNeg(ContractKind::kGrandMiserie)) out.push_back(kActGrandMiserie);
        if (canNeg(ContractKind::kOpenMiserie)) out.push_back(kActOpenMiserie);
    }

    void addAbondanceAndSlam(std::vector<int>& out, int seat, int suit_only) const {
        for (int lvl = 9; lvl <= 12; ++lvl) {
            for (int s = 0; s < kSuits; ++s) {
                if (suit_only >= 0 && s != suit_only) continue;
                if (!hasSuitCard(seat, s)) continue;
                if (contractRank(ContractKind::kAbondance, lvl, s) > highest_rank) out.push_back(actAbondance(lvl, s));
            }
        }
        for (int s = 0; s < kSuits; ++s) {
            if (suit_only >= 0 && s != suit_only) continue;
            if (!hasSuitCard(seat, s)) continue;
            if (contractRank(ContractKind::kSoloSlam, 13, s) > highest_rank) out.push_back(actSoloSlam(s));
        }
    }

    void legalAuctionActions(std::vector<int>& out) const {
        const int s = to_move;
        const SeatStatus st = status[std::size_t(s)];

        // Pass is always legal in the auction
        out.push_back(kActPass);

        if (st == SeatStatus::kWaiting) {
            // Dealer's left after Wait: may ONLY accept a currently live proposal or pass
            for (int suit = 0; suit < kSuits; ++suit) {
                if (liveProposerOf(s, suit) >= 0 && hasSuitCard(s, suit) && minAcceptLevel(suit, highest_rank) > 0) {
                    out.push_back(actAccept(suit));
                }
            }
            return;
        }

        if (st == SeatStatus::kFree) {
            if (has_troel) {
                // Troel overbid stage: only contracts strictly higher than Troel
                const int troel_r = contractRank(ContractKind::kTroel, 8, kSpades);
                addNegativeBids(out, troel_r + 1);
                if (first_turn[std::size_t(s)]) addAbondanceAndSlam(out, s, -1);
                return;
            }
            // Wait: dealer's left, first turn only
            if (s == (dealer + 1) % kPlayers && first_turn[std::size_t(s)]) {
                out.push_back(kActWait);
            }
            const bool pot_partner = hasPotentialPartner(s);
            // Propose suit
            if (pot_partner) {
                for (int suit = 0; suit < kSuits; ++suit) {
                    if (!hasSuitCard(s, suit)) continue;
                    if (int(prop_count[std::size_t(s)][std::size_t(suit)]) >= cfg.max_proposals_per_suit) continue;
                    if (liveProposerOf(s, suit) >= 0) continue;
                    if (suitTakenByOther(s, suit)) continue;
                    if (minAcceptLevel(suit, highest_rank) == 0) continue;
                    out.push_back(actPropose(suit));
                }
            }
            // Accept another seat's live proposal
            for (int suit = 0; suit < kSuits; ++suit) {
                if (liveProposerOf(s, suit) >= 0 && hasSuitCard(s, suit) && minAcceptLevel(suit, highest_rank) > 0) {
                    out.push_back(actAccept(suit));
                }
            }
            // Solo: legal in suit previously proposed by s (now expired), OR in any free suit if no potential partner
            for (int suit = 0; suit < kSuits; ++suit) {
                if (!hasSuitCard(s, suit)) continue;
                if (suitTakenByOther(s, suit)) continue;
                const bool prev_prop = ((ever_proposed_mask[std::size_t(s)] >> suit) & 1) != 0;
                if (!prev_prop && pot_partner) continue;
                if (minSoloLevel(suit, highest_rank, cfg) > 0) out.push_back(actSolo(suit));
            }
            // Negative contracts
            addNegativeBids(out, 1);
            // Abondance & Solo Slam (first turn only)
            if (first_turn[std::size_t(s)]) addAbondanceAndSlam(out, s, -1);
            return;
        }

        if (st == SeatStatus::kPartner) {
            const int suit = bound_suit[std::size_t(s)];
            const int lvl = minAcceptLevel(suit, highest_rank);
            if (lvl > 0) {
                out.push_back(actAccept(suit));
                if (cfg.allow_pass_parole && lvl >= 11 && is_orig_acceptor[std::size_t(s)] &&
                    !parole_used[std::size_t(s)]) {
                    out.push_back(kActPassParole);
                }
            }
            return;
        }

        if (st == SeatStatus::kBrokenPartner) {
            const int suit = bound_suit[std::size_t(s)];
            if (minSoloLevel(suit, highest_rank, cfg) > 0) out.push_back(actSolo(suit));
            return;
        }

        if (st == SeatStatus::kSolo) {
            const int suit = bound_suit[std::size_t(s)];
            if (minSoloLevel(suit, highest_rank, cfg) > 0) out.push_back(actSolo(suit));
            return;
        }

        if (st == SeatStatus::kAbondance) {
            // Bound to same trump suit; may raise to higher Abondance or Solo Slam in same suit
            addAbondanceAndSlam(out, s, bound_suit[std::size_t(s)]);
            return;
        }

        if (st == SeatStatus::kNegative) {
            // Bound to negative contracts: may only raise to a negative contract strictly higher than own current
            addNegativeBids(out, seat_rank[std::size_t(s)] + 1);
            return;
        }
    }

    void setHighest(ContractKind kind, int level, int suit) {
        highest_kind = kind;
        highest_level = level;
        highest_suit = suit;
        highest_rank = contractRank(kind, level, suit);
    }

    void applyAuction(int action) {
        const auto legal = legalActions();
        if (std::find(legal.begin(), legal.end(), action) == legal.end()) {
            throw std::invalid_argument("kw::Deal: illegal auction action " + actionName(action));
        }

        const int s = to_move;
        const SeatStatus st = status[std::size_t(s)];
        first_turn[std::size_t(s)] = false;
        int recorded_level = 0;

        if (action == kActPass) {
            if (st == SeatStatus::kPartner) {
                const int p = partner_of[std::size_t(s)];
                partner_of[std::size_t(s)] = -1;
                is_speaker[std::size_t(s)] = false;
                parole_pending[std::size_t(s)] = false;
                status[std::size_t(s)] = SeatStatus::kPassed;
                // Partner remains bound to the suit and may pivot to Solo (or Pass)
                if (p >= 0 && status[std::size_t(p)] == SeatStatus::kPartner) {
                    partner_of[std::size_t(p)] = -1;
                    is_speaker[std::size_t(p)] = false;
                    parole_pending[std::size_t(p)] = false;
                    status[std::size_t(p)] = SeatStatus::kBrokenPartner;
                }
            } else {
                status[std::size_t(s)] = SeatStatus::kPassed;
                live_prop_suit[std::size_t(s)] = -1;
            }
        } else if (action == kActWait) {
            status[std::size_t(s)] = SeatStatus::kWaiting;
        } else if (action >= kActProposeBase && action < kActProposeBase + kSuits) {
            const int suit = action - kActProposeBase;
            status[std::size_t(s)] = SeatStatus::kProposed;
            live_prop_suit[std::size_t(s)] = suit;
            ++prop_count[std::size_t(s)][std::size_t(suit)];
            ever_proposed_mask[std::size_t(s)] |= std::uint8_t(1u << suit);
        } else if (action >= kActAcceptBase && action < kActAcceptBase + kSuits) {
            const int suit = action - kActAcceptBase;
            const int lvl = minAcceptLevel(suit, highest_rank);
            recorded_level = lvl;
            if (st == SeatStatus::kPartner) {
                const int p = partner_of[std::size_t(s)];
                seat_kind[std::size_t(s)] = seat_kind[std::size_t(p)] = ContractKind::kAccept;
                seat_level[std::size_t(s)] = seat_level[std::size_t(p)] = lvl;
                const int r = contractRank(ContractKind::kAccept, lvl, suit);
                seat_rank[std::size_t(s)] = seat_rank[std::size_t(p)] = r;
                parole_pending[std::size_t(s)] = false;
            } else {
                const int p = liveProposerOf(s, suit);
                live_prop_suit[std::size_t(p)] = -1;
                live_prop_suit[std::size_t(s)] = -1;
                status[std::size_t(p)] = SeatStatus::kPartner;
                status[std::size_t(s)] = SeatStatus::kPartner;
                bound_suit[std::size_t(p)] = bound_suit[std::size_t(s)] = suit;
                partner_of[std::size_t(p)] = s;
                partner_of[std::size_t(s)] = p;
                is_speaker[std::size_t(p)] = false;
                is_speaker[std::size_t(s)] = true;
                is_orig_acceptor[std::size_t(p)] = false;
                is_orig_acceptor[std::size_t(s)] = true;
                parole_used[std::size_t(p)] = parole_used[std::size_t(s)] = false;
                parole_pending[std::size_t(p)] = parole_pending[std::size_t(s)] = false;
                seat_kind[std::size_t(p)] = seat_kind[std::size_t(s)] = ContractKind::kAccept;
                seat_level[std::size_t(p)] = seat_level[std::size_t(s)] = lvl;
                const int r = contractRank(ContractKind::kAccept, lvl, suit);
                seat_rank[std::size_t(p)] = seat_rank[std::size_t(s)] = r;
            }
            setHighest(ContractKind::kAccept, lvl, suit);
        } else if (action == kActPassParole) {
            const int p = partner_of[std::size_t(s)];
            parole_used[std::size_t(s)] = parole_used[std::size_t(p)] = true;
            is_speaker[std::size_t(s)] = false;
            is_speaker[std::size_t(p)] = true;
            parole_pending[std::size_t(p)] = true;
        } else if (action >= kActSoloBase && action < kActSoloBase + kSuits) {
            const int suit = action - kActSoloBase;
            const int lvl = minSoloLevel(suit, highest_rank, cfg);
            recorded_level = lvl;
            status[std::size_t(s)] = SeatStatus::kSolo;
            bound_suit[std::size_t(s)] = suit;
            seat_kind[std::size_t(s)] = ContractKind::kSolo;
            seat_level[std::size_t(s)] = lvl;
            seat_rank[std::size_t(s)] = contractRank(ContractKind::kSolo, lvl, suit);
            setHighest(ContractKind::kSolo, lvl, suit);
        } else if (action == kActSmallMiserie || action == kActPiccolo || action == kActGrandMiserie ||
                   action == kActOpenMiserie) {
            const ContractKind k = action == kActSmallMiserie   ? ContractKind::kSmallMiserie
                                   : action == kActPiccolo      ? ContractKind::kPiccolo
                                   : action == kActGrandMiserie ? ContractKind::kGrandMiserie
                                                                : ContractKind::kOpenMiserie;
            const int lvl = (k == ContractKind::kPiccolo) ? 1 : 0;
            recorded_level = lvl;
            status[std::size_t(s)] = SeatStatus::kNegative;
            seat_kind[std::size_t(s)] = k;
            seat_level[std::size_t(s)] = lvl;
            seat_rank[std::size_t(s)] = contractRank(k, lvl, kNoTrump);
            setHighest(k, lvl, kNoTrump);
        } else if (action >= kActAbondanceBase && action < kActAbondanceBase + 16) {
            const int d = action - kActAbondanceBase;
            const int lvl = 9 + d / kSuits;
            const int suit = d % kSuits;
            recorded_level = lvl;
            status[std::size_t(s)] = SeatStatus::kAbondance;
            bound_suit[std::size_t(s)] = suit;
            seat_kind[std::size_t(s)] = ContractKind::kAbondance;
            seat_level[std::size_t(s)] = lvl;
            seat_rank[std::size_t(s)] = contractRank(ContractKind::kAbondance, lvl, suit);
            setHighest(ContractKind::kAbondance, lvl, suit);
        } else if (action >= kActSoloSlamBase && action < kActSoloSlamBase + kSuits) {
            const int suit = action - kActSoloSlamBase;
            recorded_level = 13;
            status[std::size_t(s)] = SeatStatus::kSlam;
            bound_suit[std::size_t(s)] = suit;
            seat_kind[std::size_t(s)] = ContractKind::kSoloSlam;
            seat_level[std::size_t(s)] = 13;
            seat_rank[std::size_t(s)] = contractRank(ContractKind::kSoloSlam, 13, suit);
            setHighest(ContractKind::kSoloSlam, 13, suit);
        }

        bid_history.push_back({s, action, recorded_level});
        advanceAuction(s);
    }

    void advanceAuction(int last_seat) {
        // Stage 2: visit uncommitted seats clockwise until every seat is committed
        if (anyUncommitted()) {
            for (int off = 1; off <= kPlayers; ++off) {
                const int nxt = (last_seat + off) % kPlayers;
                if (isUncommitted(nxt)) {
                    // Expire live proposal when turn returns to proposer
                    if (status[std::size_t(nxt)] == SeatStatus::kProposed) {
                        live_prop_suit[std::size_t(nxt)] = -1;
                        status[std::size_t(nxt)] = SeatStatus::kFree;
                    }
                    to_move = nxt;
                    return;
                }
            }
        }

        // Stage 3: visit active competing speakers clockwise until none need to act
        for (int off = 1; off <= kPlayers; ++off) {
            const int nxt = (last_seat + off) % kPlayers;
            const auto st = status[std::size_t(nxt)];
            const bool active_speaker =
                (st == SeatStatus::kPartner && is_speaker[std::size_t(nxt)]) || st == SeatStatus::kBrokenPartner ||
                st == SeatStatus::kSolo || st == SeatStatus::kAbondance || st == SeatStatus::kSlam ||
                st == SeatStatus::kNegative;
            if (!active_speaker) continue;
            const bool needs_action =
                (st == SeatStatus::kBrokenPartner) || parole_pending[std::size_t(nxt)] ||
                (seat_rank[std::size_t(nxt)] < highest_rank);
            if (needs_action) {
                to_move = nxt;
                return;
            }
        }

        // Auction finished: resolve winning contract
        finalizeAuction();
    }

    void finalizeAuction() {
        // Check if Troel stands un-overbid
        if (has_troel && highest_kind == ContractKind::kTroel) {
            contract = Contract{};
            contract.kind = ContractKind::kTroel;
            contract.level = 8;
            contract.suit = cardSuit(troel_called_card);
            contract.declarer = troel_caller;
            contract.partner = troel_partner;
            contract.troel_royal = troel_royal;
            contract.troel_called_card = troel_called_card;
            phase = Phase::kTroelChoice;
            to_move = troel_partner;
            return;
        }

        if (highest_rank == 0 || highest_kind == ContractKind::kNone) {
            // Pass-out (all 4 passed): cards thrown in, score 0
            contract = Contract{};
            phase = Phase::kFinished;
            scores = {0, 0, 0, 0};
            return;
        }

        contract = Contract{};
        contract.kind = highest_kind;
        contract.level = highest_level;
        contract.suit = highest_suit;

        if (isNegativeContract(highest_kind)) {
            contract.multi_mask = 0;
            for (int s = 0; s < kPlayers; ++s) {
                if (status[std::size_t(s)] == SeatStatus::kNegative && seat_rank[std::size_t(s)] == highest_rank) {
                    contract.multi_mask |= std::uint8_t(1u << s);
                    if (contract.declarer < 0) contract.declarer = s;
                }
            }
            if (highest_kind == ContractKind::kSmallMiserie) {
                phase = Phase::kDiscard;
                discard_count = 0;
                to_move = (dealer + 1) % kPlayers;
                return;
            }
            startPlay((dealer + 1) % kPlayers);
            return;
        }

        if (highest_kind == ContractKind::kAccept) {
            for (int s = 0; s < kPlayers; ++s) {
                if (status[std::size_t(s)] == SeatStatus::kPartner && seat_rank[std::size_t(s)] == highest_rank) {
                    if (!is_orig_acceptor[std::size_t(s)]) {
                        contract.declarer = s;
                        contract.partner = partner_of[std::size_t(s)];
                    } else {
                        contract.partner = s;
                        contract.declarer = partner_of[std::size_t(s)];
                    }
                    break;
                }
            }
            startPlay((dealer + 1) % kPlayers);
            return;
        }

        // 1v3 trump contracts: Solo, Abondance, Solo Slam
        for (int s = 0; s < kPlayers; ++s) {
            const auto st = status[std::size_t(s)];
            if ((st == SeatStatus::kSolo || st == SeatStatus::kAbondance || st == SeatStatus::kSlam) &&
                seat_rank[std::size_t(s)] == highest_rank) {
                contract.declarer = s;
                break;
            }
        }
        const int leader =
            (highest_kind == ContractKind::kAbondance || highest_kind == ContractKind::kSoloSlam)
                ? contract.declarer
                : (dealer + 1) % kPlayers;
        startPlay(leader);
    }

    void applyTroelChoice(int action) {
        const auto legal = legalActions();
        if (std::find(legal.begin(), legal.end(), action) == legal.end()) {
            throw std::invalid_argument("kw::Deal: illegal troel choice " + actionName(action));
        }
        if (action == kActTroelKeep) {
            contract.level = 8;
            contract.suit = cardSuit(troel_called_card);
            contract.troel_switched = false;
            bid_history.push_back({to_move, action, 8});
            startPlay(troel_partner);
        } else {
            const int new_suit = action - kActTroelSwitchBase;
            contract.level = 9;
            contract.suit = new_suit;
            contract.troel_switched = true;
            bid_history.push_back({to_move, action, 9});
            startPlay(troel_caller);
        }
    }

    void applyDiscard(int card) {
        if (!isCardAction(card) || !(hands[std::size_t(to_move)] & cardBit(card))) {
            throw std::invalid_argument("kw::Deal: illegal discard card");
        }
        hands[std::size_t(to_move)] &= ~cardBit(card);
        discards[std::size_t(to_move)] = card;
        ++discard_count;
        if (discard_count == kPlayers) {
            startPlay((dealer + 1) % kPlayers);
        } else {
            to_move = (to_move + 1) % kPlayers;
        }
    }

    void startPlay(int leader) {
        phase = Phase::kPlay;
        trick_idx = 0;
        trick_leader = leader;
        trick_len = 0;
        to_move = leader;
        open_miserie_visible = false;
    }

    void applyPlay(int card) {
        if (!isCardAction(card) || !(legalCardMask() & cardBit(card))) {
            throw std::invalid_argument("kw::Deal: illegal card play " + cardName(card));
        }
        const int s = to_move;
        hands[std::size_t(s)] &= ~cardBit(card);
        if (trick_len > 0) {
            const int led_suit = cardSuit(trick_cards[0]);
            if (cardSuit(card) != led_suit) void_mask[std::size_t(s)] |= std::uint8_t(1u << led_suit);
        }
        trick_cards[std::size_t(trick_len)] = card;
        trick_seats[std::size_t(trick_len)] = s;
        play_history.push_back({s, card});
        ++trick_len;

        if (trick_len < kPlayers) {
            to_move = (s + 1) % kPlayers;
            return;
        }

        // Resolve trick
        const int trump = hasTrump(contract.kind) ? contract.suit : kNoTrump;
        int win_i = 0;
        for (int i = 1; i < kPlayers; ++i) {
            const int wc = trick_cards[std::size_t(win_i)];
            const int ci = trick_cards[std::size_t(i)];
            const int ws = cardSuit(wc), cs = cardSuit(ci);
            const bool w_trump = (ws == trump), c_trump = (cs == trump);
            if (c_trump && !w_trump) {
                win_i = i;
            } else if (c_trump == w_trump && cs == ws && cardRank(ci) > cardRank(wc)) {
                win_i = i;
            }
        }
        const int winner = trick_seats[std::size_t(win_i)];
        ++tricks_won[std::size_t(winner)];
        ++trick_idx;
        trick_len = 0;
        trick_cards = {kNoCard, kNoCard, kNoCard, kNoCard};
        trick_seats = {-1, -1, -1, -1};

        // Open Misere hands become public after trick 1
        if (trick_idx == 1 && contract.kind == ContractKind::kOpenMiserie) {
            open_miserie_visible = true;
        }

        // Optional early termination when every Misere/Piccolo declarer has already busted
        bool early_done = false;
        if (cfg.early_terminate_miserie && isNegativeContract(contract.kind)) {
            const int bust_at = (contract.kind == ContractKind::kPiccolo) ? 2 : 1;
            bool any_alive = false;
            for (int p = 0; p < kPlayers; ++p) {
                if (((contract.multi_mask >> p) & 1) && tricks_won[std::size_t(p)] < bust_at) any_alive = true;
            }
            if (!any_alive) early_done = true;
        }

        if (trick_idx >= totalTricks() || early_done) {
            phase = Phase::kFinished;
            scores = scoreContract(contract, tricks_won, cfg);
        } else {
            trick_leader = winner;
            to_move = winner;
        }
    }
};

}  // namespace kw
