#pragma once
// Hybrid neural + belief-DP + CRN rollout + exact alpha-beta search agent for Kleurenwiezen,
// plus BMCS-lite test-time bidding search over cardbot/models.h, cardbot/search.h, and cardbot/endgame.h.
//
// Works gracefully with any subset of loaded models: missing weights fall back cleanly to uniform
// KwSampler, RuleAgent playouts, and RuleAgent bidding so the full search stack is testable before training.

#include "agents/rule_agent.h"
#include "cardbot/bidding.h"
#include "cardbot/endgame.h"
#include "cardbot/models.h"
#include "cardbot/policy.h"
#include "cardbot/search.h"
#include "kw/encoder.h"
#include "kw/game.h"
#include "kw/observation.h"
#include "kw/sampler.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <memory>
#include <random>
#include <string>
#include <utility>
#include <vector>

namespace kw {

struct FamilyModels {
    std::shared_ptr<const cardbot::FastPolicyModel> fast;
    std::shared_ptr<const cardbot::BeliefModel> belief;
    std::shared_ptr<const cardbot::QGruModel> q;
};

struct ModelBundle {
    std::shared_ptr<const cardbot::BidModel> bid;
    std::array<FamilyModels, 4> fam{};

    static const char* familyTag(Family f) {
        switch (f) {
            case Family::kTrump2v2: return "trump2v2";
            case Family::kTrump1v3: return "trump1v3";
            case Family::kClosedLowNT: return "closed_low_nt";
            case Family::kOpenMiserie: return "open_miserie";
        }
        return "trump2v2";
    }

    /** Loads any present binary weight files from `dir`; returns count of files loaded. */
    int loadFromDir(const std::string& dir) {
        int n = 0;
        auto tryBid = [&](const std::string& path) {
            auto m = std::make_shared<cardbot::BidModel>();
            if (m->load(path, "KWB1", KwBidEncoder::kFeatDim, KwBidEncoder::kHistDim, KwBidEncoder::kNumBids)) {
                bid = std::move(m);
                ++n;
            }
        };
        tryBid(dir + "/kw_bid.bin");

        for (int fi = 0; fi < 4; ++fi) {
            const Family f = Family(fi);
            const std::string pfx = dir + "/kw_" + familyTag(f);
            {
                auto m = std::make_shared<cardbot::FastPolicyModel>();
                if (m->load(pfx + "_fast.bin", "KWP1", -1, PlayFeatures::kStateDim, PlayFeatures::kPolicyDim)) {
                    fam[std::size_t(fi)].fast = std::move(m);
                    ++n;
                }
            }
            {
                const int n_seats = (f == Family::kClosedLowNT) ? 4 : 3;
                auto m = std::make_shared<cardbot::BeliefModel>();
                if (m->load(pfx + "_belief.bin", kCards, n_seats, "KWB2", PlayFeatures::kStateDim,
                            PlayFeatures::kPlyDim)) {
                    fam[std::size_t(fi)].belief = std::move(m);
                    ++n;
                }
            }
            {
                auto m = std::make_shared<cardbot::QGruModel>();
                if (m->load(pfx + "_q.bin", "KWQ1", PlayFeatures::kStateDim, PlayFeatures::kPlyDim,
                            PlayFeatures::kActionDim)) {
                    fam[std::size_t(fi)].q = std::move(m);
                    ++n;
                }
            }
        }
        return n;
    }

