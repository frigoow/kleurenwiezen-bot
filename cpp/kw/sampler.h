#pragma once
// Exact hard-constraint world sampler for Kleurenwiezen over cardbot::HiddenDeal<13>,
// plus an exact 4-bucket DP path for Small Misere (3 hidden hands + 1..3 unseen face-down discards).
//
// Automatically exploits every public constraint:
//   - Suit voids from failing to follow suit
//   - Troel / Royal Troel Ace & called-card pinning / exact 4-placement Ace mixture
//   - Open Misere exposed hand(s): 2-seat fast path (1 declarer) or 0-sampling (2+ declarers)
//   - Small Misere unseen discards: exact 4-bucket DP (zero bias!)

#include "cardbot/sampler.h"
#include "kw/observation.h"

#include <algorithm>
#include <array>
#include <cstdint>
#include <functional>
#include <optional>
#include <random>
#include <vector>

namespace kw {

struct WorldHands {
    std::array<Mask, kPlayers> hands{};
    std::array<int, kPlayers> discards{kNoCard, kNoCard, kNoCard, kNoCard};
};

class KwSampler {
public:
    using DealCore = cardbot::HiddenDeal<13>;

    explicit KwSampler(const Observation& obs) : obs_(obs) { build(); }

    int numHiddenSeats() const { return n_hidden_; }
    const std::array<int, 3>& hiddenSeats() const { return hidden_seats_; }
    int hiddenDiscardCount() const { return n_hidden_discards_; }
    bool hasHiddenDiscards() const { return n_hidden_discards_ > 0; }
    const std::vector<int>& unseenCards() const { return cards_; }
    const DealCore& core() const { return core_; }

    /** Exact number of consistent hidden card assignments (hands + unseen discards). */
    double count() const {
        if (n_hidden_ == 0 && n_hidden_discards_ == 0) return 1.0;
        if (n_hidden_discards_ > 0) return discardCount();
        return core_.count();
    }

    /** Exact per-card seat marginals: marg[card][k] = P(hidden_seats_[k] holds card). */
    std::array<std::array<double, 3>, kCards> cardMarginals() const {
        std::array<std::array<double, 3>, kCards> out{};
        if (n_hidden_ == 0) return out;
        if (n_hidden_discards_ == 0) {
            const auto m = core_.marginals();
            for (std::size_t i = 0; i < cards_.size(); ++i) out[std::size_t(cards_[i])] = m[i];
            return out;
        }
        return discardMarginals();
    }

    /** Enumerate up to `cap` consistent worlds (exact when count() <= cap). */
    std::vector<WorldHands> enumerate(std::uint64_t cap) const {
        std::vector<WorldHands> out;
        if (cap == 0) return out;
        if (n_hidden_ == 0 && n_hidden_discards_ == 0) {
            WorldHands w;
            w.hands = known_hands_;
            w.discards = known_discards_;
            out.push_back(w);
            return out;
        }
        if (n_hidden_discards_ == 0) {
            core_.enumerate([&](const DealCore::Hands& h) {
                out.push_back(toWorld(h, 0));
                return out.size() < cap;
            });
            return out;
        }
        enumerateWithDiscards(out, cap);
        return out;
    }

    /** One uniformly random consistent world. */
    std::optional<WorldHands> sample(std::mt19937_64& rng) const {
        if (n_hidden_ == 0 && n_hidden_discards_ == 0) {
            WorldHands w;
            w.hands = known_hands_;
            w.discards = known_discards_;
            return w;
        }
        if (n_hidden_discards_ == 0) {
            const auto h = core_.sampleUnchecked(rng);
            if (!h) return std::nullopt;
            return toWorld(*h, 0);
        }
        return sampleWithDiscards(rng);
    }

    /** Belief-weighted batch draw (13-trick contracts use HiddenDeal<13>::sampleWeightedBatch). */
    std::vector<WorldHands> sampleWeightedBatch(std::mt19937_64& rng,
                                                const std::array<std::array<double, 3>, kCards>& card_weights,
                                                int count) const {
        std::vector<WorldHands> out;
        if (count <= 0) return out;
        if (n_hidden_ == 0 && n_hidden_discards_ == 0) {
            WorldHands w;
            w.hands = known_hands_;
            w.discards = known_discards_;
            out.assign(std::size_t(count), w);
            return out;
        }
        if (n_hidden_discards_ == 0) {
            DealCore::Weights w;
            w.reserve(cards_.size());
            for (int c : cards_) w.push_back(card_weights[std::size_t(c)]);
            const auto batch = core_.sampleWeightedBatch(rng, w, count);
            out.reserve(batch.size());
            for (const auto& h : batch) out.push_back(toWorld(h, 0));
            return out;
        }
        // Small Misere: uniform discard fallback when weights don't specify a 4th discard column
        out.reserve(std::size_t(count));
        for (int i = 0; i < count; ++i) {
            if (auto w = sampleWithDiscards(rng)) out.push_back(*w);
        }
        return out;
    }

