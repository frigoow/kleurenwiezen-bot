// pybind11 module `kw_cpp`: exposes the 4 specialist BatchEnvs, counterfactual BidEnv
// (with per-family FastPolicy routing and mixed-table opponents), C++ binary model loaders,
// and hybrid search evaluation for Python training & testing.

#include "agents/rule_agent.h"
#include "agents/search_agent.h"
#include "cardbot/eval.h"
#include "cardbot/python.h"
#include "kw/encoder.h"
#include "kw/game.h"

#include <pybind11/numpy.h>
#include <pybind11/pybind11.h>
#include <pybind11/stl.h>

#include <memory>
#include <string>
#include <vector>

namespace py = pybind11;

namespace {

template <kw::Family F>
void bindPlayEnv(py::module_& m, const char* name) {
    cardbot::bindBatchEnv<kw::KwGame, kw::PlayEncoder<F>, kw::KwBidEncoder>(m, name);
}

/** Mixed-table presets for counterfactual BidEnv training (Belot lesson: prevents private relays). */
void configureMixedTable(cardbot::BidEnv<kw::KwGame, kw::KwBidEncoder>& benv, const std::string& mode) {
    if (mode == "selfplay") {
        benv.setTable({});
        return;
    }
    if (mode == "mixed") {
        // 50% pure self-play (0,0,0,0), 25% 2 learner + 2 RuleBidder (0,1,0,1), 25% 1 learner + 3 RuleBidder
        benv.setTable([](int deal) {
            const int r = deal % 4;
            if (r < 2) return std::array<int, 4>{0, 0, 0, 0};
            if (r == 2) return std::array<int, 4>{0, 1, 0, 1};
            const int ls = (deal / 4) % 4;
            std::array<int, 4> t{1, 1, 1, 1};
            t[std::size_t(ls)] = 0;
            return t;
        });
        return;
    }
    throw std::invalid_argument("Unknown table mode (expected 'selfplay' or 'mixed'): " + mode);
}

}  // namespace

PYBIND11_MODULE(kw_cpp, m) {
    m.doc() = "Kleurenwiezen C++17 engine, specialist BatchEnvs, BidEnv, and HybridEngine";

    // Layout constants for Python symmetry & sanity checks
    m.attr("STATE_DIM") = kw::PlayFeatures::kStateDim;
    m.attr("STATE_CARD_BLOCKS") = kw::PlayFeatures::kStateCardBlocks;
    m.attr("STATE_SUIT_BLOCKS") = kw::PlayFeatures::kStateSuitBlocks;
    m.attr("STATE_SUIT_OFFSET") = kw::PlayFeatures::kStateSuitOffset;
    m.attr("STATE_SCALAR_OFFSET") = kw::PlayFeatures::kStateScalarOffset;
    m.attr("PLY_DIM") = kw::PlayFeatures::kPlyDim;
    m.attr("MAX_PLIES") = kw::PlayFeatures::kMaxPlies;
    m.attr("ACTION_DIM") = kw::PlayFeatures::kActionDim;
    m.attr("MAX_LEGAL") = kw::PlayFeatures::kMaxLegal;
    m.attr("POLICY_DIM") = kw::PlayFeatures::kPolicyDim;
    m.attr("BID_FEAT_DIM") = kw::KwBidEncoder::kFeatDim;
    m.attr("BID_HIST_DIM") = kw::KwBidEncoder::kHistDim;
    m.attr("BID_MAX_HIST") = kw::KwBidEncoder::kMaxHist;
    m.attr("NUM_BIDS") = kw::KwBidEncoder::kNumBids;

    // 4 specialist card-play BatchEnvs (each with kRewardSlots=4, kSeatReward=true, belief targets/marginals)
    bindPlayEnv<kw::Family::kTrump2v2>(m, "BatchEnvTrump2v2");
    bindPlayEnv<kw::Family::kTrump1v3>(m, "BatchEnvTrump1v3");
    bindPlayEnv<kw::Family::kClosedLowNT>(m, "BatchEnvClosedLowNT");
    bindPlayEnv<kw::Family::kOpenMiserie>(m, "BatchEnvOpenMiserie");

    // Counterfactual BidEnv (kSeatReward=true, duelSeats evaluation)
    auto bid_cls = cardbot::bindBidEnv<kw::KwGame, kw::KwBidEncoder, kw::PlayEncoder<kw::Family::kTrump2v2>>(m, "BidEnv");
    bid_cls.def("use_rule_play", [](cardbot::BidEnv<kw::KwGame, kw::KwBidEncoder>& benv) {
        benv.setPlayAgent(kw::ruleAgent());
    });
    bid_cls.def("use_model_dir",
                [](cardbot::BidEnv<kw::KwGame, kw::KwBidEncoder>& benv, const std::string& dir, double temp) {
                    auto bundle = std::make_shared<kw::ModelBundle>();
                    const int n = bundle->loadFromDir(dir);
                    kw::HybridEngine eng(bundle);
                    benv.setPlayAgent([eng, temp](const kw::KwGame& g, std::mt19937_64& rng) {
                        return eng.fastPlayAction(g.deal, temp, rng(), int(g.deal.play_history.size()));
                    });
                    return n;
                },
                py::arg("dir"), py::arg("temperature") = 0.0);
    bid_cls.def("set_table_mode", &configureMixedTable, py::arg("mode"));

    // Standard C++ binary model wrappers
    cardbot::bindQGru(m);
    cardbot::bindFastPolicy(m);
    cardbot::bindBeliefModel(m);
    cardbot::bindBidModel(m);

    // Hybrid evaluation helper from Python
    m.def(
        "duel_hybrid_vs_rule",
        [](const std::string& model_dir, int level, int deals, std::uint64_t seed, unsigned threads, bool balanced) {
            auto bundle = std::make_shared<kw::ModelBundle>();
            if (!model_dir.empty()) bundle->loadFromDir(model_dir);
            kw::HybridEngine eng(bundle);
            const auto a = eng.makeAgent(kw::SearchOptions::level(level, 1));
            const auto b = kw::ruleAgent();
            auto deal_fn = [](std::uint64_t s) { return kw::KwGame::make(s, int(s % 4), kw::Config::pagat()); };
            cardbot::DuelResult r;
            {
                py::gil_scoped_release release;
                r = balanced ? cardbot::duelBalanced2v2<kw::KwGame>(deal_fn, a, b, deals, seed, threads)
                             : cardbot::duelSeats<kw::KwGame>(deal_fn, a, b, deals, seed, threads);
            }
            return py::make_tuple(r.mean, r.ci95, r.a_better, r.a_tied);
        },
        py::arg("model_dir") = "", py::arg("level") = 1, py::arg("deals") = 100, py::arg("seed") = 1,
        py::arg("threads") = 4, py::arg("balanced") = false);
}
