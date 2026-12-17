"""Vectorized S3 (plain-suit) and S4 (all-suit) permutation augmentation matching cpp/kw/encoder.h.

PlayFeatures layout (cpp/kw/encoder.h):
  state  [B, 738]: [0..624) = 12 x 52-card blocks; [624..676) = 13 x 4-suit blocks; [676..738) = invariant scalars
  history[B, T, 66]: [0..52) = 1 x 52-card block; [52..66) = invariant
  actions[B, K, 64]: [0..52) = 1 x 52-card block; [52..56) = 1 x 4-suit block; [56..64) = invariant
  belief_targets  [B, 52]: indexed by canonical card
  belief_marginals[B, 52, S]: indexed by canonical card
  legal_slots     [B, K]: canonical card id in [0..51] (or -1 for padding)
"""

from __future__ import annotations

import itertools
import torch

N_CARD_BLOCKS = 12
N_SUIT_BLOCKS = 13
SUIT_OFFSET = N_CARD_BLOCKS * 52  # 624
SCALAR_OFFSET = SUIT_OFFSET + N_SUIT_BLOCKS * 4  # 676

S3_SUIT_PERMS: list[tuple[int, int, int, int]] = [(0, *p) for p in itertools.permutations((1, 2, 3))]
S4_SUIT_PERMS: list[tuple[int, int, int, int]] = list(itertools.permutations((0, 1, 2, 3)))


def _card_gather_idx(suit_perm: tuple[int, int, int, int], device: torch.device) -> torch.Tensor:
    """For dst canonical suit s', read from src suit suit_perm[s'] (gather index on dim=-1 of length 52)."""
    idx = []
    for src_s in suit_perm:
        base = src_s * 13
        idx.extend(range(base, base + 13))
    return torch.tensor(idx, dtype=torch.long, device=device)


def _inv_card_map(suit_perm: tuple[int, int, int, int], device: torch.device) -> torch.Tensor:
    """Maps old canonical card id -> new canonical card id under gather `new[dst] = old[gather[dst]]`."""
    inv_suit = [0, 0, 0, 0]
    for dst_s, src_s in enumerate(suit_perm):
        inv_suit[src_s] = dst_s
    lut = [inv_suit[c // 13] * 13 + (c % 13) for c in range(52)]
    return torch.tensor(lut, dtype=torch.long, device=device)


def permute_state(state: torch.Tensor, suit_perm: tuple[int, int, int, int]) -> torch.Tensor:
    dev = state.device
    c_idx = _card_gather_idx(suit_perm, dev)
    s_idx = torch.tensor(suit_perm, dtype=torch.long, device=dev)
    out = state.clone()
    cards = state[:, :SUIT_OFFSET].reshape(-1, N_CARD_BLOCKS, 52)
    out[:, :SUIT_OFFSET] = cards.index_select(2, c_idx).reshape(-1, SUIT_OFFSET)
    suits = state[:, SUIT_OFFSET:SCALAR_OFFSET].reshape(-1, N_SUIT_BLOCKS, 4)
    out[:, SUIT_OFFSET:SCALAR_OFFSET] = suits.index_select(2, s_idx).reshape(-1, N_SUIT_BLOCKS * 4)
    return out


def permute_batch(batch: dict[str, torch.Tensor], suit_perm: tuple[int, int, int, int]) -> dict[str, torch.Tensor]:
    if suit_perm == (0, 1, 2, 3):
        return batch
    dev = batch["state"].device
    c_idx = _card_gather_idx(suit_perm, dev)
    s_idx = torch.tensor(suit_perm, dtype=torch.long, device=dev)
    out = dict(batch)

    out["state"] = permute_state(batch["state"], suit_perm)

    if "history" in batch:
        h = batch["history"].clone()
        h[:, :, :52] = batch["history"][:, :, :52].index_select(2, c_idx)
        out["history"] = h

    if "actions" in batch:
        a = batch["actions"].clone()
        a[:, :, :52] = batch["actions"][:, :, :52].index_select(2, c_idx)
        a[:, :, 52:56] = batch["actions"][:, :, 52:56].index_select(2, s_idx)
        out["actions"] = a

    if "belief_targets" in batch:
        out["belief_targets"] = batch["belief_targets"].index_select(1, c_idx)

    if "belief_marginals" in batch:
        out["belief_marginals"] = batch["belief_marginals"].index_select(1, c_idx)

    if "legal_slots" in batch:
        lut = _inv_card_map(suit_perm, dev)
        slots = batch["legal_slots"]
        valid = slots >= 0
        mapped = lut[slots.clamp(min=0, max=51)]
        out["legal_slots"] = torch.where(valid, mapped, slots)

    return out


def random_suit_augment(batch: dict[str, torch.Tensor], mode: str = "s3") -> dict[str, torch.Tensor]:
    """Applies a random S3 (plain suits, keeping trump=0 fixed) or S4 permutation to a minibatch."""
    if mode == "none":
        return batch
    perms = S3_SUIT_PERMS if mode == "s3" else S4_SUIT_PERMS
    idx = int(torch.randint(0, len(perms), (1,)).item())
    return permute_batch(batch, perms[idx])