    std::string summary() const {
        std::string s = "bid=" + std::string(bid && bid->loaded() ? "yes" : "no");
        for (int fi = 0; fi < 4; ++fi) {
            const auto& fm = fam[std::size_t(fi)];
            s += " " + std::string(familyTag(Family(fi))) + "=[";
            s += (fm.fast && fm.fast->loaded()) ? "F" : "-";
            s += (fm.belief && fm.belief->loaded()) ? "B" : "-";
            s += (fm.q && fm.q->loaded()) ? "Q" : "-";
            s += "]";
        }
        return s;
    }
};

// ------------------------------------------------------------------ Endgame hooks (touching-card pruning + ordering)

struct KwEndgameHooks : cardbot::EndgameHooks<KwGame> {
    /** Prunes equivalent touching cards within the same suit (ranks contiguous in unplayed cards). */
    std::vector<int> moves(const KwGame& g) const {
        const Deal& d = g.deal;
        if (d.phase != Phase::kPlay) return d.legalActions();
        const Mask legal = d.legalCardMask();
        const Mask unplayed = d.hands[0] | d.hands[1] | d.hands[2] | d.hands[3];
        std::vector<int> out;
        out.reserve(13);
        for (int suit = 0; suit < kSuits; ++suit) {
            Mask sl = suitBits(legal, suit);
            if (!sl) continue;
            const Mask su = suitBits(unplayed, suit);
            int prev_rank = -2;
            while (sl) {
                const int r = lowestCard(sl);
                sl &= sl - 1;
                // Two legal cards r and prev_rank are touching if no unplayed card lies strictly between them
                bool touching = false;
                if (prev_rank >= 0) {
                    const Mask between = ((Mask(1) << r) - 1) & ~((Mask(1) << (prev_rank + 1)) - 1);
                    if ((su & between) == 0) touching = true;
                }
                if (!touching) out.push_back(makeCard(suit, r));
                prev_rank = r;
            }
        }
        return out;
    }

    int priority(const KwGame& g, const int& a) const {
        const Deal& d = g.deal;
        if (!isCardAction(a)) return 0;
        const int trump = PlayFeatures::activeTrump(d);
        const bool neg = isNegativeContract(d.contract.kind);
        if (neg) return kRanks - cardRank(a);
        return (cardSuit(a) == trump ? 20 : 0) + cardRank(a);
    }

    bool cacheable(const KwGame& g) const { return g.deal.phase == Phase::kPlay && g.deal.trick_len == 0; }

    std::uint64_t key(const KwGame& g) const {
        const Deal& d = g.deal;
        std::uint64_t h = 0x9E3779B97F4A7C15ull;
        auto mix = [&](std::uint64_t x) {
            h ^= x + 0x9E3779B97F4A7C15ull + (h << 6) + (h >> 2);
        };
        for (int s = 0; s < kPlayers; ++s) mix(d.hands[std::size_t(s)]);
        mix(std::uint64_t(d.to_move) | (std::uint64_t(d.tricks_won[0]) << 4) | (std::uint64_t(d.tricks_won[1]) << 10) |
            (std::uint64_t(d.tricks_won[2]) << 16) | (std::uint64_t(d.tricks_won[3]) << 22));
        return h;
    }
};

// ------------------------------------------------------------------ Search options & results

struct SearchOptions {
    int worlds = 64;
    int endgame_tricks = 3;         // exact AB handoff inside rollouts for 2-team contracts (0 disables)
    int root_exact_tricks = 3;      // exact AB directly at root for 2-team contracts (0 disables)
    int open_miserie_exact = 5;     // deeper boolean AB handoff for single-declarer Open Misere
    double rollout_temp = 0.5;      // CRN softmax temperature on FastPolicy rollouts (<=0: greedy)
    double belief_temp = 1.0;       // temperature on BeliefModel probabilities
    double q_blend = 0.25;          // root Q-GRU blend weight (0 disables)
    int q_taper_trick = 10;         // linearly taper q_blend toward 0 by this trick index
    bool race = true;
    int race_min = 32;
    int race_step = 32;
    double race_z = 2.0;
    unsigned threads = 4;

    // BMCS-lite test-time bidding search
    int bid_worlds = 32;            // 0 disables test-time bidding search (uses BidModel / RuleBidder directly)
    int bid_max_candidates = 4;
    double bid_search_margin = 0.25;// fast-exit if top-1 BidNet value beats top-2 by >= margin (in scaled units)
    double bid_q_blend = 0.20;

