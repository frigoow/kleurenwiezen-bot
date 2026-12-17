// Unit tests for Kleurenwiezen neural encoders (PlayEncoder<F>, KwBidEncoder) and HybridEngine.

#include "agents/search_agent.h"
#include "cardbot/bidding.h"
#include "cardbot/env.h"
#include "kw/encoder.h"

#include <cmath>
#include <cstdio>
#include <random>
#include <vector>

namespace {

int failures = 0;
#define CHECK(cond)                                                                                           \
    do {                                                                                                      \
        if (!(cond)) {                                                                                        \
            std::fprintf(stderr, "%s:%d: CHECK(%s)\n", __FILE__, __LINE__, #cond);                            \
            ++failures;                                                                                       \
        }                                                                                                     \
    } while (0)

void testCanonSuitBijection() {
    for (int trump = 0; trump <= kw::kNoTrump; ++trump) {
        for (int c = 0; c < kw::kCards; ++c) {
            const int cc = kw::canonCard(c, trump);
            CHECK(cc >= 0 && cc < kw::kCards);
            CHECK(kw::rawCard(cc, trump) == c);
            if (trump < kw::kSuits && kw::cardSuit(c) == trump) CHECK(kw::cardSuit(cc) == 0);
        }
    }
}

template <kw::Family F>
void testPlayBatchEnv(const char* name) {
    using Enc = kw::PlayEncoder<F>;
    cardbot::BatchEnv<kw::KwGame, Enc> env(16, 7, 2);
    env.setCollectBelief(true);
    std::vector<float> state(16 * Enc::kStateDim);
    std::vector<float> hist(16 * Enc::kMaxPlies * Enc::kPlyDim);
    std::vector<std::int32_t> n_plies(16), n_legal(16), seat_idx(16), slots(16 * Enc::kMaxLegal);
    std::vector<float> actions(16 * Enc::kMaxLegal * Enc::kActionDim);
    std::vector<std::int8_t> bt(16 * Enc::kBeliefCards);
    std::vector<float> bm(16 * Enc::kBeliefCards * Enc::kBeliefSeats);

    int done_count = 0;
    for (int step = 0; step < 60 && done_count < 16; ++step) {
        env.observe(state.data(), hist.data(), n_plies.data(), actions.data(), n_legal.data(), seat_idx.data());
        env.legalSlots(slots.data());
        env.observeBelief(bt.data(), bm.data());
        std::vector<std::int32_t> act_idx(16, 0);
        for (int b = 0; b < 16; ++b) {
            CHECK(n_legal[b] >= 1 && n_legal[b] <= Enc::kMaxLegal);
            CHECK(seat_idx[b] >= 0 && seat_idx[b] < 4);
            for (int k = 0; k < n_legal[b]; ++k) {
                const int sl = slots[b * Enc::kMaxLegal + k];
                CHECK(sl >= 0 && sl < 52);
            }
            // Verify belief marginals sum to 1.0 on every unseen card and ground-truth target has nonzero marginal!
            for (int c = 0; c < 52; ++c) {
                const int t = bt[b * 52 + c];
                const float* row = bm.data() + (b * 52 + c) * Enc::kBeliefSeats;
                float sum = 0.0f;
                for (int k = 0; k < Enc::kBeliefSeats; ++k) {
                    CHECK(row[k] >= -1e-6f && row[k] <= 1.0f + 1e-6f);
                    sum += row[k];
                }
                if (t >= 0) {
                    CHECK(t < Enc::kBeliefSeats);
                    CHECK(std::fabs(sum - 1.0f) < 1e-4f);
                    CHECK(row[t] > 0.0f);
                } else {
                    CHECK(sum < 1e-5f);
                }
            }
        }
        std::vector<std::uint8_t> done(16);
        std::vector<float> rew(16 * 4);
        env.step(act_idx.data(), done.data(), rew.data(), /*auto_reset=*/true);
        for (int b = 0; b < 16; ++b) {
            if (done[b]) {
                ++done_count;
                for (int s = 0; s < 4; ++s) CHECK(std::isfinite(rew[b * 4 + s]) && std::fabs(rew[b * 4 + s]) <= 5.0f);
            }
        }
    }
    CHECK(done_count >= 16);
    std::printf("test_encoder: %s BatchEnv OK (completed %d episodes, belief_seats=%d)\n", name, done_count,
                Enc::kBeliefSeats);
}

void testBidEnvAndHybrid() {
    cardbot::BidEnv<kw::KwGame, kw::KwBidEncoder> benv(2);
    benv.setPlayAgent(kw::ruleAgent());
    const auto batch = benv.generate(24, 19, 0.1, 1);
    CHECK(batch.n > 24);
    for (int i = 0; i < batch.n; ++i) {
        float sum_m = 0.0f;
        for (int k = 0; k < kw::KwBidEncoder::kNumBids; ++k) {
            const float m = batch.legal_mask[std::size_t(i * kw::KwBidEncoder::kNumBids + k)];
            const float t = batch.targets[std::size_t(i * kw::KwBidEncoder::kNumBids + k)];
            sum_m += m;
            CHECK(std::isfinite(t));
        }
        CHECK(sum_m >= 2.0f);
    }

    // Smoke test HybridEngine with empty ModelBundle (rule fallbacks + KwSampler + EndgameSolver)
    kw::HybridEngine eng;
    auto deal_fn = [](std::uint64_t s) { return kw::KwGame::make(s, int(s % 4), kw::Config::pagat()); };
    auto opt = kw::SearchOptions::level(1, 1);
    opt.worlds = 16;
    opt.bid_worlds = 8;
    const auto r = cardbot::duelSeats<kw::KwGame>(deal_fn, eng.makeAgent(opt), kw::ruleAgent(), 6, 5, 4);
    CHECK(std::isfinite(r.mean));
    std::printf("test_encoder: BidEnv (%d rows) & HybridEngine fallback duel (%+.2f +- %.2f) OK\n", batch.n, r.mean,
                r.ci95);
}

}  // namespace

int main() {
    testCanonSuitBijection();
    testPlayBatchEnv<kw::Family::kTrump2v2>("Trump2v2");
    testPlayBatchEnv<kw::Family::kTrump1v3>("Trump1v3");
    testPlayBatchEnv<kw::Family::kClosedLowNT>("ClosedLowNT");
    testPlayBatchEnv<kw::Family::kOpenMiserie>("OpenMiserie");
    testBidEnvAndHybrid();
    if (failures) {
        std::fprintf(stderr, "%d check(s) failed\n", failures);
        return 1;
    }
    std::printf("kw test_encoder: all checks passed\n");
    return 0;
}
