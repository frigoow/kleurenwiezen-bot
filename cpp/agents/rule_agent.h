#pragma once
// Baseline heuristic bidder and card player for Kleurenwiezen (M0 milestone):
//   - RuleBidder: evaluates trump length/honors (Vraag/Mee/Solo/Abondance/Slam),
//     low-card/short-suit Misere & Piccolo hands, and Troel trump keep/switch.
//   - RulePlayer: separate strategies for trump contracts (win/cash/trump/duck)
//     vs negative contracts (duck under lead, shed dangerous high cards, or
//     force Misere declarer to win when defending), plus Small Misere discard.

#include "cardbot/game.h"
#include "kw/game.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <random>
#include <vector>

namespace kw {

struct RuleAgent {
    static double suitTrickValue(Mask hand, int suit) {
        const Mask sb = suitBits(hand, suit);
        const int len = popcount(sb);
        if (len == 0) return 0.0;
        double v = 0.0;
        if (sb & (Mask(1) << kRankA)) v += 1.05;
        if (sb & (Mask(1) << kRankK)) v += (len >= 2 ? 0.80 : 0.25);
        if (sb & (Mask(1) << kRankQ)) v += (len >= 3 ? 0.55 : (len == 2 ? 0.25 : 0.05));
        if (sb & (Mask(1) << kRankJ)) v += (len >= 4 ? 0.35 : (len == 3 ? 0.15 : 0.0));
        if (len >= 5) v += 0.75 * double(len - 4);
        return v;
    }

    static double estimatedTricksAsTrump(Mask hand, int trump) {
        double est = suitTrickValue(hand, trump);
        const int tlen = popcount(suitBits(hand, trump));
        if (tlen >= 4) est += 0.45 * double(tlen - 3);
        for (int s = 0; s < kSuits; ++s) {
            if (s == trump) continue;
            const Mask sb = suitBits(hand, s);
            const int len = popcount(sb);
            if (len == 0 && tlen >= 3) est += 0.75;
            else if (len == 1 && !(sb & (Mask(1) << kRankA)) && tlen >= 3) est += 0.45;
            if (sb & (Mask(1) << kRankA)) est += 0.95;
            if (sb & (Mask(1) << kRankK)) est += (len >= 2 ? 0.60 : 0.15);
            if (sb & (Mask(1) << kRankQ)) est += (len >= 3 ? 0.30 : 0.05);
        }
        return est;
    }

    /** Estimates number of "danger" cards that risk forcing a trick in Misere (lower is better). */
    static double miserieDanger(Mask hand, bool allow_one_discard) {
        double best = 1e9;
        auto eval = [](Mask h) {
            double danger = 0.0;
            for (int s = 0; s < kSuits; ++s) {
                const Mask sb = suitBits(h, s);
                const int len = popcount(sb);
                if (len == 0) continue;
                int low_guards = 0;
                for (int r = 0; r < kRanks; ++r) {
                    if (!(sb & (Mask(1) << r))) continue;
                    // A card of rank r needs roughly r/3 lower cards in the same suit to duck safely
                    if (r <= 2) {
                        ++low_guards;
                    } else if (r <= 5) {
                        if (low_guards == 0) danger += 0.35;
                        ++low_guards;
                    } else {
                        const int needed = (r - 3) / 2;
                        if (low_guards < needed) danger += 0.6 + 0.35 * double(needed - low_guards);
                        else danger += 0.12;
                    }
                }
            }
            return danger;
        };
        if (!allow_one_discard) return eval(hand);
        Mask m = hand;
        while (m) {
            const int c = lowestCard(m);
            best = std::min(best, eval(hand & ~cardBit(c)));
            m &= m - 1;
        }
        return best;
    }

