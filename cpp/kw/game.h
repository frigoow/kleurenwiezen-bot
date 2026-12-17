#pragma once
// cardbot::Game adapter for Kleurenwiezen, plugging Deal + KwSampler directly into
// cardbot::randomAgent, cardbot::ismctsAgent, cardbot::rolloutAgent, cardbot::EndgameSolver,
// cardbot::duelSeats, and cardbot::duelBalanced2v2.

#include "cardbot/game.h"
#include "kw/deal.h"
#include "kw/observation.h"
#include "kw/sampler.h"

#include <cstdint>
#include <random>
#include <vector>

namespace kw {

struct KwGame {
    using Action = int;
    static constexpr int kPlayers = kw::kPlayers;

    Deal deal;

    static KwGame make(std::uint64_t seed, int dealer = 0, Config cfg = Config::pagat()) {
        KwGame g;
        g.deal = Deal::deal(seed, dealer, cfg);
        return g;
    }

    static KwGame fromDeal(Deal d) {
        KwGame g;
        g.deal = std::move(d);
        return g;
    }

    int toMove() const { return deal.to_move; }
    bool finished() const { return deal.finished(); }
    std::vector<Action> legalActions() const { return deal.legalActions(); }
    void apply(Action a) { deal.apply(a); }
    double payoff(int seat) const { return deal.payoff(seat); }
    int team(int seat) const { return deal.team(seat); }

    KwGame determinize(int observer, std::mt19937_64& rng) const {
        const Observation obs = Observation::fromDeal(deal, observer);
        const KwSampler sampler(obs);
        const auto w = sampler.sample(rng);
        if (!w) return *this;
        KwGame out;
        out.deal = KwSampler::applyToDeal(deal, *w);
        return out;
    }
};

}  // namespace kw