    static SearchOptions level(int lvl, unsigned threads = 4) {
        SearchOptions o;
        o.threads = threads;
        if (lvl <= 0) {
            o.worlds = 0;  // instant FastPolicy / RuleAgent
            o.bid_worlds = 0;
        } else if (lvl == 1) {
            o.worlds = 64;
            o.endgame_tricks = 3;
            o.root_exact_tricks = 3;
            o.bid_worlds = 16;
        } else {
            o.worlds = 192;
            o.endgame_tricks = 4;
            o.root_exact_tricks = 4;
            o.open_miserie_exact = 6;
            o.bid_worlds = 48;
        }
        return o;
    }
};

struct AnalysisResult {
    int best_action = kActPass;
    int worlds = 0;
    std::vector<std::pair<int, double>> values;  // (action, expected zero-sum table points for seat)
};

// ------------------------------------------------------------------ Core hybrid search

class HybridEngine {
public:
    explicit HybridEngine(std::shared_ptr<const ModelBundle> models = nullptr)
        : models_(models ? std::move(models) : std::make_shared<ModelBundle>()) {}

    const ModelBundle& models() const { return *models_; }

    /** Fast policy (with optional CRN softmax temperature) or RuleAgent fallback for one play/discard turn. */
    int fastPlayAction(const Deal& d, double temp, std::uint64_t world_seed, int step) const {
        const auto legal = d.legalActions();
        if (legal.size() == 1) return legal[0];
        const auto& fm = models_->fam[std::size_t(d.contract.family())];
        if (!fm.fast || !fm.fast->loaded()) return RuleAgent::act(d);

        thread_local std::vector<float> state, hist, logits;
        state.assign(PlayFeatures::kStateDim, 0.0f);
        hist.assign(std::size_t(PlayFeatures::kMaxPlies) * PlayFeatures::kPlyDim, 0.0f);
        logits.resize(PlayFeatures::kPolicyDim);
        PlayFeatures::encodeStateAndHistory(d, d.to_move, state.data(), hist.data());
        fm.fast->forward(state.data(), logits.data());

        std::vector<float> l_legal(legal.size());
        for (std::size_t i = 0; i < legal.size(); ++i) {
            l_legal[i] = logits[std::size_t(PlayFeatures::actionSlot(d, legal[i]))];
        }
        return legal[cardbot::sampleLogits(l_legal, temp, world_seed, step)];
    }

    /** Fast BidNet argmax or RuleBidder fallback. */
    int fastBidAction(const Deal& d) const {
        const auto legal = d.legalActions();
        if (legal.size() == 1) return legal[0];
        if (!models_->bid || !models_->bid->loaded()) return RuleAgent::chooseBid(d);
        KwBidEncoder enc;
        enc.cfg = d.cfg;
        const auto vals = cardbot::bidValues(*models_->bid, enc, KwGame::fromDeal(d), legal);
        return legal[std::size_t(std::max_element(vals.begin(), vals.end()) - vals.begin())];
    }

    /** Full search + per-action value analysis (used for both bot play and UI hints). */
    AnalysisResult analyze(const Deal& d, const SearchOptions& opt, std::mt19937_64& rng) const {
        const auto legal = d.legalActions();
        AnalysisResult res;
        if (legal.empty()) return res;
        if (legal.size() == 1) {
            res.best_action = legal[0];
            res.values.push_back({legal[0], 0.0});
            return res;
        }
        if (d.phase == Phase::kAuction || d.phase == Phase::kTroelChoice) {
            return analyzeBid(d, legal, opt, rng);
        }
        return analyzePlay(d, legal, opt, rng);
    }

    int chooseAction(const Deal& d, const SearchOptions& opt, std::mt19937_64& rng) const {
        return analyze(d, opt, rng).best_action;
    }