    static int chooseBid(const Deal& d) {
        const auto legal = d.legalActions();
        if (legal.size() == 1) return legal[0];
        const int s = d.to_move;
        const Mask h = d.hands[std::size_t(s)];

        auto has = [&](int a) { return std::find(legal.begin(), legal.end(), a) != legal.end(); };

        // Troel trump choice
        if (d.phase == Phase::kTroelChoice) {
            const int def_suit = cardSuit(d.troel_called_card);
            const double def_v = estimatedTricksAsTrump(h, def_suit) + 4.0;
            int best_act = kActTroelKeep;
            double best_margin = def_v - 8.0;
            for (int suit = 0; suit < kSuits; ++suit) {
                if (suit == def_suit) continue;
                if (!has(actTroelSwitch(suit))) continue;
                const double sw_v = estimatedTricksAsTrump(h, suit) + 3.8;
                if (sw_v - 9.0 > best_margin + 0.6) {
                    best_margin = sw_v - 9.0;
                    best_act = actTroelSwitch(suit);
                }
            }
            return best_act;
        }

        // Best trump suit evaluation
        int best_suit = kSpades;
        double best_est = -1.0;
        for (int suit = 0; suit < kSuits; ++suit) {
            if (!d.hasSuitCard(s, suit)) continue;
            const double e = estimatedTricksAsTrump(h, suit);
            if (e > best_est) {
                best_est = e;
                best_suit = suit;
            }
        }

        // High solo contracts: Solo Slam / Abondance
        if (best_est >= 11.8 && has(actSoloSlam(best_suit))) return actSoloSlam(best_suit);
        for (int lvl = 12; lvl >= 9; --lvl) {
            if (best_est >= double(lvl) + 0.15 && has(actAbondance(lvl, best_suit))) {
                return actAbondance(lvl, best_suit);
            }
        }

        // Negative contracts: Open Misere, Grand Misere, Small Misere, Piccolo
        const double d13 = miserieDanger(h, false);
        const double d12 = miserieDanger(h, true);
        if (d13 <= 0.45 && has(kActOpenMiserie)) return kActOpenMiserie;
        if (d13 <= 1.05 && has(kActGrandMiserie)) return kActGrandMiserie;
        if (d12 <= 0.70 && has(kActSmallMiserie)) return kActSmallMiserie;
        if (d13 > 1.05 && d13 <= 1.85 && has(kActPiccolo)) return kActPiccolo;

        // If already in a partnership or raising: compare combined estimate vs required level
        if (d.status[std::size_t(s)] == SeatStatus::kPartner) {
            const int suit = d.bound_suit[std::size_t(s)];
            const int lvl = minAcceptLevel(suit, d.highest_rank);
            const double pair_est = estimatedTricksAsTrump(h, suit) + 4.3;
            if (lvl > 0 && pair_est >= double(lvl) - 0.15 && has(actAccept(suit))) return actAccept(suit);
            if (lvl >= 11 && pair_est >= double(lvl) - 1.1 && has(kActPassParole)) return kActPassParole;
            return kActPass;
        }

        // If already Solo or BrokenPartner
        if (d.status[std::size_t(s)] == SeatStatus::kSolo || d.status[std::size_t(s)] == SeatStatus::kBrokenPartner) {
            const int suit = d.bound_suit[std::size_t(s)];
            const int lvl = minSoloLevel(suit, d.highest_rank, d.cfg);
            const double est = estimatedTricksAsTrump(h, suit);
            if (lvl > 0 && est >= double(lvl) + 0.15 && has(actSolo(suit))) return actSolo(suit);
            return kActPass;
        }

        // Accept a live proposal if we have support (length >= 3 or honors)
        int best_acc = -1;
        double best_acc_margin = 0.0;
        for (int suit = 0; suit < kSuits; ++suit) {
            if (!has(actAccept(suit))) continue;
            const int lvl = minAcceptLevel(suit, d.highest_rank);
            const int slen = popcount(suitBits(h, suit));
            const double pair_est = estimatedTricksAsTrump(h, suit) + 4.2 + (slen >= 3 ? 0.35 : -0.4);
            const double margin = pair_est - double(lvl);
            if (margin > best_acc_margin) {
                best_acc_margin = margin;
                best_acc = actAccept(suit);
            }
        }
        if (best_acc >= 0) return best_acc;

        // Propose strong suit (length >= 4 and estimated tricks >= 4.2)
        if (popcount(suitBits(h, best_suit)) >= 4 && best_est >= 4.2 && has(actPropose(best_suit))) {
            return actPropose(best_suit);
        }

        // Solo fallback if legal and hand is strong enough
        for (int suit = kSuits - 1; suit >= 0; --suit) {
            if (!has(actSolo(suit))) continue;
            const int lvl = minSoloLevel(suit, d.highest_rank, d.cfg);
            if (lvl > 0 && estimatedTricksAsTrump(h, suit) >= double(lvl) + 0.25) return actSolo(suit);
        }

        // First seat: Wait with balanced decent hand (3+ tricks)
        if (has(kActWait) && best_est >= 3.2) return kActWait;

        return kActPass;
    }

