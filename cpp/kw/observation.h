#pragma once
// Observer-visible information for Kleurenwiezen, used by the world sampler and encoders.
//
// Captures every hard public constraint:
//   - Observer's own hand (and own face-down discard in Small Misere)
//   - Exposed hands in Open Misere after trick 1
//   - Played cards & inferred suit voids
//   - Troel public facts:
//       * 3-Ace Troel: caller holds 3 Aces, partner holds 1 Ace (before Troel plays, 4th Ace suit is hidden;
//         once default trump is chosen or 4th Ace is led, all 4 Aces are pinned; if partner switches trump,
//         the chosen trump Ace is pinned to caller and the 4th Ace is one of the other 3 Aces!)
//       * Royal Troel (4 Aces): caller holds all 4 Aces, partner holds troel_called_card!
//   - Small Misere: 3 unseen face-down discards (handled by KwSampler's exact 4-bucket DP)

#include "kw/deal.h"

#include <array>
#include <cstdint>

namespace kw {

struct Observation {
    int observer = 0;
    Config cfg = Config::pagat();
    int dealer = 0;
    Phase phase = Phase::kAuction;
    int to_move = 0;

    // Known cards
    Mask own_hand = 0;
    int own_discard = kNoCard;  // observer's own Small Misere discard (if discarded)
    std::array<bool, kPlayers> hand_visible{};
    std::array<Mask, kPlayers> visible_hands{};
    std::array<int, kPlayers> hand_size{};
    std::array<bool, kPlayers> has_discarded{};

    // Public Troel facts
    bool has_troel = false;
    bool troel_royal = false;
    int troel_caller = -1;
    int troel_partner = -1;
    int troel_called_card = kNoCard;  // public in Royal Troel, or in 3-Ace Troel once default trump is kept

    // Public play & auction record
    Contract contract{};
    bool open_miserie_visible = false;
    std::array<Mask, kPlayers> played_by{};
    Mask played_all = 0;
    std::array<std::uint8_t, kPlayers> void_mask{};
    int trick_idx = 0;
    int trick_leader = 0;
    int trick_len = 0;
    std::array<int, kPlayers> trick_cards{kNoCard, kNoCard, kNoCard, kNoCard};
    std::array<int, kPlayers> trick_seats{-1, -1, -1, -1};
    std::array<int, kPlayers> tricks_won{0, 0, 0, 0};
    std::vector<BidEvent> bid_history;
    std::vector<PlayEvent> play_history;

    static Observation fromDeal(const Deal& d, int obs_seat) {
        Observation o;
        o.observer = obs_seat;
        o.cfg = d.cfg;
        o.dealer = d.dealer;
        o.phase = d.phase;
        o.to_move = d.to_move;
        o.own_hand = d.hands[std::size_t(obs_seat)];
        o.own_discard = d.discards[std::size_t(obs_seat)];
        o.has_troel = d.has_troel;
        o.troel_royal = d.troel_royal;
        o.troel_caller = d.troel_caller;
        o.troel_partner = d.troel_partner;
        // Called card is public in Royal Troel immediately, or in 3-Ace Troel once TroelKeep reveals the 4th Ace suit,
        // OR if observer IS the Troel caller or partner (they know which Ace is the 4th Ace from their own hand!).
        if (d.has_troel) {
            const bool revealed = d.troel_royal ||
                                  (d.contract.kind == ContractKind::kTroel && !d.contract.troel_switched &&
                                   d.phase != Phase::kAuction && d.phase != Phase::kTroelChoice) ||
                                  obs_seat == d.troel_caller || obs_seat == d.troel_partner;
            o.troel_called_card = revealed ? d.troel_called_card : kNoCard;
        }

        o.contract = d.contract;
        o.open_miserie_visible = d.open_miserie_visible;
        for (int s = 0; s < kPlayers; ++s) {
            o.hand_size[std::size_t(s)] = popcount(d.hands[std::size_t(s)]);
            o.has_discarded[std::size_t(s)] = (d.discards[std::size_t(s)] != kNoCard);
            const bool vis =
                (s == obs_seat) ||
                (d.open_miserie_visible && d.contract.kind == ContractKind::kOpenMiserie &&
                 ((d.contract.multi_mask >> s) & 1));
            o.hand_visible[std::size_t(s)] = vis;
            o.visible_hands[std::size_t(s)] = vis ? d.hands[std::size_t(s)] : 0;
        }

        for (const auto& ev : d.play_history) {
            o.played_by[std::size_t(ev.seat)] |= cardBit(ev.card);
            o.played_all |= cardBit(ev.card);
        }
        o.void_mask = d.void_mask;
        o.trick_idx = d.trick_idx;
        o.trick_leader = d.trick_leader;
        o.trick_len = d.trick_len;
        o.trick_cards = d.trick_cards;
        o.trick_seats = d.trick_seats;
        o.tricks_won = d.tricks_won;
        o.bid_history = d.bid_history;
        o.play_history = d.play_history;
        return o;
    }
};

}  // namespace kw
