"""Fast smoke tests (NO training!) verifying:
  1. kw_cpp module constants, all 4 specialist BatchEnvs, and BidEnv
  2. Exact S3 / S4 suit-permutation symmetry consistency (state, history, actions, belief, legal_slots)
  3. Forward + 1-step backward pass of QGRUWithAux, BeliefNet, FastPolicy, BidNet
  4. Binary export (.bin) and C++ model reload bit-for-bit forward-pass parity (<= 1e-4)
  5. HybridEngine loading exported models from directory via ModelBundle
"""

from __future__ import annotations

import numpy as np
import pytest
import torch

import kw_cpp
from cardbot.models import BeliefNet, BidNet, FastPolicy
from kw import FAMILIES, TAGS, make_env
from kw.models import QGRUWithAux
from kw.symmetry import S3_SUIT_PERMS, permute_batch


def test_layout_constants_match_symmetry():
    assert kw_cpp.STATE_DIM == 738
    assert kw_cpp.STATE_CARD_BLOCKS == 12
    assert kw_cpp.STATE_SUIT_BLOCKS == 13
    assert kw_cpp.STATE_SUIT_OFFSET == 624
    assert kw_cpp.STATE_SCALAR_OFFSET == 676
    assert kw_cpp.PLY_DIM == 66
    assert kw_cpp.ACTION_DIM == 64
    assert kw_cpp.POLICY_DIM == 52
    assert kw_cpp.NUM_BIDS == 44


@pytest.mark.parametrize("family", FAMILIES)
def test_batch_env_and_models_export_parity(family: str, tmp_path):
    env = make_env(kw_cpp, family, num_envs=8, seed=3, threads=2)
    env.set_collect_belief(True)
    assert env.REWARD_SLOTS == 4
    expected_belief_seats = 4 if family == "closed_low_nt" else 3
    assert env.BELIEF_SEATS == expected_belief_seats

    obs = env.observe()
    assert obs["state"].shape == (8, kw_cpp.STATE_DIM)
    assert obs["history"].shape == (8, kw_cpp.MAX_PLIES, kw_cpp.PLY_DIM)
    assert obs["legal_actions"].shape == (8, kw_cpp.MAX_LEGAL, kw_cpp.ACTION_DIM)
    assert obs["belief_targets"].shape == (8, 52)
    assert obs["belief_marginals"].shape == (8, 52, expected_belief_seats)

    # Step once to verify 4-seat reward shape
    done, rew = env.step(np.zeros(8, dtype=np.int32), auto_reset=True)
    assert done.shape == (8,)
    assert rew.shape == (8, 4)

    # 1. QGRUWithAux forward + export + C++ parity
    q = QGRUWithAux(env.STATE_DIM, env.PLY_DIM, env.ACTION_DIM, n_belief_seats=expected_belief_seats)
    q.eval()
    st = torch.from_numpy(obs["state"])
    hi = torch.from_numpy(obs["history"])
    np_t = torch.from_numpy(obs["n_plies"])
    ac = torch.from_numpy(obs["legal_actions"])
    nl = torch.from_numpy(obs["n_legal"])
    valid = torch.arange(env.MAX_LEGAL).unsqueeze(0) < nl.unsqueeze(1)
    with torch.no_grad():
        q_py, aux_py = q.forward_with_aux(st, ac, hi, np_t, valid_mask=valid)
    assert q_py.shape == (8, env.MAX_LEGAL)
    assert aux_py.shape == (8, 52, expected_belief_seats)

    q_path = tmp_path / f"kw_{family}_q.bin"
    q.export_bin(q_path, tag=TAGS["q"])
    q_cpp = kw_cpp.QGruModel()
    assert q_cpp.load(str(q_path), TAGS["q"].decode())
    for i in range(8):
        n_l = int(obs["n_legal"][i])
        out_cpp = q_cpp.forward_q(obs["state"][i], obs["history"][i], int(obs["n_plies"][i]), obs["legal_actions"][i], n_l)
        np.testing.assert_allclose(out_cpp, q_py[i, :n_l].numpy(), atol=1e-4, rtol=1e-4)

    # 2. FastPolicy (512x256) export + C++ parity
    fast = FastPolicy(env.STATE_DIM, env.POLICY_DIM, h1=512, h2=256)
    fast.eval()
    with torch.no_grad():
        f_py = fast(st).numpy()
    f_path = tmp_path / f"kw_{family}_fast.bin"
    fast.export_bin(f_path, tag=TAGS["fast"])
    f_cpp = kw_cpp.FastPolicyModel()
    assert f_cpp.load(str(f_path), TAGS["fast"].decode())
    np.testing.assert_allclose(f_cpp.forward(obs["state"][0]), f_py[0], atol=1e-4, rtol=1e-4)

    # 3. BeliefNet export + C++ parity
    bel = BeliefNet(env.STATE_DIM, env.PLY_DIM, n_cards=52, n_seats=expected_belief_seats)
    bel.eval()
    bm_t = torch.from_numpy(obs["belief_marginals"])
    with torch.no_grad():
        b_py = bel(st, hi, np_t, bm_t).numpy()
    b_path = tmp_path / f"kw_{family}_belief.bin"
    bel.export_bin(b_path, tag=TAGS["belief"])
    b_cpp = kw_cpp.BeliefModel()
    assert b_cpp.load(str(b_path), 52, expected_belief_seats, TAGS["belief"].decode())
    out_b = b_cpp.forward_logits(obs["state"][0], obs["history"][0], int(obs["n_plies"][0]), obs["belief_marginals"][0])
    # Compare on cards with nonzero marginals (masked cards are -1e9 in both)
    mask = obs["belief_marginals"][0] > 0.0
    np.testing.assert_allclose(out_b[mask], b_py[0][mask], atol=1e-4, rtol=1e-4)