    static int chooseDiscard(const Deal& d) {
        const int s = d.to_move;
        const Mask h = d.hands[std::size_t(s)];
        const bool is_decl = d.contract.isDeclarerSide(s);
        int best_card = lowestCard(h);
        double best_score = -1e9;
        Mask m = h;
        while (m) {
            const int c = lowestCard(m);
            const Mask rem = h & ~cardBit(c);
            double sc = 0.0;
            if (is_decl) {
                // Declarer wants to minimize Misere danger
                sc = -miserieDanger(rem, false) + 0.02 * double(cardRank(c));
            } else {
                // Defender wants to keep low cards to duck under declarer and ditch dangerous middle/high blockers or
                // create a void in a short suit to lead safely
                const int slen = popcount(suitBits(h, cardSuit(c)));
                sc = double(cardRank(c)) * 0.15 + (slen == 1 ? 1.5 : 0.0);
            }
            if (sc > best_score) {
                best_score = sc;
                best_card = c;
            }
            m &= m - 1;
        }
        return best_card;
    }

    static bool cardBeats(int a, int b, int led_suit, int trump) {
        const int sa = cardSuit(a), sb = cardSuit(b);
        const bool ta = (sa == trump), tb = (sb == trump);
        if (ta != tb) return ta;
        if (sa == sb) return cardRank(a) > cardRank(b);
        return sa == led_suit && sb != led_suit;
    }

    static int currentWinnerIndex(const Deal& d) {
        const int led_suit = cardSuit(d.trick_cards[0]);
        const int trump = hasTrump(d.contract.kind) ? d.contract.suit : kNoTrump;
        int win = 0;
        for (int i = 1; i < d.trick_len; ++i) {
            if (cardBeats(d.trick_cards[std::size_t(i)], d.trick_cards[std::size_t(win)], led_suit, trump)) win = i;
        }
        return win;
    }

    static int choosePlay(const Deal& d) {
        const Mask legal = d.legalCardMask();
        if (popcount(legal) == 1) return lowestCard(legal);
        const auto& c = d.contract;

        if (isNegativeContract(c.kind)) {
            return chooseNegativePlay(d, legal);
        }
        return chooseTrumpPlay(d, legal);
    }

    static int chooseTrumpPlay(const Deal& d, Mask legal) {
        const int s = d.to_move;
        const int trump = d.contract.suit;
        const bool my_side_decl = d.contract.isDeclarerSide(s);

        // Leading a trick: lead high trump if declarer with length, else highest card of longest side suit / top honor
        if (d.trick_len == 0) {
            int best = lowestCard(legal);
            double best_sc = -1e9;
            Mask m = legal;
            while (m) {
                const int card = lowestCard(m);
                const int suit = cardSuit(card);
                const int rank = cardRank(card);
                const int len = popcount(suitBits(legal, suit));
                double sc = 0.0;
                if (suit == trump) {
                    sc = my_side_decl ? (rank == kRankA ? 4.0 : (len >= 4 ? 1.5 + 0.1 * rank : -0.5)) : -1.0;
                } else {
                    if (rank == kRankA) sc = 3.5;
                    else if (rank == kRankK && (legal & cardBit(makeCard(suit, kRankQ)))) sc = 2.8;
                    else sc = 0.3 * double(len) - 0.12 * double(rank);
                }
                if (sc > best_sc) {
                    best_sc = sc;
                    best = card;
                }
                m &= m - 1;
            }
            return best;
        }

        const int led_suit = cardSuit(d.trick_cards[0]);
        const int win_i = currentWinnerIndex(d);
        const int win_seat = d.trick_seats[std::size_t(win_i)];
        const int win_card = d.trick_cards[std::size_t(win_i)];
        const bool partner_winning = (d.contract.isDeclarerSide(win_seat) == my_side_decl);

        // If partner is winning (and safe on 4th hand, or high card): play lowest legal card
        if (partner_winning && (d.trick_len == 3 || cardRank(win_card) >= kRankQ || cardSuit(win_card) == trump)) {
            return lowestTrashCard(legal, trump);
        }

        // Try to win cheaply (cheapest winning card in led suit, else cheapest winning trump)
        int cheap_win = kNoCard;
        int cheap_rank = 99;
        bool cheap_is_trump = true;
        Mask m = legal;
        while (m) {
            const int card = lowestCard(m);
            if (cardBeats(card, win_card, led_suit, trump)) {
                const bool is_t = (cardSuit(card) == trump);
                const int r = cardRank(card);
                if (cheap_win == kNoCard || (!is_t && cheap_is_trump) || (is_t == cheap_is_trump && r < cheap_rank)) {
                    cheap_win = card;
                    cheap_rank = r;
                    cheap_is_trump = is_t;
                }
            }
            m &= m - 1;
        }
        if (cheap_win != kNoCard) return cheap_win;
        return lowestTrashCard(legal, trump);
    }

