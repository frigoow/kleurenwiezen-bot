// Unit tests for Kleurenwiezen rules, contract ladder, zero-sum scoring, and random-deal invariants.

#include "agents/rule_agent.h"
#include "kw/deal.h"

#include <array>
#include <cstdio>
#include <numeric>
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

void testContractLadder() {
    using K = kw::ContractKind;
    // Exact Pagat ascending order across all 20 rungs + suit tiebreak S < C < D < H
    const int ranks[] = {
        kw::contractRank(K::kAccept, 8, kw::kSpades),
        kw::contractRank(K::kAccept, 8, kw::kHearts),
        kw::contractRank(K::kSolo, 5, kw::kSpades),
        kw::contractRank(K::kSolo, 5, kw::kHearts),
        kw::contractRank(K::kAccept, 9, kw::kSpades),
        kw::contractRank(K::kSolo, 6, kw::kSpades),
        kw::contractRank(K::kAccept, 10, kw::kSpades),
        kw::contractRank(K::kSolo, 7, kw::kSpades),
        kw::contractRank(K::kAccept, 11, kw::kSpades),
        kw::contractRank(K::kSmallMiserie, 0, kw::kNoTrump),
        kw::contractRank(K::kAccept, 12, kw::kSpades),
        kw::contractRank(K::kSolo, 8, kw::kSpades),
        kw::contractRank(K::kPiccolo, 1, kw::kNoTrump),
        kw::contractRank(K::kAccept, 13, kw::kSpades),
        kw::contractRank(K::kAbondance, 9, kw::kSpades),
        kw::contractRank(K::kAbondance, 9, kw::kHearts),
        kw::contractRank(K::kTroel, 8, kw::kNoTrump),
        kw::contractRank(K::kGrandMiserie, 0, kw::kNoTrump),
        kw::contractRank(K::kAbondance, 10, kw::kSpades),
        kw::contractRank(K::kAbondance, 11, kw::kSpades),
        kw::contractRank(K::kOpenMiserie, 0, kw::kNoTrump),
        kw::contractRank(K::kAbondance, 12, kw::kSpades),
        kw::contractRank(K::kSoloSlam, 13, kw::kSpades),
        kw::contractRank(K::kSoloSlam, 13, kw::kHearts),
    };
    for (std::size_t i = 1; i < sizeof(ranks) / sizeof(ranks[0]); ++i) {
        CHECK(ranks[i - 1] < ranks[i]);
    }
}