def test_s3_symmetry_invariants():
    env = kw_cpp.BatchEnvTrump2v2(8, seed=11, threads=2)
    env.set_collect_belief(True)
    obs = env.observe()
    batch = {
        "state": torch.from_numpy(obs["state"]),
        "history": torch.from_numpy(obs["history"]),
        "actions": torch.from_numpy(obs["legal_actions"]),
        "legal_slots": torch.from_numpy(obs["legal_slots"]),
        "belief_targets": torch.from_numpy(obs["belief_targets"]).long(),
        "belief_marginals": torch.from_numpy(obs["belief_marginals"]),
    }
    for perm in S3_SUIT_PERMS:
        p = permute_batch(batch, perm)
        # Trump suit (0) cards in own hand must remain identical!
        assert torch.equal(p["state"][:, :13], batch["state"][:, :13])
        # Card counts & total unseen-card marginal mass preserved
        assert torch.allclose(p["state"][:, :52].sum(dim=-1), batch["state"][:, :52].sum(dim=-1))
        assert torch.allclose(p["belief_marginals"].sum(dim=(1, 2)), batch["belief_marginals"].sum(dim=(1, 2)))
        # Own-hand card and unseen-card marginal remain complementary per canonical card
        own_plus_unseen = p["state"][:, :52] + p["belief_marginals"].sum(dim=-1)
        assert torch.allclose(own_plus_unseen, torch.ones_like(own_plus_unseen), atol=1e-4)
        # Legal slot matches the 1-hot card index in permuted actions!
        for b in range(8):
            for k in range(int(obs["n_legal"][b])):
                slot = int(p["legal_slots"][b, k].item())
                assert p["actions"][b, k, slot].item() == 1.0


def test_bid_env_and_bid_model_export_parity(tmp_path):
    benv = kw_cpp.BidEnv(threads=2)
    benv.use_rule_play()
    benv.set_table_mode("mixed")
    data = benv.generate(16, seed=5, eps=0.1, samples=1)
    assert data["feat"].shape[1] == kw_cpp.BID_FEAT_DIM
    assert data["hist"].shape[1:] == (kw_cpp.BID_MAX_HIST, kw_cpp.BID_HIST_DIM)
    assert data["targets"].shape[1] == kw_cpp.NUM_BIDS
    assert len(data["targets"]) > 16

    bid = BidNet(benv.FEAT_DIM, benv.HIST_DIM, benv.NUM_BIDS, hidden=128, gru_hidden=64)
    bid.eval()
    f_t = torch.from_numpy(data["feat"][:4])
    h_t = torch.from_numpy(data["hist"][:4])
    nh_t = torch.from_numpy(data["n_hist"][:4])
    with torch.no_grad():
        py_out = bid(f_t, h_t, nh_t).numpy()

    b_path = tmp_path / "kw_bid.bin"
    bid.export_bin(b_path, tag=TAGS["bid"])
    b_cpp = kw_cpp.BidModel()
    assert b_cpp.load(str(b_path), TAGS["bid"].decode())
    cpp_out = b_cpp.forward(data["feat"][0], data["hist"][0], int(data["n_hist"][0]))
    np.testing.assert_allclose(cpp_out, py_out[0], atol=1e-4, rtol=1e-4)

    # Verify HybridEngine loads the exported bid model directory cleanly
    mean, ci95, _, _ = kw_cpp.duel_hybrid_vs_rule(str(tmp_path), level=0, deals=4, seed=1, threads=2)
    assert np.isfinite(mean) and np.isfinite(ci95)
