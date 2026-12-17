#pragma once
// Card, suit, rank, and 52-card bitmask primitives for Kleurenwiezen.
//
// Suit indices follow Pagat's ascending bidding order:
//   0 = Spades (S), 1 = Clubs (C), 2 = Diamonds (D), 3 = Hearts (H).
// Rank indices follow ascending card strength:
//   0 = 2, 1 = 3, ..., 8 = 10, 9 = J, 10 = Q, 11 = K, 12 = A.
// Card id = suit * 13 + rank in [0, 51].

#include <cstdint>
#include <string>

namespace kw {

static constexpr int kPlayers = 4;
static constexpr int kSuits = 4;
static constexpr int kRanks = 13;
static constexpr int kCards = 52;
static constexpr int kHandSize = 13;

static constexpr int kSpades = 0;
static constexpr int kClubs = 1;
static constexpr int kDiamonds = 2;
static constexpr int kHearts = 3;
static constexpr int kNoTrump = 4;

static constexpr int kRank2 = 0;
static constexpr int kRank10 = 8;
static constexpr int kRankJ = 9;
static constexpr int kRankQ = 10;
static constexpr int kRankK = 11;
static constexpr int kRankA = 12;

static constexpr int kNoCard = -1;

using Mask = std::uint64_t;
static constexpr Mask kAllCardsMask = (Mask(1) << kCards) - 1;
static constexpr Mask kSuitBits = (Mask(1) << kRanks) - 1;

constexpr int makeCard(int suit, int rank) { return suit * kRanks + rank; }
constexpr int cardSuit(int c) { return c / kRanks; }
constexpr int cardRank(int c) { return c % kRanks; }
constexpr Mask cardBit(int c) { return Mask(1) << c; }
constexpr Mask suitMask(int suit) { return kSuitBits << (suit * kRanks); }
constexpr Mask suitBits(Mask hand, int suit) { return (hand >> (suit * kRanks)) & kSuitBits; }

inline int popcount(Mask m) {
#if defined(__GNUC__) || defined(__clang__)
    return __builtin_popcountll(m);
#else
    int c = 0;
    while (m) {
        m &= m - 1;
        ++c;
    }
    return c;
#endif
}

inline int lowestCard(Mask m) {
#if defined(__GNUC__) || defined(__clang__)
    return __builtin_ctzll(m);
#else
    int i = 0;
    while (!(m & 1)) {
        m >>= 1;
        ++i;
    }
    return i;
#endif
}

inline int highestCard(Mask m) {
#if defined(__GNUC__) || defined(__clang__)
    return 63 - __builtin_clzll(m);
#else
    int i = 63;
    while (!(m & (Mask(1) << i))) --i;
    return i;
#endif
}

constexpr Mask kAcesMask = cardBit(makeCard(kSpades, kRankA)) | cardBit(makeCard(kClubs, kRankA)) |
                           cardBit(makeCard(kDiamonds, kRankA)) | cardBit(makeCard(kHearts, kRankA));

inline const char* suitName(int s) {
    static constexpr const char* kNames[5] = {"S", "C", "D", "H", "NT"};
    return (s >= 0 && s <= 4) ? kNames[s] : "?";
}

inline std::string cardName(int c) {
    if (c < 0 || c >= kCards) return "--";
    static constexpr char kSuitChar[4] = {'S', 'C', 'D', 'H'};
    static constexpr const char* kRankStr[13] = {"2", "3", "4", "5", "6", "7", "8", "9", "T", "J", "Q", "K", "A"};
    return std::string(kRankStr[cardRank(c)]) + kSuitChar[cardSuit(c)];
}

}  // namespace kw