void testScoringTable() {
    using K = kw::ContractKind;
    const auto cfg = kw::Config::pagat();

    // Accept 8 (adjacent partners 0 & 1!): 8->+8, 9->+11, 12->+20, 13->+30, 7->-11, 6->-14
    {
        kw::Contract c;
        c.kind = K::kAccept;
        c.level = 8;
        c.suit = kw::kHearts;
        c.declarer = 0;
        c.partner = 1;
        auto s8 = kw::scoreContract(c, {5, 3, 3, 2}, cfg);
        CHECK(s8 == (std::array<int, 4>{8, 8, -8, -8}));
        auto s9 = kw::scoreContract(c, {6, 3, 2, 2}, cfg);
        CHECK(s9 == (std::array<int, 4>{11, 11, -11, -11}));
        auto s13 = kw::scoreContract(c, {7, 6, 0, 0}, cfg);
        CHECK(s13 == (std::array<int, 4>{30, 30, -30, -30}));
        auto s7 = kw::scoreContract(c, {4, 3, 3, 3}, cfg);
        CHECK(s7 == (std::array<int, 4>{-11, -11, 11, 11}));
        auto s6 = kw::scoreContract(c, {3, 3, 4, 3}, cfg);
        CHECK(s6 == (std::array<int, 4>{-14, -14, 14, 14}));
    }

    // Solo 6: 6->+12/-4, 8->+18/-6, 9->capped at +18/-6, 5->-15/+5 (4+1=5 per opp!)
    {
        kw::Contract c;
        c.kind = K::kSolo;
        c.level = 6;
        c.suit = kw::kSpades;
        c.declarer = 2;
        CHECK(kw::scoreContract(c, {2, 3, 6, 2}, cfg) == (std::array<int, 4>{-4, -4, 12, -4}));
        CHECK(kw::scoreContract(c, {2, 2, 8, 1}, cfg) == (std::array<int, 4>{-6, -6, 18, -6}));
        CHECK(kw::scoreContract(c, {1, 2, 9, 1}, cfg) == (std::array<int, 4>{-6, -6, 18, -6}));
        CHECK(kw::scoreContract(c, {3, 3, 5, 2}, cfg) == (std::array<int, 4>{5, 5, -15, 5}));
    }

    // Solo 8: 8->+21/-7, 7->-24/+8
    {
        kw::Contract c;
        c.kind = K::kSolo;
        c.level = 8;
        c.suit = kw::kDiamonds;
        c.declarer = 0;
        CHECK(kw::scoreContract(c, {8, 2, 2, 1}, cfg) == (std::array<int, 4>{21, -7, -7, -7}));
        CHECK(kw::scoreContract(c, {7, 2, 2, 2}, cfg) == (std::array<int, 4>{-24, 8, 8, 8}));
    }

    // Troel: 8->+16, 12->+16, 13->+30, 7->-16
    {
        kw::Contract c;
        c.kind = K::kTroel;
        c.level = 8;
        c.suit = kw::kClubs;
        c.declarer = 1;
        c.partner = 3;
        CHECK(kw::scoreContract(c, {3, 5, 2, 3}, cfg) == (std::array<int, 4>{-16, 16, -16, 16}));
        CHECK(kw::scoreContract(c, {1, 6, 0, 6}, cfg) == (std::array<int, 4>{-16, 16, -16, 16}));
        CHECK(kw::scoreContract(c, {0, 7, 0, 6}, cfg) == (std::array<int, 4>{-30, 30, -30, 30}));
        CHECK(kw::scoreContract(c, {3, 4, 3, 3}, cfg) == (std::array<int, 4>{16, -16, 16, -16}));
    }

    // Abondance 9: Pagat fixed (+30/-10) vs Whisthub overtricks (11 tricks -> +60/-20)
    {
        kw::Contract c;
        c.kind = K::kAbondance;
        c.level = 9;
        c.suit = kw::kHearts;
        c.declarer = 0;
        CHECK(kw::scoreContract(c, {11, 1, 1, 0}, kw::Config::pagat()) == (std::array<int, 4>{30, -10, -10, -10}));
        CHECK(kw::scoreContract(c, {11, 1, 1, 0}, kw::Config::whisthub()) == (std::array<int, 4>{60, -20, -20, -20}));
        CHECK(kw::scoreContract(c, {13, 0, 0, 0}, kw::Config::whisthub()) == (std::array<int, 4>{90, -30, -30, -30}));
    }

    // Simultaneous Small Misere (Pagat exact worked scoring example!)
    // Two players (seats 1 and 2) play Small Misere:
    //   Both succeed: +12 each (18-6), opponents -12 each (-6-6)
    //   Seat 1 succeeds, seat 2 fails: seat 1 +24, seat 2 -24, others 0
    {
        kw::Contract c;
        c.kind = K::kSmallMiserie;
        c.multi_mask = (1u << 1) | (1u << 2);
        CHECK(kw::scoreContract(c, {6, 0, 0, 6}, cfg) == (std::array<int, 4>{-12, 12, 12, -12}));
        CHECK(kw::scoreContract(c, {5, 0, 1, 6}, cfg) == (std::array<int, 4>{0, 24, -24, 0}));
    }

    // Piccolo: exact 1 trick succeeds (+24/-8), 0 or 2 tricks fail (-24/+8)
    {
        kw::Contract c;
        c.kind = K::kPiccolo;
        c.multi_mask = (1u << 0);
        CHECK(kw::scoreContract(c, {1, 4, 4, 4}, cfg) == (std::array<int, 4>{24, -8, -8, -8}));
        CHECK(kw::scoreContract(c, {0, 5, 4, 4}, cfg) == (std::array<int, 4>{-24, 8, 8, 8}));
        CHECK(kw::scoreContract(c, {2, 4, 4, 3}, cfg) == (std::array<int, 4>{-24, 8, 8, 8}));
    }

    // Open Misere (24) & Solo Slam (60)
    {
        kw::Contract c;
        c.kind = K::kOpenMiserie;
        c.multi_mask = (1u << 3);
        CHECK(kw::scoreContract(c, {5, 4, 4, 0}, cfg) == (std::array<int, 4>{-24, -24, -24, 72}));
        kw::Contract sl;
        sl.kind = K::kSoloSlam;
        sl.level = 13;
        sl.suit = kw::kHearts;
        sl.declarer = 0;
        CHECK(kw::scoreContract(sl, {13, 0, 0, 0}, cfg) == (std::array<int, 4>{180, -60, -60, -60}));
        CHECK(kw::scoreContract(sl, {12, 1, 0, 0}, cfg) == (std::array<int, 4>{-180, 60, 60, 60}));
    }
}