    cardbot::Agent<KwGame> makeAgent(SearchOptions opt) const {
        auto self = *this;
        return [self, opt](const KwGame& g, std::mt19937_64& rng) { return self.chooseAction(g.deal, opt, rng); };
    }

private:
    AnalysisResult analyzeBid(const Deal& d, const std::vector<int>& legal, const SearchOptions& opt,
                              std::mt19937_64& rng) const {
        AnalysisResult res;
        const int seat = d.to_move;
        const bool has_bid_net = (models_->bid && models_->bid->loaded());

        std::vector<double> prior_vals(legal.size(), 0.0);
        if (has_bid_net) {
            KwBidEncoder enc;
            enc.cfg = d.cfg;
            const auto bv = cardbot::bidValues(*models_->bid, enc, KwGame::fromDeal(d), legal);
            for (std::size_t i = 0; i < legal.size(); ++i) prior_vals[i] = double(bv[i]) * 20.0;
        }

        // Level 0 or disabled BMCS-lite: instant decision
        if (opt.bid_worlds <= 0) {
            if (has_bid_net) {
                std::size_t best = 0;
                for (std::size_t i = 0; i < legal.size(); ++i) {
                    res.values.push_back({legal[i], prior_vals[i]});
                    if (prior_vals[i] > prior_vals[best]) best = i;
                }
                res.best_action = legal[best];
            } else {
                res.best_action = RuleAgent::chooseBid(d);
                for (int a : legal) res.values.push_back({a, a == res.best_action ? 1.0 : 0.0});
            }
            return res;
        }

        // Fast-exit when BidNet has a clear winner
        std::vector<std::size_t> order(legal.size());
        for (std::size_t i = 0; i < legal.size(); ++i) order[i] = i;
        if (has_bid_net) {
            std::sort(order.begin(), order.end(), [&](std::size_t a, std::size_t b) { return prior_vals[a] > prior_vals[b]; });
            if (order.size() >= 2 && (prior_vals[order[0]] - prior_vals[order[1]]) >= opt.bid_search_margin * 20.0) {
                res.best_action = legal[order[0]];
                for (std::size_t i = 0; i < legal.size(); ++i) res.values.push_back({legal[i], prior_vals[i]});
                return res;
            }
        }

        // Select top candidate bids to evaluate via CRN rollouts
        std::vector<int> cands;
        std::vector<double> cand_prior;
        if (has_bid_net) {
            const std::size_t nc = std::min<std::size_t>(order.size(), std::size_t(std::max(2, opt.bid_max_candidates)));
            for (std::size_t i = 0; i < nc; ++i) {
                cands.push_back(legal[order[i]]);
                cand_prior.push_back(prior_vals[order[i]]);
            }
        } else {
            // Without BidNet, always test Pass + RuleBidder pick + up to 2 plausible alternatives
            const int rp = RuleAgent::chooseBid(d);
            cands.push_back(rp);
            if (rp != kActPass && std::find(legal.begin(), legal.end(), kActPass) != legal.end())
                cands.push_back(kActPass);
            for (int a : legal) {
                if (int(cands.size()) >= opt.bid_max_candidates) break;
                if (std::find(cands.begin(), cands.end(), a) == cands.end()) cands.push_back(a);
            }
            cand_prior.assign(cands.size(), 0.0);
        }

        const Observation obs = Observation::fromDeal(d, seat);
        const KwSampler samp(obs);
        std::vector<Deal> worlds;
        worlds.reserve(std::size_t(opt.bid_worlds));
        for (int w = 0; w < opt.bid_worlds; ++w) {
            if (auto h = samp.sample(rng)) worlds.push_back(KwSampler::applyToDeal(d, *h));
        }
        if (worlds.empty()) {
            res.best_action = fastBidAction(d);
            res.values.push_back({res.best_action, 0.0});
            return res;
        }

        const std::size_t nw = worlds.size();
        const std::uint64_t base_seed = rng();
        std::vector<double> wts(nw, 1.0);
        cardbot::QBlend qb;
        if (has_bid_net && opt.bid_q_blend > 0.0) {
            qb.weight = opt.bid_q_blend;
            qb.q = cand_prior;
        }
        cardbot::RaceOptions ro;
        ro.race = false;
        ro.z = -1.0;
        ro.threads = opt.threads;

        const auto rr = cardbot::raceMoves<int>(
            cands, wts, false, false, cands[0],
            [&](std::size_t w, const std::vector<char>& alive, std::vector<double>& val) {
                const std::uint64_t wseed = base_seed ^ (std::uint64_t(w + 1) * 0x9E3779B97F4A7C15ull);
                for (std::size_t i = 0; i < cands.size(); ++i) {
                    if (!alive[i]) continue;
                    Deal sim = worlds[w];
                    sim.apply(cands[i]);
                    int step = 0;
                    while (!sim.finished()) {
                        if (sim.phase == Phase::kAuction || sim.phase == Phase::kTroelChoice) {
                            sim.apply(fastBidAction(sim));
                        } else {
                            sim.apply(fastPlayAction(sim, opt.rollout_temp, wseed, step++));
                        }
                    }
                    val[i * nw + w] = sim.payoff(seat);
                }
            },
            qb, ro);

        res.best_action = rr.move;
        res.worlds = rr.worlds;
        res.values = rr.values;
        return res;
    }

