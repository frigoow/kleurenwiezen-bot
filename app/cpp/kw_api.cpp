#include "kw_api.h"

#include "agents/rule_agent.h"
#include "agents/search_agent.h"
#include "cardbot/agents.h"
#include "kw/deal.h"
#include "kw/game.h"
#include "kw/observation.h"

#include <ismcts/sosolver.h>
#include <ismcts/tree/ucb1.h>

#include <algorithm>
#include <array>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

namespace {

thread_local std::string g_last_error;

int setError(const std::string& msg) {
    g_last_error = msg;
    return -1;
}

int writeText(const std::string& text, char* buf, int cap) {
    const int len = int(text.size());
    if (buf != nullptr && cap > len) {
        std::memcpy(buf, text.data(), std::size_t(len));
        buf[len] = '\0';
    }
    return len;
}

std::mutex g_models_mu;
std::shared_ptr<kw::ModelBundle> g_models = std::make_shared<kw::ModelBundle>();

std::uint64_t dealSeedFor(std::uint64_t base_seed, int deal_index) {
    return base_seed * 0x9E3779B97F4A7C15ull + std::uint64_t(deal_index + 1) * 0xBF58476D1CE4E5B9ull;
}

constexpr double kIsmctsPayoffScale = 1.0 / 30.0;

struct IsmctsLevelCfg {
    std::size_t iters_per_thread;
    unsigned threads;
};

IsmctsLevelCfg ismctsCfgForLevel(int level) {
    if (level <= 0) return {120, 1};
    if (level == 1) return {250, 2};
    return {400, 4};
}

int runIsmctsPlay(const kw::Deal& d, int level, std::vector<std::pair<int, double>>* out_values) {
    const auto legal = d.legalActions();
    if (legal.empty()) return -1;
    if (legal.size() == 1) {
        if (out_values) out_values->push_back({legal[0], 0.0});
        return legal[0];
    }
    const auto cfg = ismctsCfgForLevel(level);
    const cardbot::IsmctsGame<kw::KwGame> root(kw::KwGame::fromDeal(d), kIsmctsPayoffScale);

    std::vector<std::pair<int, std::pair<unsigned, double>>> stats;
    for (int a : legal) stats.push_back({a, {0u, 0.0}});
    auto accumulateTree = [&](const auto& trees) {
        for (const auto& tree : trees) {
            if (!tree) continue;
            for (const auto& ch : tree->children()) {
                const int m = ch->move();
                const unsigned v = ch->visits();
                if (v == 0) continue;
                const double mean_scaled = static_cast<const ISMCTS::UCBNode<int>*>(ch.get())->ucbScore(0.0);
                for (auto& kv : stats) {
                    if (kv.first == m) {
                        kv.second.first += v;
                        kv.second.second += mean_scaled * double(v);
                        break;
                    }
                }
            }
        }
    };

    int best = legal[0];
    if (cfg.threads <= 1) {
        ISMCTS::SOSolver<int> solver(cfg.iters_per_thread);
        best = solver(root);
        if (out_values) accumulateTree(solver.currentTrees());
    } else {
        ISMCTS::SOSolver<int, ISMCTS::RootParallel> solver(cfg.iters_per_thread, cfg.threads);
        best = solver(root);
        if (out_values) accumulateTree(solver.currentTrees());
    }

    if (out_values) {
        out_values->clear();
        for (const auto& kv : stats) {
            const double pts = (kv.second.first > 0) ? (kv.second.second / double(kv.second.first)) / kIsmctsPayoffScale
                                                     : 0.0;
            out_values->push_back({kv.first, pts});
        }
    }
    return best;
}

}  // namespace

struct KwSession {
    std::uint64_t seed = 1;
    int target_deals = 0;  // 0 = endless
    int deal_index = 0;    // total deals dealt (including pass-outs)
    int deals_played = 0;  // non-pass-out deals completed
    int dealer = 0;
    kw::Config cfg = kw::Config::pagat();
    std::array<int, kw::kPlayers> total_scores{0, 0, 0, 0};
    kw::Deal deal;
    std::vector<int> current_actions;
    std::vector<std::vector<int>> history_actions;

    void startDeal() {
        deal = kw::Deal::deal(dealSeedFor(seed, deal_index), dealer, cfg);
        current_actions.clear();
    }

    bool sessionFinished() const { return target_deals > 0 && deals_played >= target_deals && deal.finished(); }
};

