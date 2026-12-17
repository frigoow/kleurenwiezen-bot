#pragma once
// Contracts, ladder ranking, specialist family classification, and exact Pagat zero-sum scoring.

#include "kw/card.h"
#include "kw/config.h"

#include <array>
#include <cstdint>
#include <string>

namespace kw {

enum class ContractKind : std::uint8_t {
    kNone = 0,
    kAccept = 1,       // 2v2 trump, target 8..13
    kSolo = 2,         // 1v3 trump, target 5..8
    kSmallMiserie = 3, // NT, 12 tricks after 1-card discard, target 0 (multi-declarer allowed)
    kPiccolo = 4,      // NT, 13 tricks, target exact 1 (multi-declarer allowed)
    kAbondance = 5,    // 1v3 trump, target 9..12, declarer leads
    kTroel = 6,        // 2v2 trump, target 8 (or 9 if partner switches trump)
    kGrandMiserie = 7, // NT, 13 tricks, target 0 (multi-declarer allowed)
    kOpenMiserie = 8,  // NT, 13 tricks, target 0, hands exposed after trick 1 (multi-declarer allowed)
    kSoloSlam = 9      // 1v3 trump, target 13, declarer leads
};

/** The four specialist play families (docs/PLAN.md). */
enum class Family : std::uint8_t {
    kTrump2v2 = 0,     // Accept 8..13, Troel
    kTrump1v3 = 1,     // Solo 5..8, Abondance 9..12, Solo Slam
    kClosedLowNT = 2,  // Small Misere, Piccolo, Grand Misere
    kOpenMiserie = 3   // Open Misere
};

constexpr bool isNegativeContract(ContractKind k) {
    return k == ContractKind::kSmallMiserie || k == ContractKind::kPiccolo || k == ContractKind::kGrandMiserie ||
           k == ContractKind::kOpenMiserie;
}

constexpr bool hasTrump(ContractKind k) {
    return k == ContractKind::kAccept || k == ContractKind::kSolo || k == ContractKind::kAbondance ||
           k == ContractKind::kTroel || k == ContractKind::kSoloSlam;
}

constexpr Family contractFamily(ContractKind k) {
    switch (k) {
        case ContractKind::kAccept:
        case ContractKind::kTroel: return Family::kTrump2v2;
        case ContractKind::kSolo:
        case ContractKind::kAbondance:
        case ContractKind::kSoloSlam: return Family::kTrump1v3;
        case ContractKind::kOpenMiserie: return Family::kOpenMiserie;
        default: return Family::kClosedLowNT;
    }
}

/**
 * Exact ascending rank on Pagat's contract ladder (docs/RULES.md, section 2).
 * Contract A strictly outranks Contract B iff contractRank(A) > contractRank(B).
 * Suit tiebreak: Spades(0) < Clubs(1) < Diamonds(2) < Hearts(3).
 */
constexpr int contractRank(ContractKind kind, int level, int suit) {
    const int s = (suit >= 0 && suit < kSuits) ? suit : 0;
    switch (kind) {
        case ContractKind::kNone: return 0;
        case ContractKind::kAccept:
            switch (level) {
                case 8: return 1 * 4 + s;
                case 9: return 3 * 4 + s;
                case 10: return 5 * 4 + s;
                case 11: return 7 * 4 + s;
                case 12: return 9 * 4 + s;
                case 13: return 12 * 4 + s;
                default: return 0;
            }
        case ContractKind::kSolo:
            switch (level) {
                case 5: return 2 * 4 + s;
                case 6: return 4 * 4 + s;
                case 7: return 6 * 4 + s;
                case 8: return 10 * 4 + s;
                default: return 0;
            }
        case ContractKind::kSmallMiserie: return 8 * 4;
        case ContractKind::kPiccolo: return 11 * 4;
        case ContractKind::kAbondance:
            switch (level) {
                case 9: return 13 * 4 + s;
                case 10: return 16 * 4 + s;
                case 11: return 17 * 4 + s;
                case 12: return 19 * 4 + s;
                default: return 0;
            }
        case ContractKind::kTroel: return 14 * 4;
        case ContractKind::kGrandMiserie: return 15 * 4;
        case ContractKind::kOpenMiserie: return 18 * 4;
        case ContractKind::kSoloSlam: return 20 * 4 + s;
    }
    return 0;
}

/** Smallest Accept level in [8..13] for `suit` that strictly beats `min_rank`, or 0 if impossible. */
constexpr int minAcceptLevel(int suit, int min_rank) {
    for (int lvl = 8; lvl <= 13; ++lvl) {
        if (contractRank(ContractKind::kAccept, lvl, suit) > min_rank) return lvl;
    }
    return 0;
}

/** Smallest Solo level in [cfg.minSoloLevel()..8] for `suit` that strictly beats `min_rank`, or 0 if impossible. */
constexpr int minSoloLevel(int suit, int min_rank, const Config& cfg) {
    for (int lvl = cfg.minSoloLevel(); lvl <= 8; ++lvl) {
        if (contractRank(ContractKind::kSolo, lvl, suit) > min_rank) return lvl;
    }
    return 0;
}

struct Contract {
    ContractKind kind = ContractKind::kNone;
    int level = 0;                 // 8..13 Accept, 5..8 Solo, 9..12 Abondance, 8/9 Troel, 0 Miserie, 1 Piccolo, 13 Slam
    int suit = kNoTrump;           // 0..3 or kNoTrump
    int declarer = -1;             // proposer (Accept), caller (Troel), lone declarer (1v3), or first declarer (multi)
    int partner = -1;              // acceptor (Accept), Troel partner (Troel), else -1
    std::uint8_t multi_mask = 0;   // bit s = seat s declared this negative contract (1..4 bits set)
    bool troel_royal = false;      // 4-Ace Troel
    bool troel_switched = false;   // Troel partner switched trump (target 9)
    int troel_called_card = kNoCard;