    /** Applies a sampled hidden world onto `orig` to obtain a determinized Deal consistent with obs_. */
    static Deal applyToDeal(const Deal& orig, const WorldHands& w) {
        Deal d = orig;
        d.hands = w.hands;
        d.discards = w.discards;
        // Reconstruct initial hands = current hands + played cards + discard
        for (int s = 0; s < kPlayers; ++s) {
            Mask ih = d.hands[std::size_t(s)];
            if (d.discards[std::size_t(s)] != kNoCard) ih |= cardBit(d.discards[std::size_t(s)]);
            d.init_hands[std::size_t(s)] = ih;
        }
        for (const auto& ev : d.play_history) {
            d.init_hands[std::size_t(ev.seat)] |= cardBit(ev.card);
        }
        // If 3-Ace Troel hasn't revealed the 4th Ace suit yet, update troel_called_card from determinized partner hand
        if (d.has_troel && !d.troel_royal) {
            const Mask pa = d.init_hands[std::size_t(d.troel_partner)] & kAcesMask;
            if (pa) d.troel_called_card = lowestCard(pa);
        }
        return d;
    }

private:
    static constexpr int kSide = 14;  // 0..13
    static constexpr int kDiscSide = 4;  // 0..3 unseen discards
    static constexpr int kPlane3 = kSide * kSide;
    static constexpr int kPlane4 = kSide * kSide * kDiscSide;

    static double& at4(std::vector<double>& w, std::size_t i, int a, int b, int dd) {
        return w[i * kPlane4 + std::size_t((a * kSide + b) * kDiscSide + dd)];
    }
    static double get4(const std::vector<double>& w, std::size_t i, int a, int b, int dd) {
        return w[i * kPlane4 + std::size_t((a * kSide + b) * kDiscSide + dd)];
    }

    void build() {
        known_hands_ = obs_.visible_hands;
        known_discards_ = {kNoCard, kNoCard, kNoCard, kNoCard};
        known_discards_[std::size_t(obs_.observer)] = obs_.own_discard;

        Mask known_mask = obs_.played_all;
        if (obs_.own_discard != kNoCard) known_mask |= cardBit(obs_.own_discard);
        for (int s = 0; s < kPlayers; ++s) {
            if (obs_.hand_visible[std::size_t(s)]) known_mask |= known_hands_[std::size_t(s)];
        }

        n_hidden_ = 0;
        hidden_seats_ = {-1, -1, -1};
        seat_to_slot_ = {-1, -1, -1, -1};
        need_ = {0, 0, 0};
        for (int off = 1; off < kPlayers; ++off) {
            const int s = (obs_.observer + off) % kPlayers;
            if (!obs_.hand_visible[std::size_t(s)]) {
                seat_to_slot_[std::size_t(s)] = n_hidden_;
                hidden_seats_[std::size_t(n_hidden_)] = s;
                need_[std::size_t(n_hidden_)] = obs_.hand_size[std::size_t(s)];
                ++n_hidden_;
            }
        }

        // Hidden face-down discards (Small Misere)
        n_hidden_discards_ = 0;
        hidden_discard_seats_.clear();
        for (int s = 0; s < kPlayers; ++s) {
            if (s != obs_.observer && obs_.has_discarded[std::size_t(s)]) {
                hidden_discard_seats_.push_back(s);
                ++n_hidden_discards_;
            }
        }

        // Collect all unseen cards and build base domain (bit k = hidden_seats_[k] may hold it)
        cards_.clear();
        base_dom_.clear();
        for (int c = 0; c < kCards; ++c) {
            if (known_mask & cardBit(c)) continue;
            cards_.push_back(c);
            std::uint8_t dom = 0;
            const int suit = cardSuit(c);
            for (int k = 0; k < n_hidden_; ++k) {
                const int s = hidden_seats_[std::size_t(k)];
                if (!((obs_.void_mask[std::size_t(s)] >> suit) & 1)) {
                    dom |= std::uint8_t(1u << k);
                }
            }
            base_dom_.push_back(dom);
        }

        // Apply hard Troel constraints (never occur alongside Small Misere discards since Troel > Small Misere)
        if (obs_.has_troel && n_hidden_discards_ == 0) {
            applyTroelConstraints();
        } else if (n_hidden_discards_ == 0 && n_hidden_ > 0) {
            core_ = DealCore(cards_, base_dom_, need_);
        } else if (n_hidden_discards_ > 0) {
            buildWays4();
        }
    }