extern "C" {

const char* kw_last_error(void) { return g_last_error.c_str(); }

int kw_models_load(const char* dir) {
    if (!dir) return setError("kw_models_load: null dir");
    auto bundle = std::make_shared<kw::ModelBundle>();
    const int n = bundle->loadFromDir(dir);
    {
        std::lock_guard<std::mutex> lk(g_models_mu);
        g_models = std::move(bundle);
    }
    return n;
}

int kw_models_info(char* buf, int cap) {
    return writeText("cardplay=ISMCTS (120/500/1600) · bidder=Rule", buf, cap);
}

KwSession* kw_new(uint64_t seed, int num_deals) {
    auto* s = new KwSession();
    s->seed = seed ? seed : 1;
    s->target_deals = std::max(0, num_deals);
    s->deal_index = 0;
    s->deals_played = 0;
    s->dealer = int(s->seed % kw::kPlayers);
    s->startDeal();
    return s;
}

KwSession* kw_clone(const KwSession* game) {
    if (!game) {
        setError("kw_clone: null game");
        return nullptr;
    }
    return new KwSession(*game);
}

void kw_free(KwSession* game) { delete game; }

int kw_next_deal(KwSession* game) {
    if (!game) return setError("kw_next_deal: null game");
    if (!game->deal.finished()) return setError("kw_next_deal: current deal not finished");
    if (game->sessionFinished()) return setError("kw_next_deal: session already finished");
    game->history_actions.push_back(game->current_actions);
    if (game->deal.contract.kind != kw::ContractKind::kNone) {
        game->dealer = (game->dealer + 1) % kw::kPlayers;
    }
    ++game->deal_index;
    game->startDeal();
    return 0;
}

int kw_hand(const KwSession* game, int seat, int64_t* out_mask) {
    if (!game || !out_mask) return setError("kw_hand: null arg");
    if (seat < 0 || seat >= kw::kPlayers) return setError("kw_hand: invalid seat");
    *out_mask = static_cast<int64_t>(game->deal.hands[std::size_t(seat)]);
    return 0;
}

int kw_apply(KwSession* game, int seat, int action) {
    if (!game) return setError("kw_apply: null game");
    if (game->deal.finished()) return setError("kw_apply: deal already finished");
    if (seat != game->deal.to_move) return setError("kw_apply: not seat's turn");
    try {
        game->deal.apply(action);
        game->current_actions.push_back(action);
        if (game->deal.finished()) {
            for (int s = 0; s < kw::kPlayers; ++s) {
                game->total_scores[std::size_t(s)] += game->deal.scores[std::size_t(s)];
            }
            if (game->deal.contract.kind != kw::ContractKind::kNone) ++game->deals_played;
        }
        return 0;
    } catch (const std::exception& e) {
        return setError(e.what());
    }
}

int kw_view(const KwSession* game, int seat, char* buf, int cap) {
    if (!game) return setError("kw_view: null game");
    if (seat < 0 || seat >= kw::kPlayers) return setError("kw_view: invalid seat");
    const kw::Observation obs = kw::Observation::fromDeal(game->deal, seat);
    const auto legal = game->deal.finished() ? std::vector<int>{} : game->deal.legalActions();

    std::ostringstream os;
    os << "{";
    os << "\"seat\":" << seat << ",";
    os << "\"dealer\":" << obs.dealer << ",";
    os << "\"deal_index\":" << game->deal_index << ",";
    os << "\"deals_played\":" << game->deals_played << ",";
    os << "\"target_deals\":" << game->target_deals << ",";
    os << "\"session_finished\":" << (game->sessionFinished() ? "true" : "false") << ",";
    os << "\"phase\":" << int(obs.phase) << ",";
    os << "\"to_move\":" << obs.to_move << ",";
    os << "\"own_hand\":" << obs.own_hand << ",";
    os << "\"own_discard\":" << obs.own_discard << ",";
    os << "\"has_troel\":" << (obs.has_troel ? "true" : "false") << ",";
    os << "\"troel_royal\":" << (obs.troel_royal ? "true" : "false") << ",";
    os << "\"troel_caller\":" << obs.troel_caller << ",";
    os << "\"troel_partner\":" << obs.troel_partner << ",";
    os << "\"troel_called_card\":" << obs.troel_called_card << ",";
    os << "\"contract\":{"
       << "\"kind\":" << int(obs.contract.kind) << ","
       << "\"level\":" << obs.contract.level << ","
       << "\"suit\":" << obs.contract.suit << ","
       << "\"declarer\":" << obs.contract.declarer << ","
       << "\"partner\":" << obs.contract.partner << ","
       << "\"multi_mask\":" << int(obs.contract.multi_mask) << ","
       << "\"name\":\"" << obs.contract.str() << "\"},";
    os << "\"open_miserie_visible\":" << (obs.open_miserie_visible ? "true" : "false") << ",";
    os << "\"visible_hands\":[" << obs.visible_hands[0] << "," << obs.visible_hands[1] << "," << obs.visible_hands[2]
       << "," << obs.visible_hands[3] << "],";
    os << "\"hand_size\":[" << obs.hand_size[0] << "," << obs.hand_size[1] << "," << obs.hand_size[2] << ","
       << obs.hand_size[3] << "],";
    os << "\"tricks_won\":[" << obs.tricks_won[0] << "," << obs.tricks_won[1] << "," << obs.tricks_won[2] << ","
       << obs.tricks_won[3] << "],";
    os << "\"deal_scores\":[" << game->deal.scores[0] << "," << game->deal.scores[1] << "," << game->deal.scores[2]
       << "," << game->deal.scores[3] << "],";
    os << "\"total_scores\":[" << game->total_scores[0] << "," << game->total_scores[1] << "," << game->total_scores[2]
       << "," << game->total_scores[3] << "],";
    os << "\"trick_cards\":[" << obs.trick_cards[0] << "," << obs.trick_cards[1] << "," << obs.trick_cards[2] << ","
       << obs.trick_cards[3] << "],";
    os << "\"trick_seats\":[" << obs.trick_seats[0] << "," << obs.trick_seats[1] << "," << obs.trick_seats[2] << ","
       << obs.trick_seats[3] << "],";
    os << "\"trick_idx\":" << obs.trick_idx << ",";
    os << "\"trick_len\":" << obs.trick_len << ",";
    os << "\"highest_kind\":" << int(game->deal.highest_kind) << ",";
    os << "\"highest_level\":" << game->deal.highest_level << ",";
    os << "\"highest_suit\":" << game->deal.highest_suit << ",";
    os << "\"bid_history\":[";
    for (std::size_t i = 0; i < obs.bid_history.size(); ++i) {
        if (i) os << ",";
        os << "{\"s\":" << obs.bid_history[i].seat << ",\"a\":" << obs.bid_history[i].action
           << ",\"l\":" << obs.bid_history[i].level << "}";
    }
    os << "],";
    os << "\"play_history\":[";
    for (std::size_t i = 0; i < obs.play_history.size(); ++i) {
        if (i) os << ",";
        os << "{\"s\":" << obs.play_history[i].seat << ",\"c\":" << obs.play_history[i].card << "}";
    }
    os << "],";
    os << "\"legal\":[";
    if (seat == obs.to_move) {
        for (std::size_t i = 0; i < legal.size(); ++i) {
            if (i) os << ",";
            os << legal[i];
        }
    }
    os << "]}";
    return writeText(os.str(), buf, cap);
}

int kw_bot_action(const KwSession* game, int seat, int level, uint64_t seed, int* out_action) {
    if (!game || !out_action) return setError("kw_bot_action: null arg");
    if (game->deal.finished()) return setError("kw_bot_action: deal finished");
    if (seat != game->deal.to_move) return setError("kw_bot_action: not seat's turn");
    if (game->deal.phase == kw::Phase::kPlay) {
        *out_action = runIsmctsPlay(game->deal, level, nullptr);
        return 0;
    }
    (void)seed;
    *out_action = kw::RuleAgent::act(game->deal);
    return 0;
}

int kw_hint(const KwSession* game, int seat, int level, uint64_t seed, int* actions, double* values, int cap,
            int* out_pick) {
    if (!game || !out_pick) return setError("kw_hint: null arg");
    if (game->deal.finished()) return setError("kw_hint: deal finished");
    if (seat != game->deal.to_move) return setError("kw_hint: not seat's turn");
    std::vector<std::pair<int, double>> vals;
    if (game->deal.phase == kw::Phase::kPlay) {
        *out_pick = runIsmctsPlay(game->deal, level, &vals);
    } else {
        (void)seed;
        *out_pick = kw::RuleAgent::act(game->deal);
        vals.push_back({*out_pick, 0.0});
    }
    const int n = std::min(cap, int(vals.size()));
    for (int i = 0; i < n; ++i) {
        if (actions) actions[i] = vals[std::size_t(i)].first;
        if (values) values[i] = vals[std::size_t(i)].second;
    }
    return n;
}

int kw_save(const KwSession* game, char* buf, int cap) {
    if (!game) return setError("kw_save: null game");
    std::ostringstream os;
    os << "KW1 " << game->seed << " " << game->target_deals << " " << game->history_actions.size() << "\n";
    for (const auto& da : game->history_actions) {
        os << da.size();
        for (int a : da) os << " " << a;
        os << "\n";
    }
    os << game->current_actions.size();
    for (int a : game->current_actions) os << " " << a;
    os << "\n";
    return writeText(os.str(), buf, cap);
}

KwSession* kw_load(const char* text) {
    if (!text) {
        setError("kw_load: null text");
        return nullptr;
    }
    std::istringstream is(text);
    std::string magic;
    std::uint64_t seed = 0;
    int target = 0;
    std::size_t n_hist = 0;
    if (!(is >> magic >> seed >> target >> n_hist) || magic != "KW1") {
        setError("kw_load: bad header");
        return nullptr;
    }
    std::unique_ptr<KwSession> s(kw_new(seed, target));
    for (std::size_t d = 0; d < n_hist; ++d) {
        std::size_t na = 0;
        if (!(is >> na)) {
            setError("kw_load: truncated history");
            return nullptr;
        }
        for (std::size_t i = 0; i < na; ++i) {
            int a = 0;
            if (!(is >> a) || kw_apply(s.get(), s->deal.to_move, a) < 0) return nullptr;
        }
        if (kw_next_deal(s.get()) < 0) return nullptr;
    }
    std::size_t nc = 0;
    if (!(is >> nc)) {
        setError("kw_load: truncated current deal");
        return nullptr;
    }
    for (std::size_t i = 0; i < nc; ++i) {
        int a = 0;
        if (!(is >> a) || kw_apply(s.get(), s->deal.to_move, a) < 0) return nullptr;
    }
    return s.release();
}

}  // extern "C"
