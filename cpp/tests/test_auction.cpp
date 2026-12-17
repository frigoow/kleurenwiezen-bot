// Regression tests reproducing ALL 8 worked bidding examples from pagat.com/boston/kleurenwiezen.html,
// plus Troel / Royal Troel, Wait, Pass Parole, and Rondpas invariants.

#include "kw/deal.h"

#include <algorithm>
#include <array>
#include <cstdio>

namespace {

int failures = 0;
#define CHECK(cond)                                                                                           \
    do {                                                                                                      \
        if (!(cond)) {                                                                                        \
            std::fprintf(stderr, "%s:%d: CHECK(%s)\n", __FILE__, __LINE__, #cond);                            \
            ++failures;                                                                                       \
        }                                                                                                     \
    } while (0)

// Seat indices matching Pagat's examples: N=0, E=1, S=2, W=3 (West is dealer -> North speaks first!)
static constexpr int N = 0, E = 1, S = 2, W = 3;

// Build balanced non-Troel hands (each seat has 1 Ace and >= 2 cards of every suit)
std::array<kw::Mask, 4> balancedHands() {
    std::array<kw::Mask, 4> h{};
    for (int suit = 0; suit < 4; ++suit) {
        h[std::size_t(suit)] |= kw::cardBit(kw::makeCard(suit, kw::kRankA));  // 1 Ace each -> no Troel
        for (int r = 0; r < 12; ++r) {
            const int seat = (r + suit) % 4;
            h[std::size_t(seat)] |= kw::cardBit(kw::makeCard(suit, r));
        }
    }
    return h;
}

bool isLegal(const kw::Deal& d, int act) {
    const auto l = d.legalActions();
    return std::find(l.begin(), l.end(), act) != l.end();
}

void bid(kw::Deal& d, int expected_seat, int act) {
    CHECK(d.phase == kw::Phase::kAuction || d.phase == kw::Phase::kTroelChoice);
    CHECK(d.to_move == expected_seat);
    CHECK(isLegal(d, act));
    d.apply(act);
}

void testPagatExample1() {
    kw::Deal d = kw::Deal::fromHands(balancedHands(), W);
    CHECK(!d.has_troel);
    bid(d, N, kw::actPropose(kw::kDiamonds));
    bid(d, E, kw::actPropose(kw::kClubs));
    bid(d, S, kw::actPropose(kw::kSpades));
    bid(d, W, kw::actPropose(kw::kHearts));
    bid(d, N, kw::actAccept(kw::kHearts));  // N+W at 8H
    CHECK(d.highest_level == 8 && d.highest_suit == kw::kHearts);
    bid(d, E, kw::actAccept(kw::kSpades));  // E+S at 9S (S < H)
    CHECK(d.highest_level == 9 && d.highest_suit == kw::kSpades);
    // Stage 3: S, W skipped; N raises to 9H
    bid(d, N, kw::actAccept(kw::kHearts));
    CHECK(d.highest_level == 9 && d.highest_suit == kw::kHearts);
    bid(d, E, kw::kActPass);                // breaks E+S
    bid(d, S, kw::actSolo(kw::kSpades));    // Solo 6S
    CHECK(d.highest_level == 6 && d.highest_kind == kw::ContractKind::kSolo);
    bid(d, N, kw::actAccept(kw::kHearts));  // 10H
    CHECK(d.highest_level == 10 && d.highest_suit == kw::kHearts);
    bid(d, S, kw::actSolo(kw::kSpades));    // Solo 7S
    CHECK(d.highest_level == 7 && d.highest_suit == kw::kSpades);
    // N would need 11H -> Pass Parole is legal here!
    CHECK(isLegal(d, kw::kActPassParole));
    bid(d, N, kw::kActPass);                // breaks N+W
    bid(d, W, kw::actSolo(kw::kHearts));    // Solo 7H
    CHECK(d.highest_level == 7 && d.highest_suit == kw::kHearts);
    bid(d, S, kw::kActPass);                // auction ends: W plays Solo 7H!
    CHECK(d.phase == kw::Phase::kPlay);
    CHECK(d.contract.kind == kw::ContractKind::kSolo && d.contract.level == 7 && d.contract.suit == kw::kHearts &&
          d.contract.declarer == W);
    CHECK(d.to_move == N);  // dealer's left leads Solo
}

void testPagatExample2() {
    kw::Deal d = kw::Deal::fromHands(balancedHands(), W);
    bid(d, N, kw::actPropose(kw::kSpades));
    bid(d, E, kw::actAccept(kw::kSpades));  // N+E paired at 8S
    bid(d, S, kw::actPropose(kw::kClubs));
    bid(d, W, kw::actPropose(kw::kDiamonds));
    // N, E skipped -> S speaks
    bid(d, S, kw::actPropose(kw::kHearts));
    bid(d, W, kw::actPropose(kw::kDiamonds));  // 2nd time Diamonds
    bid(d, S, kw::actPropose(kw::kClubs));     // 2nd time Clubs
    // W cannot propose Diamonds a 3rd time!
    CHECK(!isLegal(d, kw::actPropose(kw::kDiamonds)));
    bid(d, W, kw::actSolo(kw::kDiamonds));     // Solo 5D
    CHECK(d.highest_level == 5 && d.highest_suit == kw::kDiamonds);
    bid(d, S, kw::actSolo(kw::kClubs));        // Solo 6C (C < D)
    CHECK(d.highest_level == 6 && d.highest_suit == kw::kClubs);
    // Stage 3: W passes, E raises to 10S, S passes
    bid(d, W, kw::kActPass);
    bid(d, E, kw::actAccept(kw::kSpades));
    CHECK(d.highest_level == 10 && d.highest_suit == kw::kSpades);
    bid(d, S, kw::kActPass);
    CHECK(d.phase == kw::Phase::kPlay);
    CHECK(d.contract.kind == kw::ContractKind::kAccept && d.contract.level == 10 && d.contract.suit == kw::kSpades &&
          d.contract.declarer == N && d.contract.partner == E);
}

void testPagatExample3() {
    kw::Deal d = kw::Deal::fromHands(balancedHands(), W);
    bid(d, N, kw::actPropose(kw::kSpades));
    bid(d, E, kw::kActPass);
    bid(d, S, kw::actAccept(kw::kSpades));     // N+S paired at 8S
    // W has no potential partner -> Solo 5D legal on first turn!
    CHECK(!isLegal(d, kw::actPropose(kw::kDiamonds)));
    bid(d, W, kw::actSolo(kw::kDiamonds));
    bid(d, S, kw::actAccept(kw::kSpades));     // 9S
    CHECK(d.highest_level == 9);
    bid(d, W, kw::actSolo(kw::kDiamonds));     // Solo 6D
    CHECK(d.highest_level == 6);
    bid(d, S, kw::kActPass);                   // breaks N+S
    bid(d, N, kw::kActPass);
    CHECK(d.phase == kw::Phase::kPlay);
    CHECK(d.contract.kind == kw::ContractKind::kSolo && d.contract.level == 6 && d.contract.suit == kw::kDiamonds &&
          d.contract.declarer == W);
}

void testPagatExample4Troel3Aces() {
    auto h = balancedHands();
    // Move Spades Ace and Hearts Ace to South (who already has Diamonds Ace -> 3 Aces: S, D, H); East has Clubs Ace!
    h[N] &= ~kw::cardBit(kw::makeCard(kw::kSpades, kw::kRankA));
    h[W] &= ~kw::cardBit(kw::makeCard(kw::kHearts, kw::kRankA));
    h[S] |= kw::cardBit(kw::makeCard(kw::kSpades, kw::kRankA)) | kw::cardBit(kw::makeCard(kw::kHearts, kw::kRankA));
    // Rebalance hand sizes to 13 each by moving two small cards from S to N and W
    const int c1 = kw::makeCard(kw::kClubs, kw::kRank2);
    const int c2 = kw::makeCard(kw::kDiamonds, kw::kRank2);
    // Find two non-Aces in S
    std::vector<int> s_non_ace;
    kw::Mask sm = h[S] & ~kw::kAcesMask;
    while (sm && s_non_ace.size() < 2) {
        s_non_ace.push_back(kw::lowestCard(sm));
        sm &= sm - 1;
    }
    h[S] &= ~(kw::cardBit(s_non_ace[0]) | kw::cardBit(s_non_ace[1]));
    h[N] |= kw::cardBit(s_non_ace[0]);
    h[W] |= kw::cardBit(s_non_ace[1]);
    (void)c1;
    (void)c2;

    // Make East hold the Hearts Ace (instead of Clubs) so switching to Clubs is legal
    kw::Mask swap_e = kw::cardBit(kw::makeCard(kw::kClubs, kw::kRankA));
    kw::Mask swap_s = kw::cardBit(kw::makeCard(kw::kHearts, kw::kRankA));
    h[E] = (h[E] & ~swap_e) | swap_s;
    h[S] = (h[S] & ~swap_s) | swap_e;

    kw::Deal d = kw::Deal::fromHands(h, W);
    CHECK(d.has_troel && !d.troel_royal && d.troel_caller == S && d.troel_partner == E);
    CHECK(d.troel_called_card == kw::makeCard(kw::kHearts, kw::kRankA));
    // Only contracts strictly higher than Troel are legal
    CHECK(!isLegal(d, kw::actPropose(kw::kHearts)));
    CHECK(!isLegal(d, kw::actAbondance(9, kw::kHearts)));
    CHECK(isLegal(d, kw::kActGrandMiserie));
    CHECK(isLegal(d, kw::actAbondance(10, kw::kSpades)));

    bid(d, N, kw::kActPass);
    bid(d, E, kw::kActPass);
    bid(d, S, kw::kActPass);
    bid(d, W, kw::kActPass);
    CHECK(d.phase == kw::Phase::kTroelChoice && d.to_move == E);
    bid(d, E, kw::actTroelSwitch(kw::kClubs));  // 9 Clubs; South must lead Clubs Ace!
    CHECK(d.phase == kw::Phase::kPlay);
    CHECK(d.contract.kind == kw::ContractKind::kTroel && d.contract.level == 9 && d.contract.suit == kw::kClubs);
    CHECK(d.to_move == S);
    const auto lead_legal = d.legalActions();
    CHECK(lead_legal.size() == 1 && lead_legal[0] == kw::makeCard(kw::kClubs, kw::kRankA));
}

void testPagatExample5RoyalTroel() {
    auto h = balancedHands();
    // Give all 4 Aces to East, ensure Hearts K is in West
    for (int s : {N, S, W}) {
        kw::Mask am = h[std::size_t(s)] & kw::kAcesMask;
        while (am) {
            const int a = kw::lowestCard(am);
            am &= am - 1;
            // Find a non-Ace, non-HK card in East to swap
            kw::Mask em = h[E] & ~kw::kAcesMask & ~kw::cardBit(kw::makeCard(kw::kHearts, kw::kRankK));
            const int give = kw::lowestCard(em);
            h[std::size_t(s)] = (h[std::size_t(s)] & ~kw::cardBit(a)) | kw::cardBit(give);
            h[E] = (h[E] & ~kw::cardBit(give)) | kw::cardBit(a);
        }
    }
    const int hk = kw::makeCard(kw::kHearts, kw::kRankK);
    if (!(h[W] & kw::cardBit(hk))) {
        for (int s : {N, E, S}) {
            if (h[std::size_t(s)] & kw::cardBit(hk)) {
                const int give = kw::lowestCard(h[W] & ~kw::kAcesMask);
                h[std::size_t(s)] = (h[std::size_t(s)] & ~kw::cardBit(hk)) | kw::cardBit(give);
                h[W] = (h[W] & ~kw::cardBit(give)) | kw::cardBit(hk);
                break;
            }
        }
    }

    kw::Deal d = kw::Deal::fromHands(h, W);
    CHECK(d.has_troel && d.troel_royal && d.troel_caller == E && d.troel_partner == W && d.troel_called_card == hk);
    bid(d, N, kw::kActPass);
    bid(d, E, kw::actAbondance(10, kw::kSpades));
    bid(d, S, kw::kActOpenMiserie);
    bid(d, W, kw::kActPass);
    // Stage 3: E needs Abondance 12S or Solo Slam S to beat Open Misere
    CHECK(!isLegal(d, kw::actAbondance(11, kw::kSpades)));
    CHECK(isLegal(d, kw::actAbondance(12, kw::kSpades)));
    bid(d, E, kw::kActPass);
    CHECK(d.phase == kw::Phase::kPlay);
    CHECK(d.contract.kind == kw::ContractKind::kOpenMiserie && d.contract.multi_mask == (1u << S));
    CHECK(d.to_move == N);
}

void testPagatExample6() {
    kw::Deal d = kw::Deal::fromHands(balancedHands(), W);
    bid(d, N, kw::actPropose(kw::kDiamonds));
    bid(d, E, kw::actPropose(kw::kClubs));
    bid(d, S, kw::actPropose(kw::kHearts));
    bid(d, W, kw::actAccept(kw::kHearts));   // S+W at 8H
    bid(d, N, kw::actPropose(kw::kSpades));  // N's D expired!
    bid(d, E, kw::actPropose(kw::kDiamonds));// legal now that N's D expired!
    bid(d, N, kw::actAccept(kw::kDiamonds)); // N+E at 9D
    CHECK(d.highest_level == 9 && d.highest_suit == kw::kDiamonds);
    bid(d, W, kw::actAccept(kw::kHearts));   // 9H
    CHECK(d.highest_level == 9 && d.highest_suit == kw::kHearts);
    bid(d, N, kw::actAccept(kw::kDiamonds)); // 10D
    CHECK(d.highest_level == 10 && d.highest_suit == kw::kDiamonds);
    bid(d, W, kw::kActPass);                 // breaks S+W
    bid(d, S, kw::kActPass);
    CHECK(d.phase == kw::Phase::kPlay);
    CHECK(d.contract.kind == kw::ContractKind::kAccept && d.contract.level == 10 && d.contract.suit == kw::kDiamonds &&
          d.contract.declarer == E && d.contract.partner == N);
}

void testPagatExample7PassParole() {
    kw::Deal d = kw::Deal::fromHands(balancedHands(), W);
    bid(d, N, kw::actPropose(kw::kClubs));
    bid(d, E, kw::actPropose(kw::kHearts));
    bid(d, S, kw::actAccept(kw::kClubs));    // N+S at 8C
    bid(d, W, kw::actAccept(kw::kHearts));   // E+W at 8H (H > C)
    CHECK(d.highest_level == 8 && d.highest_suit == kw::kHearts);
    bid(d, S, kw::actAccept(kw::kClubs));    // 9C
    bid(d, W, kw::actAccept(kw::kHearts));   // 9H
    bid(d, S, kw::actAccept(kw::kClubs));    // 10C
    bid(d, W, kw::actAccept(kw::kHearts));   // 10H
    // S now needs 11C -> Pass Parole is legal!
    CHECK(isLegal(d, kw::kActPassParole));
    bid(d, S, kw::kActPassParole);
    // N (original proposer) must now bid 11C or Pass (cannot Pass Parole back!)
    CHECK(d.to_move == N && isLegal(d, kw::actAccept(kw::kClubs)) && !isLegal(d, kw::kActPassParole));
    bid(d, N, kw::kActPass);                 // breaks N+S -> S can now bid Solo 7C!
    bid(d, S, kw::actSolo(kw::kClubs));      // Solo 7C beats 10H!
    CHECK(d.highest_level == 7 && d.highest_suit == kw::kClubs);
    bid(d, W, kw::kActPass);                 // breaks E+W
    bid(d, E, kw::kActPass);
    CHECK(d.phase == kw::Phase::kPlay);
    CHECK(d.contract.kind == kw::ContractKind::kSolo && d.contract.level == 7 && d.contract.suit == kw::kClubs &&
          d.contract.declarer == S);
}

void testPagatExample8WaitAndMultiMiserie() {
    kw::Deal d = kw::Deal::fromHands(balancedHands(), W);
    bid(d, N, kw::kActWait);
    bid(d, E, kw::kActSmallMiserie);
    bid(d, S, kw::actPropose(kw::kSpades));  // bold 12S proposal
    bid(d, W, kw::actPropose(kw::kClubs));   // bold 12C proposal
    // N (Wait): may ONLY accept 12S / 12C or Pass; CANNOT join Small Misere or propose!
    CHECK(d.to_move == N);
    CHECK(isLegal(d, kw::actAccept(kw::kSpades)) && isLegal(d, kw::actAccept(kw::kClubs)));
    CHECK(!isLegal(d, kw::kActSmallMiserie) && !isLegal(d, kw::actPropose(kw::kHearts)));
    bid(d, N, kw::kActPass);
    bid(d, S, kw::kActSmallMiserie);         // joins E in Small Misere!
    bid(d, W, kw::kActPass);
    // Both E and S play Small Misere -> enters Discard phase!
    CHECK(d.phase == kw::Phase::kDiscard);
    CHECK(d.contract.kind == kw::ContractKind::kSmallMiserie);
    CHECK(d.contract.multi_mask == ((1u << E) | (1u << S)));
}

void testPassOut() {
    kw::Deal d = kw::Deal::fromHands(balancedHands(), W);
    bid(d, N, kw::kActPass);
    bid(d, E, kw::kActPass);
    bid(d, S, kw::kActPass);
    bid(d, W, kw::kActPass);
    CHECK(d.finished() && d.contract.kind == kw::ContractKind::kNone);
    CHECK(d.scores == (std::array<int, 4>{0, 0, 0, 0}));
}

}  // namespace

int main() {
    testPagatExample1();
    testPagatExample2();
    testPagatExample3();
    testPagatExample4Troel3Aces();
    testPagatExample5RoyalTroel();
    testPagatExample6();
    testPagatExample7PassParole();
    testPagatExample8WaitAndMultiMiserie();
    testPassOut();
    if (failures) {
        std::fprintf(stderr, "%d check(s) failed\n", failures);
        return 1;
    }
    std::printf("kw test_auction: all 8 Pagat examples + invariants passed\n");
    return 0;
}