    int findCardIdx(int card) const {
        for (std::size_t i = 0; i < cards_.size(); ++i)
            if (cards_[i] == card) return int(i);
        return -1;
    }

    void pinCardToSeat(DealCore::Domain& dom, int card, int seat) const {
        const int idx = findCardIdx(card);
        if (idx < 0) return;  // already known / played
        const int slot = seat_to_slot_[std::size_t(seat)];
        if (slot >= 0) dom[std::size_t(idx)] &= std::uint8_t(1u << slot);
    }

    void applyTroelConstraints() {
        if (n_hidden_ == 0) return;
        const int caller = obs_.troel_caller;
        const int partner = obs_.troel_partner;

        // Case 1: Royal Troel (4 Aces) -> all 4 Aces belong to caller, called Heart belongs to partner
        if (obs_.troel_royal) {
            for (int s = 0; s < kSuits; ++s) pinCardToSeat(base_dom_, makeCard(s, kRankA), caller);
            if (obs_.troel_called_card != kNoCard) pinCardToSeat(base_dom_, obs_.troel_called_card, partner);
            core_ = DealCore(cards_, base_dom_, need_);
            return;
        }

        // Case 2: 3-Ace Troel where the 4th Ace is already known (e.g. observer is caller/partner, or default trump revealed)
        if (obs_.troel_called_card != kNoCard) {
            for (int s = 0; s < kSuits; ++s) {
                const int ace = makeCard(s, kRankA);
                pinCardToSeat(base_dom_, ace, (ace == obs_.troel_called_card) ? partner : caller);
            }
            core_ = DealCore(cards_, base_dom_, need_);
            return;
        }

        // Case 3: 3-Ace Troel where observer is a defender and the 4th Ace suit is NOT yet public!
        // Build exact placement mixture over which of the 4 Aces is partner's 4th Ace.
        // Note: if partner switched trump to `contract.suit`, then caller holds that trump Ace (so 4th Ace != trump Ace).
        core_ = DealCore(cards_, base_dom_, need_);
        for (int s = 0; s < kSuits; ++s) {
            const int fourth_ace = makeCard(s, kRankA);
            // If partner switched trump to suit T, caller must hold Ace of T (so T cannot be the 4th Ace)
            if (obs_.contract.kind == ContractKind::kTroel && obs_.contract.troel_switched && s == obs_.contract.suit)
                continue;
            // Check compatibility with already-played Aces
            bool ok = true;
            for (int ss = 0; ss < kSuits; ++ss) {
                const int ace = makeCard(ss, kRankA);
                const int expected_owner = (ace == fourth_ace) ? partner : caller;
                if (obs_.played_all & cardBit(ace)) {
                    if (!(obs_.played_by[std::size_t(expected_owner)] & cardBit(ace))) {
                        ok = false;
                        break;
                    }
                }
            }
            if (!ok) continue;

            DealCore::Domain pdom = base_dom_;
            for (int ss = 0; ss < kSuits; ++ss) {
                const int ace = makeCard(ss, kRankA);
                const int expected_owner = (ace == fourth_ace) ? partner : caller;
                pinCardToSeat(pdom, ace, expected_owner);
            }
            const double w = core_.countFor(pdom);
            if (w > 0.0) core_.addPlacement(std::move(pdom), w);
        }
    }

    WorldHands toWorld(const DealCore::Hands& h, Mask discard_mask) const {
        WorldHands w;
        w.hands = known_hands_;
        w.discards = known_discards_;
        for (int k = 0; k < n_hidden_; ++k) {
            w.hands[std::size_t(hidden_seats_[std::size_t(k)])] = h[std::size_t(k)];
        }
        // Assign the sampled hidden discard cards to hidden_discard_seats_
        Mask dm = discard_mask;
        for (int s : hidden_discard_seats_) {
            if (!dm) break;
            const int c = lowestCard(dm);
            w.discards[std::size_t(s)] = c;
            dm &= dm - 1;
        }
        return w;
    }

