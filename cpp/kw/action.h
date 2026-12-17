#pragma once
// Unified integer action space for Kleurenwiezen (cards, discards, bids, and Troel trump choice).
//
//   0..51 : card id (play card during Play phase, or face-down discard during Small Misere Discard phase)
//  52..95 : 44 auction / Troel-choice actions (bid slot = action - kBidActionBase in [0, kNumBidActions))

#include "kw/card.h"

#include <string>

namespace kw {

static constexpr int kBidActionBase = 52;

static constexpr int kActPass = 52;
static constexpr int kActWait = 53;
static constexpr int kActProposeBase = 54;    // 54..57 : propose suit 0..3
static constexpr int kActAcceptBase = 58;     // 58..61 : accept / raise partnership in suit 0..3
static constexpr int kActPassParole = 62;     // 62     : pass parole to original proposer (level >= 11)
static constexpr int kActSoloBase = 63;       // 63..66 : bid / raise Solo in suit 0..3
static constexpr int kActSmallMiserie = 67;
static constexpr int kActPiccolo = 68;
static constexpr int kActGrandMiserie = 69;
static constexpr int kActOpenMiserie = 70;
static constexpr int kActAbondanceBase = 71;  // 71..86 : (level - 9) * 4 + suit, level in 9..12
static constexpr int kActSoloSlamBase = 87;   // 87..90 : Solo Slam in suit 0..3
static constexpr int kActTroelKeep = 91;      // 91     : Troel partner keeps default trump (8 tricks)
static constexpr int kActTroelSwitchBase = 92;// 92..95 : Troel partner switches trump to suit 0..3 (9 tricks)

static constexpr int kNumActions = 96;
static constexpr int kNumBidActions = kNumActions - kBidActionBase;  // 44

constexpr int actPropose(int suit) { return kActProposeBase + suit; }
constexpr int actAccept(int suit) { return kActAcceptBase + suit; }
constexpr int actSolo(int suit) { return kActSoloBase + suit; }
constexpr int actAbondance(int level, int suit) { return kActAbondanceBase + (level - 9) * kSuits + suit; }
constexpr int actSoloSlam(int suit) { return kActSoloSlamBase + suit; }
constexpr int actTroelSwitch(int suit) { return kActTroelSwitchBase + suit; }

constexpr bool isCardAction(int a) { return a >= 0 && a < kCards; }
constexpr bool isBidAction(int a) { return a >= kBidActionBase && a < kNumActions; }
constexpr int bidSlotOf(int a) { return a - kBidActionBase; }

inline std::string actionName(int a) {
    if (isCardAction(a)) return cardName(a);
    if (a == kActPass) return "Pass";
    if (a == kActWait) return "Wait";
    if (a >= kActProposeBase && a < kActProposeBase + kSuits)
        return std::string("Propose ") + suitName(a - kActProposeBase);
    if (a >= kActAcceptBase && a < kActAcceptBase + kSuits)
        return std::string("Accept ") + suitName(a - kActAcceptBase);
    if (a == kActPassParole) return "PassParole";
    if (a >= kActSoloBase && a < kActSoloBase + kSuits) return std::string("Solo ") + suitName(a - kActSoloBase);
    if (a == kActSmallMiserie) return "SmallMiserie";
    if (a == kActPiccolo) return "Piccolo";
    if (a == kActGrandMiserie) return "GrandMiserie";
    if (a == kActOpenMiserie) return "OpenMiserie";
    if (a >= kActAbondanceBase && a < kActAbondanceBase + 16) {
        const int d = a - kActAbondanceBase;
        return "Abondance " + std::to_string(9 + d / kSuits) + suitName(d % kSuits);
    }
    if (a >= kActSoloSlamBase && a < kActSoloSlamBase + kSuits)
        return std::string("SoloSlam ") + suitName(a - kActSoloSlamBase);
    if (a == kActTroelKeep) return "TroelKeep";
    if (a >= kActTroelSwitchBase && a < kActTroelSwitchBase + kSuits)
        return std::string("TroelSwitch ") + suitName(a - kActTroelSwitchBase);
    return "?";
}

}  // namespace kw
