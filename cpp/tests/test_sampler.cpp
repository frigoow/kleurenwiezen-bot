// Brute-force verification of KwSampler across all 4 information regimes:
//   1. 13-trick Trump contracts with voids (HiddenDeal<13> 3-seat)
//   2. 3-Ace Troel & Royal Troel (exact Ace pinning & 4-placement Ace mixture)
//   3. Open Misere (1 declarer -> 2-seat fast path; 2 declarers -> 1 hidden seat deterministic)
//   4. Small Misere (exact 4-bucket DP over 3 hidden hands + 3 unseen face-down discards)

#include "kw/sampler.h"

#include <array>
#include <cmath>
#include <cstdio>
#include <random>

namespace {

int failures = 0;
#define CHECK(cond)                                                                                           \
    do {                                                                                                      \
        if (!(cond)) {                                                                                        \
            std::fprintf(stderr, "%s:%d: CHECK(%s)\n", __FILE__, __LINE__, #cond);                            \
            ++failures;                                                                                       \
        }                                                                                                     \
    } while (0)

void testLateTrumpWithVoids() {
    std::mt19937_64 rng(101);
    int checked = 0;
    for (int trial = 0; trial < 80 && checked < 25; ++trial) {
        kw::Deal d = kw::Deal::deal(rng, trial % 4);
        if (d.has_troel) continue;
        // Force Accept 8 in a suit held by both seat 1 and seat 2
        const int s1 = d.to_move, s2 = (d.to_move + 1) % 4;
        int chosen_suit = -1;
        for (int suit = 0; suit < 4; ++suit) {
            if (d.hasSuitCard(s1, suit) && d.hasSuitCard(s2, suit)) {
                chosen_suit = suit;
                break;
            }
        }
        if (chosen_suit < 0) continue;
        d.apply(kw::actPropose(chosen_suit));
        d.apply(kw::actAccept(chosen_suit));
        while (d.phase == kw::Phase::kAuction) d.apply(kw::kActPass);
        if (d.phase != kw::Phase::kPlay) continue;

        // Play down to 2 tricks left so brute-force enumeration is tiny
        while (d.phase == kw::Phase::kPlay && d.tricksRemaining() > 2) {
            const auto l = d.legalActions();
            d.apply(l[rng() % l.size()]);
        }
        if (d.phase != kw::Phase::kPlay) continue;

        const int obs_s = d.to_move;
        const kw::Observation obs = kw::Observation::fromDeal(d, obs_s);
        const kw::KwSampler samp(obs);
        const auto all = samp.enumerate(100000);
        CHECK(double(all.size()) == samp.count());

        // Real hands MUST appear in the enumerated set!
        bool found_real = false;
        std::array<std::array<double, 3>, kw::kCards> freq{};
        for (const auto& w : all) {
            if (w.hands == d.hands) found_real = true;
            for (int k = 0; k < 3; ++k) {
                const int s = samp.hiddenSeats()[std::size_t(k)];
                CHECK(kw::popcount(w.hands[std::size_t(s)]) == obs.hand_size[std::size_t(s)]);
                for (int suit = 0; suit < 4; ++suit) {
                    if ((obs.void_mask[std::size_t(s)] >> suit) & 1) {
                        CHECK(kw::suitBits(w.hands[std::size_t(s)], suit) == 0);
                    }
                }
                kw::Mask m = w.hands[std::size_t(s)];
                while (m) {
                    const int c = kw::lowestCard(m);
                    freq[std::size_t(c)][std::size_t(k)] += 1.0;
                    m &= m - 1;
                }
            }
        }
        CHECK(found_real);
        const auto marg = samp.cardMarginals();
        for (int c : samp.unseenCards()) {
            for (int k = 0; k < 3; ++k) {
                CHECK(std::fabs(marg[std::size_t(c)][std::size_t(k)] -
                                freq[std::size_t(c)][std::size_t(k)] / double(all.size())) < 1e-9);
            }
        }
        ++checked;
    }
    CHECK(checked == 25);
    std::printf("test_sampler: 25 late Trump positions verified against brute force\n");
}

void testTroelConstraints() {
    std::mt19937_64 rng(777);
    int found_3ace = 0, found_royal = 0;
    for (int trial = 0; trial < 2000 && (found_3ace < 10 || found_royal < 2); ++trial) {
        kw::Deal d = kw::Deal::deal(rng, 0);
        if (!d.has_troel) continue;
        if (!d.troel_royal && found_3ace >= 10) continue;
        if (d.troel_royal && found_royal >= 2) continue;

        // Pass out Troel overbid, pick switch (if 3-Ace) so 4th Ace suit stays hidden from defenders!
        while (d.phase == kw::Phase::kAuction) d.apply(kw::kActPass);
        CHECK(d.phase == kw::Phase::kTroelChoice);
        const auto tl = d.legalActions();
        d.apply(!d.troel_royal && tl.size() > 1 ? tl[1] : kw::kActTroelKeep);
        CHECK(d.phase == kw::Phase::kPlay);

        // Observe from a DEFENDER seat
        int def = -1;
        for (int s = 0; s < 4; ++s)
            if (s != d.troel_caller && s != d.troel_partner) def = s;
        const kw::Observation obs = kw::Observation::fromDeal(d, def);
        const kw::KwSampler samp(obs);
        for (int k = 0; k < 20; ++k) {
            const auto w = samp.sample(rng);
            CHECK(w.has_value());
            const int caller_aces = kw::popcount(w->hands[std::size_t(d.troel_caller)] & kw::kAcesMask);
            const int partner_aces = kw::popcount(w->hands[std::size_t(d.troel_partner)] & kw::kAcesMask);
            if (d.troel_royal) {
                CHECK(caller_aces == 4);
                CHECK((w->hands[std::size_t(d.troel_partner)] & kw::cardBit(d.troel_called_card)) != 0);
            } else {
                CHECK(caller_aces == 3 && partner_aces == 1);
                if (d.contract.troel_switched) {
                    CHECK((w->hands[std::size_t(d.troel_caller)] &
                           kw::cardBit(kw::makeCard(d.contract.suit, kw::kRankA))) != 0);
                }
            }
        }
        if (d.troel_royal) ++found_royal;
        else ++found_3ace;
    }
    CHECK(found_3ace == 10);
    std::printf("test_sampler: Troel constraints verified (3-Ace=%d, Royal=%d)\n", found_3ace, found_royal);
}

void testOpenMiserieVisibility() {
    std::mt19937_64 rng(303);
    // 1 declarer -> defender sees 2 hidden seats (twoSeat fast path); 2 declarers -> defender sees 1 hidden seat (count=1)
    for (int n_decl : {1, 2}) {
        kw::Deal d = kw::Deal::deal(rng, 0);
        while (d.has_troel) d = kw::Deal::deal(rng, 0);
        d.apply(kw::kActOpenMiserie);  // seat 1
        if (n_decl == 2) d.apply(kw::kActOpenMiserie);  // seat 2
        while (d.phase == kw::Phase::kAuction) d.apply(kw::kActPass);
        CHECK(d.phase == kw::Phase::kPlay && d.contract.kind == kw::ContractKind::kOpenMiserie);
        // Play 1 full trick so hands are revealed
        for (int p = 0; p < 4; ++p) d.apply(d.legalActions()[0]);
        CHECK(d.open_miserie_visible);

        // Observe from defender seat 0
        const kw::Observation obs = kw::Observation::fromDeal(d, 0);
        const kw::KwSampler samp(obs);
        if (n_decl == 1) {
            CHECK(samp.numHiddenSeats() == 2 && samp.core().twoSeat());
            const auto w = samp.sample(rng);
            CHECK(w.has_value() && w->hands[1] == d.hands[1]);
        } else {
            CHECK(samp.numHiddenSeats() == 1);
            CHECK(samp.count() == 1.0);
            const auto w = samp.sample(rng);
            CHECK(w.has_value() && w->hands == d.hands);
        }
    }
    std::printf("test_sampler: Open Misere 2-seat and deterministic 1-seat paths verified\n");
}

void testSmallMiserie4BucketBruteForce() {
    std::mt19937_64 rng(505);
    int checked = 0;
    for (int trial = 0; trial < 30 && checked < 10; ++trial) {
        kw::Deal d = kw::Deal::deal(rng, 0);
        if (d.has_troel) continue;
        d.apply(kw::kActSmallMiserie);
        while (d.phase == kw::Phase::kAuction) d.apply(kw::kActPass);
        CHECK(d.phase == kw::Phase::kDiscard);
        for (int i = 0; i < 4; ++i) d.apply(d.legalActions()[rng() % d.legalActions().size()]);
        CHECK(d.phase == kw::Phase::kPlay && d.totalTricks() == 12);

        // Play down to 1 trick remaining (3 hidden cards in hands + 3 hidden discards = 6 unseen cards -> small exact enum!)
        while (d.phase == kw::Phase::kPlay && d.tricksRemaining() > 1) {
            const auto l = d.legalActions();
            d.apply(l[rng() % l.size()]);
        }
        CHECK(d.phase == kw::Phase::kPlay);
        const int obs_s = d.to_move;
        const kw::Observation obs = kw::Observation::fromDeal(d, obs_s);
        const kw::KwSampler samp(obs);
        CHECK(samp.hasHiddenDiscards() && samp.hiddenDiscardCount() == 3);
        const auto all = samp.enumerate(100000);
        CHECK(double(all.size()) == samp.count());

        // Real hands (up to discard seat permutation) MUST appear in enumerated set!
        bool found_real = false;
        std::array<std::array<double, 3>, kw::kCards> freq{};
        for (const auto& w : all) {
            if (w.hands == d.hands) found_real = true;
            for (int k = 0; k < 3; ++k) {
                const int s = samp.hiddenSeats()[std::size_t(k)];
                CHECK(kw::popcount(w.hands[std::size_t(s)]) == obs.hand_size[std::size_t(s)]);
                kw::Mask m = w.hands[std::size_t(s)];
                while (m) {
                    const int c = kw::lowestCard(m);
                    freq[std::size_t(c)][std::size_t(k)] += 1.0;
                    m &= m - 1;
                }
            }
        }
        CHECK(found_real);
        const auto marg = samp.cardMarginals();
        for (int c : samp.unseenCards()) {
            double sum_p = 0.0;
            for (int k = 0; k < 3; ++k) {
                const double p = marg[std::size_t(c)][std::size_t(k)];
                CHECK(std::fabs(p - freq[std::size_t(c)][std::size_t(k)] / double(all.size())) < 1e-9);
                sum_p += p;
            }
            // Remaining probability (1 - sum_p) is the exact probability the card is one of the 3 hidden discards!
            CHECK(sum_p <= 1.0 + 1e-9);
        }
        // Sample check
        for (int k = 0; k < 20; ++k) {
            const auto w = samp.sample(rng);
            CHECK(w.has_value());
            for (int s = 0; s < 4; ++s) {
                CHECK(kw::popcount(w->hands[std::size_t(s)]) == obs.hand_size[std::size_t(s)]);
                CHECK(w->discards[std::size_t(s)] != kw::kNoCard);
            }
        }
        ++checked;
    }
    CHECK(checked == 10);
    std::printf("test_sampler: 10 Small Misere 4-bucket discard positions verified against brute force\n");
}

}  // namespace

int main() {
    testLateTrumpWithVoids();
    testTroelConstraints();
    testOpenMiserieVisibility();
    testSmallMiserie4BucketBruteForce();
    if (failures) {
        std::fprintf(stderr, "%d check(s) failed\n", failures);
        return 1;
    }
    std::printf("kw test_sampler: all checks passed\n");
    return 0;
}
