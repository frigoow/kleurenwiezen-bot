// Duplicate-deal evaluation harness for Kleurenwiezen:
//   --mode seats    : 4-table cyclic duplicate (1 A vs 3 B across all 4 seats)
//   --mode balanced : 6-table balanced duplicate (all C(4,2)=6 2A-vs-2B seatings)
//   Agents: random | rule | ismcts:<iters> | rollout:<worlds>
//
// Example:
//   ./build/kw_duel --a rule --b random --deals 400 --threads 4

#include "agents/rule_agent.h"
#include "agents/search_agent.h"
#include "cardbot/agents.h"
#include "cardbot/bidding.h"
#include "cardbot/eval.h"
#include "kw/game.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>

namespace {

cardbot::Agent<kw::KwGame> makeAgent(const std::string& spec, unsigned inner_threads) {
    if (spec == "random") return cardbot::randomAgent<kw::KwGame>();
    if (spec == "rule") return kw::ruleAgent();
    if (spec.rfind("ismcts:", 0) == 0) {
        cardbot::IsmctsOptions o;
        o.iterations = std::max(1, std::atoi(spec.c_str() + 7));
        o.scale = 0.05;  // rewards are on ~[-60, +60] scale
        o.threads = inner_threads;
        // Bid with ruleAgent, search card play + discards with ISMCTS
        return cardbot::phaseAgent<kw::KwGame>(
            [](const kw::KwGame& g) {
                return g.deal.phase == kw::Phase::kAuction || g.deal.phase == kw::Phase::kTroelChoice;
            },
            kw::ruleBidderAgent(), cardbot::ismctsAgent<kw::KwGame>(o));
    }
    if (spec.rfind("rollout:", 0) == 0) {
        cardbot::RolloutOptions o;
        o.worlds = std::max(1, std::atoi(spec.c_str() + 8));
        o.threads = inner_threads;
        return cardbot::phaseAgent<kw::KwGame>(
            [](const kw::KwGame& g) {
                return g.deal.phase == kw::Phase::kAuction || g.deal.phase == kw::Phase::kTroelChoice;
            },
            kw::ruleBidderAgent(), cardbot::rolloutAgent<kw::KwGame>(kw::ruleAgent(), o));
    }
    if (spec.rfind("hybrid:", 0) == 0) {
        // hybrid:<level>[:<model_dir>]
        std::string rest = spec.substr(7);
        int lvl = 1;
        std::string mdir;
        const auto pos = rest.find(':');
        if (pos == std::string::npos) {
            lvl = std::atoi(rest.c_str());
        } else {
            lvl = std::atoi(rest.substr(0, pos).c_str());
            mdir = rest.substr(pos + 1);
        }
        auto bundle = std::make_shared<kw::ModelBundle>();
        if (!mdir.empty()) bundle->loadFromDir(mdir);
        kw::HybridEngine eng(bundle);
        return eng.makeAgent(kw::SearchOptions::level(lvl, inner_threads));
    }
    std::fprintf(stderr, "Unknown agent spec: %s (expected random | rule | ismcts:N | rollout:W | hybrid:L[:dir])\n",
                 spec.c_str());
    std::exit(1);
}

}  // namespace

int main(int argc, char** argv) {
    std::string a_spec = "rule";
    std::string b_spec = "random";
    std::string mode = "seats";
    int deals = 200;
    std::uint64_t seed = 1;
    unsigned threads = 4;

    for (int i = 1; i < argc; ++i) {
        if (std::strcmp(argv[i], "--a") == 0 && i + 1 < argc) a_spec = argv[++i];
        else if (std::strcmp(argv[i], "--b") == 0 && i + 1 < argc) b_spec = argv[++i];
        else if (std::strcmp(argv[i], "--mode") == 0 && i + 1 < argc) mode = argv[++i];
        else if (std::strcmp(argv[i], "--deals") == 0 && i + 1 < argc) deals = std::atoi(argv[++i]);
        else if (std::strcmp(argv[i], "--seed") == 0 && i + 1 < argc) seed = std::strtoull(argv[++i], nullptr, 10);
        else if (std::strcmp(argv[i], "--threads") == 0 && i + 1 < argc) threads = unsigned(std::atoi(argv[++i]));
    }

    auto deal_fn = [](std::uint64_t s) { return kw::KwGame::make(s, int(s % 4), kw::Config::pagat()); };
    const auto a = makeAgent(a_spec, 1);
    const auto b = makeAgent(b_spec, 1);

    cardbot::DuelResult r;
    if (mode == "balanced") {
        r = cardbot::duelBalanced2v2<kw::KwGame>(deal_fn, a, b, deals, seed, threads);
    } else {
        r = cardbot::duelSeats<kw::KwGame>(deal_fn, a, b, deals, seed, threads);
    }

    std::printf("mode=%s  %s vs %s  (%d deals, seed=%llu):\n", mode.c_str(), a_spec.c_str(), b_spec.c_str(), r.pairs,
                static_cast<unsigned long long>(seed));
    std::printf("  A mean = %+.3f +- %.3f pts/deal  (A better: %.1f%%, tied: %.1f%%)\n", r.mean, r.ci95,
                100.0 * r.a_better, 100.0 * r.a_tied);
    return 0;
}