    // ---- Exact 4-bucket DP for Small Misere (3 hidden seats + 1..3 hidden face-down discards)
    // Note: in Small Misere no hand is exposed, so n_hidden_ == 3 and n_hidden_discards_ in 1..3.
    // Every unseen card can always go to the discard bucket (bit 3) since discards are unrestricted!

    void buildWays4() {
        const std::size_t n = cards_.size();
        ways4_.assign((n + 1) * kPlane4, 0.0);
        for (std::size_t i = n + 1; i-- > 0;) {
            const int rem = int(n - i);
            for (int a = 0; a <= need_[0]; ++a) {
                for (int b = 0; b <= need_[1]; ++b) {
                    for (int dd = 0; dd <= n_hidden_discards_; ++dd) {
                        const int cc = rem - a - b - dd;
                        double x = 0.0;
                        if (cc >= 0 && cc <= need_[2]) {
                            if (i == n) {
                                x = (a == 0 && b == 0 && cc == 0 && dd == 0) ? 1.0 : 0.0;
                            } else {
                                const std::uint8_t d = base_dom_[i];
                                if ((d & 1) && a > 0) x += get4(ways4_, i + 1, a - 1, b, dd);
                                if ((d & 2) && b > 0) x += get4(ways4_, i + 1, a, b - 1, dd);
                                if ((d & 4) && cc > 0) x += get4(ways4_, i + 1, a, b, dd);
                                if (dd > 0) x += get4(ways4_, i + 1, a, b, dd - 1);
                            }
                        }
                        at4(ways4_, i, a, b, dd) = x;
                    }
                }
            }
        }
    }

    double discardCount() const {
        if (cards_.empty()) return 1.0;
        return get4(ways4_, 0, need_[0], need_[1], n_hidden_discards_);
    }

    std::optional<WorldHands> sampleWithDiscards(std::mt19937_64& rng) const {
        if (discardCount() <= 0.0) return std::nullopt;
        std::uniform_real_distribution<double> u(0.0, 1.0);
        int a = need_[0], b = need_[1], dd = n_hidden_discards_;
        DealCore::Hands h{};
        Mask disc_mask = 0;
        for (std::size_t i = 0; i < cards_.size(); ++i) {
            const int cc = int(cards_.size() - i) - a - b - dd;
            const std::uint8_t d = base_dom_[i];
            const double w0 = (d & 1) && a > 0 ? get4(ways4_, i + 1, a - 1, b, dd) : 0.0;
            const double w1 = (d & 2) && b > 0 ? get4(ways4_, i + 1, a, b - 1, dd) : 0.0;
            const double w2 = (d & 4) && cc > 0 ? get4(ways4_, i + 1, a, b, dd) : 0.0;
            const double w3 = dd > 0 ? get4(ways4_, i + 1, a, b, dd - 1) : 0.0;
            double x = u(rng) * (w0 + w1 + w2 + w3);
            int k = 3;
            if (x < w0) k = 0;
            else if (x < w0 + w1) k = 1;
            else if (x < w0 + w1 + w2) k = 2;
            else if (w3 <= 0.0) k = (w2 > 0.0) ? 2 : (w1 > 0.0 ? 1 : 0);
            if (k < 3) {
                h[std::size_t(k)] |= cardBit(cards_[i]);
                if (k == 0) --a;
                else if (k == 1) --b;
            } else {
                disc_mask |= cardBit(cards_[i]);
                --dd;
            }
        }
        // Randomly assign the `n_hidden_discards_` discard cards among `hidden_discard_seats_`
        WorldHands w;
        w.hands = known_hands_;
        w.discards = known_discards_;
        for (int k = 0; k < n_hidden_; ++k) w.hands[std::size_t(hidden_seats_[std::size_t(k)])] = h[std::size_t(k)];
        std::vector<int> dcards;
        Mask dm = disc_mask;
        while (dm) {
            dcards.push_back(lowestCard(dm));
            dm &= dm - 1;
        }
        std::shuffle(dcards.begin(), dcards.end(), rng);
        for (std::size_t j = 0; j < hidden_discard_seats_.size() && j < dcards.size(); ++j) {
            w.discards[std::size_t(hidden_discard_seats_[j])] = dcards[j];
        }
        return w;
    }

