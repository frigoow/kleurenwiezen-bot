"""Kleurenwiezen neural models built on cardbot.models.

QGRUWithAux adds a training-only 52 x n_belief_seats card-ownership auxiliary head on the
shared GRU trunk (proven on Bulgarian Belot to sharpen hidden-card inference at zero runtime
cost); export_bin() inherits QGRU.export_bin() and omits the training-only head.
"""

from __future__ import annotations

import torch
import torch.nn as nn

from cardbot.models import BeliefNet, BidNet, FastPolicy, QGRU


class QGRUWithAux(QGRU):
    def __init__(
        self,
        state_dim: int,
        ply_dim: int,
        action_dim: int,
        n_belief_seats: int = 3,
        state_hidden: int = 384,
        gru_hidden: int = 192,
        act_hidden: int = 128,
        adv_hidden: int = 256,
    ):
        super().__init__(state_dim, ply_dim, action_dim, state_hidden, gru_hidden, act_hidden, adv_hidden)
        self.n_belief_seats = n_belief_seats
        self.aux_owner = nn.Linear(state_hidden + gru_hidden, 52 * n_belief_seats)

    def forward_with_aux(self, state, actions, history, n_plies, valid_mask=None):
        h = self.trunk(state, history, n_plies)
        q = self.q_head(h, actions, valid_mask)
        aux = self.aux_owner(h).view(-1, 52, self.n_belief_seats)
        return q, aux


__all__ = ["QGRU", "QGRUWithAux", "BeliefNet", "FastPolicy", "BidNet"]