    AnalysisResult analyzePlay(const Deal& d, const std::vector<int>& legal, const SearchOptions& opt,
                               std::mt19937_64& rng) const {
        AnalysisResult res;
        const int seat = d.to_move;
        const Family fam = d.contract.family();
        const auto& fm = models_->fam[std::size_t(fam)];

        // Level 0 (instant): FastPolicy or RuleAgent
        if (opt.worlds <= 0) {
            res.best_action = fastPlayAction(d, 0.0, 0, 0);
            for (int a : legal) res.values.push_back({a, a == res.best_action ? 1.0 : 0.0});
            return res;
        }

        // Compute optional root Q-GRU values (rescaled back to table points!)
        cardbot::QBlend qb;
        if (fm.q && fm.q->loaded() && opt.q_blend > 0.0) {
            thread_local std::vector<float> state, hist, acts, q_out;
            state.assign(PlayFeatures::kStateDim, 0.0f);
            hist.assign(std::size_t(PlayFeatures::kMaxPlies) * PlayFeatures::kPlyDim, 0.0f);
            const int n_plies = PlayFeatures::encodeStateAndHistory(d, seat, state.data(), hist.data());
            acts.assign(legal.size() * PlayFeatures::kActionDim, 0.0f);
            for (std::size_t i = 0; i < legal.size(); ++i) {
                PlayFeatures::encodeAction(d, seat, legal[i], acts.data() + i * PlayFeatures::kActionDim);
            }
            q_out.resize(legal.size());
            fm.q->forwardQ(state.data(), hist.data(), n_plies, acts.data(), int(legal.size()), q_out.data());
            const float scale = roleRewardScale(d.contract, seat);
            qb.q.resize(legal.size());
            for (std::size_t i = 0; i < legal.size(); ++i) qb.q[i] = double(q_out[i]) * double(scale);
            const double taper =
                (opt.q_taper_trick > 0) ? std::max(0.0, 1.0 - double(d.trick_idx) / double(opt.q_taper_trick)) : 1.0;
            qb.weight = opt.q_blend * taper;
        }

        // Sample or enumerate consistent worlds (belief-weighted when BeliefModel is loaded)
        const Observation obs = Observation::fromDeal(d, seat);
        const KwSampler samp(obs);
        cardbot::WorldSet<Deal> ws;
        const double total = samp.count();
        if (total > 0.0 && total <= double(opt.worlds)) {
            const auto all = samp.enumerate(std::uint64_t(opt.worlds));
            ws.enumerated = true;
            ws.states.reserve(all.size());
            ws.weights.assign(all.size(), 1.0);
            for (const auto& wh : all) ws.states.push_back(KwSampler::applyToDeal(d, wh));
        } else {
            std::vector<WorldHands> drawn;
            if (fm.belief && fm.belief->loaded() && !samp.hasHiddenDiscards() && samp.numHiddenSeats() > 0) {
                thread_local std::vector<float> state, hist, marg, probs;
                state.assign(PlayFeatures::kStateDim, 0.0f);
                hist.assign(std::size_t(PlayFeatures::kMaxPlies) * PlayFeatures::kPlyDim, 0.0f);
                const int n_plies = PlayFeatures::encodeStateAndHistory(d, seat, state.data(), hist.data());
                const int n_seats = fm.belief->numSeats();
                marg.assign(std::size_t(kCards * n_seats), 0.0f);
                std::array<std::int8_t, kCards> dummy_tgt{};
                PlayFeatures::encodeBelief(d, seat, n_seats, dummy_tgt.data(), marg.data());
                probs.resize(std::size_t(kCards * n_seats));
                fm.belief->forwardProbs(state.data(), hist.data(), n_plies, marg.data(), probs.data(),
                                        float(opt.belief_temp));
                // Map canonical-card fixed-relative-seat probs back to raw-card sampler-slot weights
                const int trump = PlayFeatures::activeTrump(d);
                std::array<std::array<double, 3>, kCards> wmat{};
                for (int c : samp.unseenCards()) {
                    const int cc = canonCard(c, trump);
                    for (int k = 0; k < samp.numHiddenSeats(); ++k) {
                        const int hs = samp.hiddenSeats()[std::size_t(k)];
                        const int rel_slot = ((hs - seat + kPlayers) % kPlayers) - 1;
                        wmat[std::size_t(c)][std::size_t(k)] =
                            std::max(1e-6, double(probs[std::size_t(cc * n_seats + rel_slot)]));
                    }
                }
                drawn = samp.sampleWeightedBatch(rng, wmat, opt.worlds);
            } else {
                drawn.reserve(std::size_t(opt.worlds));
                for (int w = 0; w < opt.worlds; ++w) {
                    if (auto wh = samp.sample(rng)) drawn.push_back(*wh);
                }
            }
            // Deduplicate identical hidden worlds so each unique world is evaluated once with full multiplicity
            std::vector<std::array<Mask, kPlayers>> keys;
            keys.reserve(drawn.size());
            ws.states.reserve(drawn.size());
            ws.weights.assign(drawn.size(), 1.0);
            for (const auto& wh : drawn) {
                keys.push_back(wh.hands);
                ws.states.push_back(KwSampler::applyToDeal(d, wh));
            }
            cardbot::dedupWorlds(keys, ws);
        }

        if (ws.states.empty()) {
            res.best_action = fastPlayAction(d, 0.0, 0, 0);
            res.values.push_back({res.best_action, 0.0});
            return res;
        }

        // Exact alpha-beta eligibility: strictly 2-team contracts only (NEVER multi-player Misere/Piccolo!)
        const bool can_ab = (d.phase == Phase::kPlay && d.contract.isTwoTeam());
        const int exact_cap =
            (d.contract.kind == ContractKind::kOpenMiserie) ? opt.open_miserie_exact : opt.root_exact_tricks;
        const bool root_exact = can_ab && exact_cap > 0 && d.tricksRemaining() <= exact_cap;
        const int leaf_cap =
            (d.contract.kind == ContractKind::kOpenMiserie) ? opt.open_miserie_exact : opt.endgame_tricks;

        const std::size_t nw = ws.states.size();
        const std::uint64_t base_seed = rng();
        cardbot::RaceOptions ro;
        ro.race = opt.race && !root_exact;
        ro.race_min = opt.race_min;
        ro.race_step = opt.race_step;
        ro.race_z = opt.race_z;
        ro.z = -1.0;
        ro.threads = opt.threads;

        const auto rr = cardbot::raceMoves<int>(
            legal, ws.weights, ws.enumerated, root_exact, legal[0],
            [&](std::size_t w, const std::vector<char>& alive, std::vector<double>& val) {
                thread_local cardbot::EndgameSolver<KwGame, KwEndgameHooks> solver(KwEndgameHooks{},
                                                                                   cardbot::EndgameOptions{15});
                const std::uint64_t wseed = base_seed ^ (std::uint64_t(w + 1) * 0xBF58476D1CE4E5B9ull);
                for (std::size_t i = 0; i < legal.size(); ++i) {
                    if (!alive[i]) continue;
                    Deal sim = ws.states[w];
                    sim.apply(legal[i]);
                    if (sim.finished()) {
                        val[i * nw + w] = sim.payoff(seat);
                        continue;
                    }
                    if (root_exact) {
                        val[i * nw + w] = solver.value(KwGame::fromDeal(sim), seat);
                        continue;
                    }
                    int step = 0;
                    while (!sim.finished()) {
                        if (can_ab && leaf_cap > 0 && sim.phase == Phase::kPlay && sim.trick_len == 0 &&
                            sim.tricksRemaining() <= leaf_cap) {
                            val[i * nw + w] = solver.value(KwGame::fromDeal(sim), seat);
                            break;
                        }
                        sim.apply(fastPlayAction(sim, opt.rollout_temp, wseed, step++));
                    }
                    if (sim.finished()) val[i * nw + w] = sim.payoff(seat);
                }
            },
            qb, ro);

        res.best_action = rr.move;
        res.worlds = rr.worlds;
        res.values = rr.values;
        return res;
    }

    std::shared_ptr<const ModelBundle> models_;
};

}  // namespace kw