    void enumerateWithDiscards(std::vector<WorldHands>& out, std::uint64_t cap) const {
        if (discardCount() <= 0.0) return;
        DealCore::Hands h{};
        Mask dm = 0;
        bool stop = false;
        std::function<void(std::size_t, int, int, int)> dfs = [&](std::size_t i, int a, int b, int dd) {
            if (stop) return;
            if (i == cards_.size()) {
                out.push_back(toWorld(h, dm));
                if (out.size() >= cap) stop = true;
                return;
            }
            const int cc = int(cards_.size() - i) - a - b - dd;
            const std::uint8_t d = base_dom_[i];
            const Mask bit_c = cardBit(cards_[i]);
            if ((d & 1) && a > 0 && get4(ways4_, i + 1, a - 1, b, dd) > 0) {
                h[0] |= bit_c;
                dfs(i + 1, a - 1, b, dd);
                h[0] &= ~bit_c;
            }
            if ((d & 2) && b > 0 && get4(ways4_, i + 1, a, b - 1, dd) > 0) {
                h[1] |= bit_c;
                dfs(i + 1, a, b - 1, dd);
                h[1] &= ~bit_c;
            }
            if ((d & 4) && cc > 0 && get4(ways4_, i + 1, a, b, dd) > 0) {
                h[2] |= bit_c;
                dfs(i + 1, a, b, dd);
                h[2] &= ~bit_c;
            }
            if (dd > 0 && get4(ways4_, i + 1, a, b, dd - 1) > 0) {
                dm |= bit_c;
                dfs(i + 1, a, b, dd - 1);
                dm &= ~bit_c;
            }
        };
        dfs(0, need_[0], need_[1], n_hidden_discards_);
    }

    std::array<std::array<double, 3>, kCards> discardMarginals() const {
        std::array<std::array<double, 3>, kCards> out{};
        const double tot = discardCount();
        if (tot <= 0.0 || cards_.empty()) return out;
        const std::size_t n = cards_.size();
        std::vector<double> fwd((n + 1) * kPlane4, 0.0);
        at4(fwd, 0, need_[0], need_[1], n_hidden_discards_) = 1.0;
        for (std::size_t i = 0; i < n; ++i) {
            const int rem = int(n - i);
            const std::uint8_t d = base_dom_[i];
            double s0 = 0.0, s1 = 0.0, s2 = 0.0;
            for (int a = 0; a <= need_[0]; ++a) {
                for (int b = 0; b <= need_[1]; ++b) {
                    for (int dd = 0; dd <= n_hidden_discards_; ++dd) {
                        const double fv = get4(fwd, i, a, b, dd);
                        if (fv == 0.0) continue;
                        const int cc = rem - a - b - dd;
                        if ((d & 1) && a > 0) {
                            const double bv = get4(ways4_, i + 1, a - 1, b, dd);
                            if (bv > 0.0) {
                                at4(fwd, i + 1, a - 1, b, dd) += fv;
                                s0 += fv * bv;
                            }
                        }
                        if ((d & 2) && b > 0) {
                            const double bv = get4(ways4_, i + 1, a, b - 1, dd);
                            if (bv > 0.0) {
                                at4(fwd, i + 1, a, b - 1, dd) += fv;
                                s1 += fv * bv;
                            }
                        }
                        if ((d & 4) && cc > 0) {
                            const double bv = get4(ways4_, i + 1, a, b, dd);
                            if (bv > 0.0) {
                                at4(fwd, i + 1, a, b, dd) += fv;
                                s2 += fv * bv;
                            }
                        }
                        if (dd > 0) {
                            const double bv = get4(ways4_, i + 1, a, b, dd - 1);
                            if (bv > 0.0) at4(fwd, i + 1, a, b, dd - 1) += fv;
                        }
                    }
                }
            }
            const int c = cards_[i];
            out[std::size_t(c)] = {s0 / tot, s1 / tot, s2 / tot};
        }
        return out;
    }

    Observation obs_;
    std::array<Mask, kPlayers> known_hands_{};
    std::array<int, kPlayers> known_discards_{kNoCard, kNoCard, kNoCard, kNoCard};
    int n_hidden_ = 0;
    std::array<int, 3> hidden_seats_{-1, -1, -1};
    std::array<int, kPlayers> seat_to_slot_{-1, -1, -1, -1};
    std::array<int, 3> need_{0, 0, 0};
    int n_hidden_discards_ = 0;
    std::vector<int> hidden_discard_seats_;
    std::vector<int> cards_;
    DealCore::Domain base_dom_;
    DealCore core_;
    std::vector<double> ways4_;
};

}  // namespace kw
