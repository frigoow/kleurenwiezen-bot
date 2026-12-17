"""Specialist DMC + joint BeliefNet trainer for Kleurenwiezen card play.

Usage (once kw_cpp is built):
  python -m kw.train_dmc --family trump2v2 --episodes 5000000 --out-dir checkpoints/
"""

from __future__ import annotations

import argparse
from pathlib import Path

import torch
import torch.nn.functional as F

from cardbot.models import BeliefNet
from cardbot.train import dmc
from kw import FAMILIES, TAGS, make_env
from kw.models import QGRUWithAux
from kw.symmetry import random_suit_augment


class KwDMCTrainer(dmc.DMCTrainer):
    def __init__(
        self,
        env,
        model: QGRUWithAux,
        belief_net: BeliefNet | None,
        cfg: dmc.DMCConfig,
        *,
        family: str,
        sym_mode: str = "s3",
        aux_weight: float = 0.05,
        belief_lr: float = 5e-4,
        out_dir: Path | None = None,
        save_every_rounds: int = 200,
    ):
        super().__init__(env, model, cfg)
        self.family = family
        self.sym_mode = sym_mode
        self.aux_weight = aux_weight
        self.belief_net = belief_net.to(self.device) if belief_net is not None else None
        self.belief_opt = (
            torch.optim.AdamW(self.belief_net.parameters(), lr=belief_lr, weight_decay=1e-4)
            if self.belief_net is not None
            else None
        )
        self.out_dir = out_dir
        self.save_every_rounds = save_every_rounds

    def env_flags(self) -> None:
        self.env.set_collect_belief(self.belief_net is not None or self.aux_weight > 0.0)

    def augment(self, batch: dict) -> dict:
        return random_suit_augment(batch, self.sym_mode)

    def loss(self, batch: dict) -> tuple[torch.Tensor, dict]:
        valid = self.idx_range < batch["n_legal"].unsqueeze(1)
        with dmc.autocast(self.device, self.amp):
            q_all, aux_logits = self.model.forward_with_aux(
                batch["state"], batch["actions"], batch["history"], batch["n_plies"], valid_mask=valid
            )
        q_taken = q_all.float().gather(1, batch["chosen"].unsqueeze(1)).squeeze(1)
        q_mse = F.mse_loss(q_taken, batch["ret"])
        parts = {"q_mse": q_mse}
        total = q_mse
        if self.aux_weight > 0.0 and "belief_targets" in batch:
            tgt = batch["belief_targets"].long()
            aux_ce = F.cross_entropy(
                aux_logits.float().reshape(-1, self.model.n_belief_seats), tgt.reshape(-1), ignore_index=-1
            )
            if torch.isfinite(aux_ce):
                total = total + self.aux_weight * aux_ce
                parts["aux_ce"] = aux_ce
        return total, parts

    def after_round(self, new: dict) -> None:
        if self.belief_net is None or self.belief_opt is None or "belief_targets" not in new:
            return
        self.belief_net.train()
        schedule = self.minibatches(new)
        if not schedule:
            return
        order = self.rng.permutation(len(schedule))
        for oi in order[: min(len(order), 8)]:
            h_len, idx = schedule[int(oi)]
            b = {
                "state": new["state"][idx],
                "history": new["history"][idx, :h_len, :],
                "n_plies": new["n_plies"][idx],
                "belief_targets": new["belief_targets"][idx],
                "belief_marginals": new["belief_marginals"][idx],
            }
            b = random_suit_augment(b, self.sym_mode)
            tgt = b["belief_targets"].long()
            if (tgt >= 0).sum().item() == 0:
                continue
            with dmc.autocast(self.device, self.amp):
                logits = self.belief_net(b["state"], b["history"], b["n_plies"], b["belief_marginals"])
            ce = F.cross_entropy(logits.reshape(-1, self.belief_net.n_seats), tgt.reshape(-1), ignore_index=-1)
            self.belief_opt.zero_grad(set_to_none=True)
            ce.backward()
            torch.nn.utils.clip_grad_norm_(self.belief_net.parameters(), 2.0)
            self.belief_opt.step()

    def export_all(self) -> None:
        if self.out_dir is None:
            return
        self.out_dir.mkdir(parents=True, exist_ok=True)
        q_bin = self.out_dir / f"kw_{self.family}_q.bin"
        self.model.export_bin(q_bin, tag=TAGS["q"])
        torch.save(self.model.state_dict(), self.out_dir / f"kw_{self.family}_q.pt")
        if self.belief_net is not None:
            b_bin = self.out_dir / f"kw_{self.family}_belief.bin"
            self.belief_net.export_bin(b_bin, tag=TAGS["belief"])
            torch.save(self.belief_net.state_dict(), self.out_dir / f"kw_{self.family}_belief.pt")

    def on_round_end(self) -> None:
        if self.out_dir is not None and (
            self.round_idx % self.save_every_rounds == 0 or self.episodes_done >= self.cfg.episodes
        ):
            self.export_all()


def main() -> None:
    import kw_cpp

    ap = argparse.ArgumentParser(description="Train Kleurenwiezen specialist QGRU + BeliefNet via DMC")
    ap.add_argument("--family", choices=FAMILIES, required=True)
    ap.add_argument("--episodes", type=int, default=5_000_000)
    ap.add_argument("--num-envs", type=int, default=2048)
    ap.add_argument("--threads", type=int, default=8)
    ap.add_argument("--lr", type=float, default=5e-4)
    ap.add_argument("--sym", choices=("s3", "s4", "none"), default=None)
    ap.add_argument("--aux-weight", type=float, default=0.05)
    ap.add_argument("--bid-model", type=str, default=None, help="Path to kw_bid.bin for Step-6 refit")
    ap.add_argument("--resume-q", type=str, default=None)
    ap.add_argument("--resume-belief", type=str, default=None)
    ap.add_argument("--out-dir", type=str, default="checkpoints")
    ap.add_argument("--seed", type=int, default=1)
    args = ap.parse_args()

    sym = args.sym if args.sym is not None else ("s3" if args.family in ("trump2v2", "trump1v3") else "none")
    env = make_env(kw_cpp, args.family, args.num_envs, seed=args.seed, threads=args.threads)
    if args.bid_model:
        env.use_bid_model(args.bid_model, TAGS["bid"].decode())

    q = QGRUWithAux(env.STATE_DIM, env.PLY_DIM, env.ACTION_DIM, n_belief_seats=env.BELIEF_SEATS)
    if args.resume_q:
        q.load_state_dict(torch.load(args.resume_q, map_location="cpu"))
    belief = BeliefNet(env.STATE_DIM, env.PLY_DIM, n_cards=env.BELIEF_CARDS, n_seats=env.BELIEF_SEATS)
    if args.resume_belief:
        belief.load_state_dict(torch.load(args.resume_belief, map_location="cpu"))

    cfg = dmc.DMCConfig(
        episodes=args.episodes,
        lr=args.lr,
        ply_bucket=13,
        n_buckets=4,
        extra_keys=("belief_targets", "belief_marginals"),
        ring_keys=("belief_targets",),
        seed=args.seed,
    )
    trainer = KwDMCTrainer(
        env, q, belief, cfg, family=args.family, sym_mode=sym, aux_weight=args.aux_weight, out_dir=Path(args.out_dir)
    )
    trainer.run()
    trainer.export_all()


if __name__ == "__main__":
    main()