void testRandomDealsInvariants() {
    std::mt19937_64 rng(2026);
    // 1. Pure random fuzz: 1,000 deals with uniformly random legal actions (no crashes, exact zero-sum, all tricks accounted)
    for (int i = 0; i < 1000; ++i) {
        kw::Deal d = kw::Deal::deal(rng, i % 4, kw::Config::pagat());
        int steps = 0;
        while (!d.finished()) {
            const auto legal = d.legalActions();
            CHECK(!legal.empty());
            const int a = legal[std::uniform_int_distribution<std::size_t>(0, legal.size() - 1)(rng)];
            if (d.phase == kw::Phase::kPlay && d.trick_idx == 1 && d.contract.kind == kw::ContractKind::kOpenMiserie) {
                CHECK(d.open_miserie_visible);
            }
            d.apply(a);
            CHECK(++steps < 200);
        }
        CHECK(d.scores[0] + d.scores[1] + d.scores[2] + d.scores[3] == 0);
        if (d.contract.kind != kw::ContractKind::kNone) {
            const int total_t = d.tricks_won[0] + d.tricks_won[1] + d.tricks_won[2] + d.tricks_won[3];
            CHECK(total_t == d.totalTricks());
            for (int s = 0; s < 4; ++s) CHECK(d.hands[std::size_t(s)] == 0);
        }
    }

    // 2. Realistic RuleAgent deals: verify all contract families appear and satisfy invariants
    int played = 0, accept = 0, solo = 0, small_m = 0, troel = 0, pass_out = 0;
    for (int i = 0; i < 1500; ++i) {
        kw::Deal d = kw::Deal::deal(rng, i % 4, kw::Config::pagat());
        while (!d.finished()) d.apply(kw::RuleAgent::act(d));
        CHECK(d.scores[0] + d.scores[1] + d.scores[2] + d.scores[3] == 0);
        if (d.contract.kind == kw::ContractKind::kNone) {
            ++pass_out;
        } else {
            ++played;
            const int total_t = d.tricks_won[0] + d.tricks_won[1] + d.tricks_won[2] + d.tricks_won[3];
            CHECK(total_t == d.totalTricks());
            if (d.contract.kind == kw::ContractKind::kAccept) ++accept;
            if (d.contract.kind == kw::ContractKind::kSolo) ++solo;
            if (d.contract.kind == kw::ContractKind::kSmallMiserie) {
                ++small_m;
                CHECK(total_t == 12);
                for (int s = 0; s < 4; ++s) CHECK(d.discards[std::size_t(s)] != kw::kNoCard);
            }
            if (d.contract.kind == kw::ContractKind::kTroel) ++troel;
        }
    }
    CHECK(played > 1000 && accept > 100 && troel > 50 && small_m > 0);
    std::printf("test_rules: 1500 RuleAgent deals (played=%d, accept=%d, solo=%d, troel=%d, small_m=%d, pass=%d)\n",
                played, accept, solo, troel, small_m, pass_out);
}

}  // namespace

int main() {
    testContractLadder();
    testScoringTable();
    testRandomDealsInvariants();
    if (failures) {
        std::fprintf(stderr, "%d check(s) failed\n", failures);
        return 1;
    }
    std::printf("kw test_rules: all checks passed\n");
    return 0;
}
