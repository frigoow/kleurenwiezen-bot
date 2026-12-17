// Integration tests for Kleurenwiezen + cardbot-framework:
//   - Exact EndgameSolver on adjacent 2v2, 1v3 Solo, and single-player Open Misere
//   - Zero-variance self-play on duelSeats (4-table) and duelBalanced2v2 (6-table)
//   - RuleAgent >> randomAgent and rolloutAgent > ruleAgent on 4-table cyclic duplicate

#include "agents/rule_agent.h"
#include "cardbot/agents.h"
#include "cardbot/bidding.h"
#include "cardbot/endgame.h"
#include "cardbot/eval.h"
#include "kw/game.h"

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

void testEndgameSolver() {
    std::mt19937_64 rng(99);
    // Test adjacent 2v2 Accept (seats 1 & 2 vs 0 & 3) at 2 tricks left
    kw::Deal d = kw::Deal::deal(rng, 0);
    while (d.has_troel) d = kw::Deal::deal(rng, 0);
    d.apply(kw::actPropose(kw::kHearts));
    d.apply(kw::actAccept(kw::kHearts));
    while (d.phase == kw::Phase::kAuction) d.apply(kw::kActPass);
    while (d.phase == kw::Phase::kPlay && d.tricksRemaining() > 2) d.apply(kw::RuleAgent::act(d));

    kw::KwGame g = kw::KwGame::fromDeal(d);
    CHECK(g.deal.contract.isTwoTeam());
    CHECK(g.team(1) == g.team(2) && g.team(0) == g.team(3) && g.team(1) != g.team(0));

    cardbot::EndgameSolver<kw::KwGame> solver;
    const auto res = solver.solve(g, g.toMove());
    CHECK(!res.moves.empty());
    // Exact value for opposing team must be negated (zero-sum!)
    const int opp = (g.team(g.toMove()) == g.team(0)) ? 1 : 0;
    const double opp_v = solver.value(g, opp);
    CHECK(std::fabs(res.value + opp_v) < 1e-9);

    // Test 1v3 single-player Open Misere at 2 tricks left: declarer = -3 * defender!
    kw::Deal m = kw::Deal::deal(rng, 0);
    while (m.has_troel) m = kw::Deal::deal(rng, 0);
    m.apply(kw::kActOpenMiserie);
    while (m.phase == kw::Phase::kAuction) m.apply(kw::kActPass);
    while (m.phase == kw::Phase::kPlay && m.tricksRemaining() > 2) m.apply(kw::RuleAgent::act(m));
    kw::KwGame gm = kw::KwGame::fromDeal(m);
    CHECK(gm.deal.contract.isTwoTeam());
    const double v_decl = solver.value(gm, 1);
    const double v_def = solver.value(gm, 0);
    CHECK(std::fabs(v_decl + 3.0 * v_def) < 1e-9);
    std::printf("test_search: EndgameSolver exact on adjacent 2v2 (v=%.0f) and 1v3 OpenMisere (v=%.0f)\n", res.value,
                v_decl);
}

void testDuplicateDuels() {
    auto deal_fn = [](std::uint64_t s) { return kw::KwGame::make(s, int(s % 4), kw::Config::pagat()); };

    // Exact zero-variance self-play for deterministic RuleAgent on BOTH 4-table cyclic & 6-table balanced!
    const auto self4 = cardbot::duelSeats<kw::KwGame>(deal_fn, kw::ruleAgent(), kw::ruleAgent(), 50, 7, 4);
    CHECK(std::fabs(self4.mean) < 1e-12 && self4.ci95 < 1e-12);
    const auto self6 = cardbot::duelBalanced2v2<kw::KwGame>(deal_fn, kw::ruleAgent(), kw::ruleAgent(), 40, 7, 4);
    CHECK(std::fabs(self6.mean) < 1e-12 && self6.ci95 < 1e-12);

    // RuleAgent clearly crushes RandomAgent
    const auto r_vs_rand =
        cardbot::duelSeats<kw::KwGame>(deal_fn, kw::ruleAgent(), cardbot::randomAgent<kw::KwGame>(), 80, 11, 4);
    std::printf("test_search: rule vs random (4-table cyclic, 80 deals): %+.2f +- %.2f pts/deal\n", r_vs_rand.mean,
                r_vs_rand.ci95);
    CHECK(r_vs_rand.mean - r_vs_rand.ci95 > 0.0);

    // Rollout-16 play search over RuleAgent beats pure RuleAgent
    cardbot::RolloutOptions ro;
    ro.worlds = 16;
    auto rollout_play = cardbot::phaseAgent<kw::KwGame>(
        [](const kw::KwGame& g) {
            return g.deal.phase == kw::Phase::kAuction || g.deal.phase == kw::Phase::kTroelChoice;
        },
        kw::ruleBidderAgent(), cardbot::rolloutAgent<kw::KwGame>(kw::ruleAgent(), ro));
    const auto roll_vs_rule = cardbot::duelSeats<kw::KwGame>(deal_fn, rollout_play, kw::ruleAgent(), 50, 13, 4);
    std::printf("test_search: rollout:16 vs rule (4-table cyclic, 50 deals): %+.2f +- %.2f pts/deal\n", roll_vs_rule.mean,
                roll_vs_rule.ci95);
    CHECK(roll_vs_rule.mean > 0.0);
}

}  // namespace

int main() {
    testEndgameSolver();
    testDuplicateDuels();
    if (failures) {
        std::fprintf(stderr, "%d check(s) failed\n", failures);
        return 1;
    }
    std::printf("kw test_search: all checks passed\n");
    return 0;
}