    static int lowestTrashCard(Mask legal, int trump) {
        int best = lowestCard(legal);
        int best_key = 999;
        Mask m = legal;
        while (m) {
            const int card = lowestCard(m);
            const int key = (cardSuit(card) == trump ? 100 : 0) + cardRank(card);
            if (key < best_key) {
                best_key = key;
                best = card;
            }
            m &= m - 1;
        }
        return best;
    }

    static int chooseNegativePlay(const Deal& d, Mask legal) {
        const int s = d.to_move;
        const bool is_decl = d.contract.isDeclarerSide(s);
        const bool want_lose =
            is_decl && (d.contract.kind != ContractKind::kPiccolo || d.tricks_won[std::size_t(s)] >= 1);

        if (d.trick_len == 0) {
            // Lead: Misere declarer leads lowest card; defender leads low card of shortest suit to force declarer
            int best = lowestCard(legal);
            double best_sc = -1e9;
            Mask m = legal;
            while (m) {
                const int card = lowestCard(m);
                const int r = cardRank(card);
                const int len = popcount(suitBits(legal, cardSuit(card)));
                double sc = want_lose ? (-double(r) - 0.15 * double(len)) : (-double(r) * 0.8 - 0.5 * double(len));
                if (sc > best_sc) {
                    best_sc = sc;
                    best = card;
                }
                m &= m - 1;
            }
            return best;
        }

        const int led_suit = cardSuit(d.trick_cards[0]);
        const int win_i = currentWinnerIndex(d);
        const int win_card = d.trick_cards[std::size_t(win_i)];
        const bool following = (cardSuit(lowestCard(legal)) == led_suit) && ((legal & suitMask(led_suit)) == legal);

        if (want_lose) {
            if (following) {
                // Play highest card strictly below current winner, else lowest card (on 4th hand highest!)
                int best_under = kNoCard;
                Mask m = legal;
                while (m) {
                    const int card = lowestCard(m);
                    if (cardRank(card) < cardRank(win_card) &&
                        (best_under == kNoCard || cardRank(card) > cardRank(best_under))) {
                        best_under = card;
                    }
                    m &= m - 1;
                }
                if (best_under != kNoCard) return best_under;
                return (d.trick_len == 3) ? highestCard(legal) : lowestCard(legal);
            }
            // Off-suit discard: shed highest dangerous card!
            int best = lowestCard(legal);
            int best_r = -1;
            Mask m = legal;
            while (m) {
                const int card = lowestCard(m);
                if (cardRank(card) > best_r) {
                    best_r = cardRank(card);
                    best = card;
                }
                m &= m - 1;
            }
            return best;
        }

        // Defender (or Piccolo seeking 1st trick): try to duck under a Misere declarer winning, else shed low
        const int win_seat = d.trick_seats[std::size_t(win_i)];
        const bool decl_winning = d.contract.isDeclarerSide(win_seat);
        if (!is_decl && decl_winning && following) {
            // Stay under the declarer's card!
            int best_under = kNoCard;
            Mask m = legal;
            while (m) {
                const int card = lowestCard(m);
                if (cardRank(card) < cardRank(win_card) &&
                    (best_under == kNoCard || cardRank(card) > cardRank(best_under))) {
                    best_under = card;
                }
                m &= m - 1;
            }
            if (best_under != kNoCard) return best_under;
        }
        // Otherwise play lowest card
        int best = lowestCard(legal);
        int best_r = 99;
        Mask m = legal;
        while (m) {
            const int card = lowestCard(m);
            if (cardRank(card) < best_r) {
                best_r = cardRank(card);
                best = card;
            }
            m &= m - 1;
        }
        return best;
    }

    static int act(const Deal& d) {
        if (d.phase == Phase::kAuction || d.phase == Phase::kTroelChoice) return chooseBid(d);
        if (d.phase == Phase::kDiscard) return chooseDiscard(d);
        return choosePlay(d);
    }
};

inline cardbot::Agent<KwGame> ruleAgent() {
    return [](const KwGame& g, std::mt19937_64&) { return RuleAgent::act(g.deal); };
}

inline cardbot::Agent<KwGame> ruleBidderAgent() {
    return [](const KwGame& g, std::mt19937_64&) { return RuleAgent::chooseBid(g.deal); };
}

}  // namespace kw