    int rank() const { return contractRank(kind, level, suit); }
    Family family() const { return contractFamily(kind); }
    int totalTricks() const { return kind == ContractKind::kSmallMiserie ? 12 : 13; }

    bool isDeclarerSide(int seat) const {
        if (isNegativeContract(kind)) return (multi_mask >> seat) & 1;
        return seat == declarer || seat == partner;
    }

    int numDeclarers() const {
        if (isNegativeContract(kind)) return popcount(multi_mask);
        if (kind == ContractKind::kAccept || kind == ContractKind::kTroel) return 2;
        if (kind == ContractKind::kNone) return 0;
        return 1;
    }

    /** True iff the contract is strictly 2-team zero-sum (valid for 2-team alpha-beta). */
    bool isTwoTeam() const {
        if (kind == ContractKind::kNone) return false;
        if (isNegativeContract(kind)) return numDeclarers() == 1;
        return true;
    }

    std::string str() const {
        switch (kind) {
            case ContractKind::kNone: return "PassOut";
            case ContractKind::kAccept: return "Accept " + std::to_string(level) + suitName(suit);
            case ContractKind::kSolo: return "Solo " + std::to_string(level) + suitName(suit);
            case ContractKind::kSmallMiserie: return "SmallMiserie";
            case ContractKind::kPiccolo: return "Piccolo";
            case ContractKind::kAbondance: return "Abondance " + std::to_string(level) + suitName(suit);
            case ContractKind::kTroel: return "Troel " + std::to_string(level) + suitName(suit);
            case ContractKind::kGrandMiserie: return "GrandMiserie";
            case ContractKind::kOpenMiserie: return "OpenMiserie";
            case ContractKind::kSoloSlam: return "SoloSlam " + std::string(suitName(suit));
        }
        return "?";
    }
};

/** Exact zero-sum Pagat score per seat [0..3] (sum of returned scores is always 0). */
inline std::array<int, kPlayers> scoreContract(const Contract& c, const std::array<int, kPlayers>& tricks,
                                               const Config& cfg = Config::pagat()) {
    std::array<int, kPlayers> sc{0, 0, 0, 0};
    if (c.kind == ContractKind::kNone) return sc;

    auto pay2v2 = [&](int p, bool made) {
        const int v = made ? p : -p;
        for (int s = 0; s < kPlayers; ++s) sc[std::size_t(s)] = (s == c.declarer || s == c.partner) ? v : -v;
    };

    auto pay1v3 = [&](int decl, int p, bool made) {
        const int d = made ? p : -p;
        for (int s = 0; s < kPlayers; ++s) sc[std::size_t(s)] += (s == decl) ? (3 * d) : (-d);
    };

    switch (c.kind) {
        case ContractKind::kAccept: {
            const int won = tricks[std::size_t(c.declarer)] + tricks[std::size_t(c.partner)];
            static constexpr int kBase[14] = {0, 0, 0, 0, 0, 0, 0, 0, 8, 11, 14, 17, 20, 30};
            if (won >= c.level) {
                int p = (won == 13) ? cfg.slam_accept_score : kBase[won];
                pay2v2(p, true);
            } else {
                const int base = (c.level == 13) ? cfg.slam_accept_score : kBase[c.level];
                const int p = base + 3 * (c.level - won);
                pay2v2(p, false);
            }
            break;
        }
        case ContractKind::kSolo: {
            const int won = tricks[std::size_t(c.declarer)];
            static constexpr int kBase[9] = {0, 0, 0, 0, 0, 3, 4, 5, 7};
            if (won >= c.level) {
                int p = kBase[c.level];
                if (c.level < 8) {
                    const int capped = won > 8 ? 8 : won;
                    p += (capped - c.level);
                }
                pay1v3(c.declarer, p, true);
            } else {
                const int p = kBase[c.level] + (c.level - won);
                pay1v3(c.declarer, p, false);
            }
            break;
        }
        case ContractKind::kTroel: {
            const int won = tricks[std::size_t(c.declarer)] + tricks[std::size_t(c.partner)];
            if (won >= c.level) {
                pay2v2(won == 13 ? cfg.slam_accept_score : 16, true);
            } else {
                pay2v2(16, false);
            }
            break;
        }
        case ContractKind::kAbondance: {
            const int won = tricks[std::size_t(c.declarer)];
            static constexpr int kBase[13] = {0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 15, 20, 30};
            if (won >= c.level) {
                int eff = c.level;
                if (cfg.abondance_overtricks) eff = won > 12 ? 12 : won;
                pay1v3(c.declarer, kBase[eff], true);
            } else {
                pay1v3(c.declarer, kBase[c.level], false);
            }
            break;
        }
        case ContractKind::kSoloSlam: {
            const int won = tricks[std::size_t(c.declarer)];
            pay1v3(c.declarer, 60, won == 13);
            break;
        }
        case ContractKind::kSmallMiserie:
        case ContractKind::kPiccolo:
        case ContractKind::kGrandMiserie:
        case ContractKind::kOpenMiserie: {
            const int target = (c.kind == ContractKind::kPiccolo) ? 1 : 0;
            const int base = c.kind == ContractKind::kSmallMiserie   ? 6
                             : c.kind == ContractKind::kPiccolo      ? 8
                             : c.kind == ContractKind::kGrandMiserie ? 12
                                                                     : 24;
            for (int s = 0; s < kPlayers; ++s) {
                if ((c.multi_mask >> s) & 1) {
                    pay1v3(s, base, tricks[std::size_t(s)] == target);
                }
            }
            break;
        }
        case ContractKind::kNone: break;
    }
    return sc;
}

}  // namespace kw
