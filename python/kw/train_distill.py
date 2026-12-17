"""Distill a specialist Kleurenwiezen QGRU into a compact 512x256 FastPolicy for C++ CRN rollouts.

Usage:
  python -m kw.train_distill --family trump2v2 --q-ckpt checkpoints/kw_trump2v2_q.pt --out checkpoints/kw_trump2v2_fast.bin
"""

from __future__ import annotations

import argparse
from pathlib import Path

import torch

from cardbot.models import FastPolicy
from cardbot.train import distill
from kw import FAMILIES, TAGS, make_env
from kw.models import QGRUWithAux
from kw.symmetry import random_suit_augment


def main() -> None:
    import kw_cpp

    ap = argparse.ArgumentParser(description="Distill QGRU teacher into 512x256 FastPolicy")
    ap.add_argument("--family", choices=FAMILIES, required=True)
    ap.add_argument("--q-ckpt", type=str, required=True)
    ap.add_argument("--out", type=str, required=True)
    ap.add_argument("--num-envs", type=int, default=1024)
    ap.add_argument("--threads", type=int, default=8)
    ap.add_argument("--rounds", type=int, default=60)
    ap.add_argument("--epochs", type=int, default=10)
    ap.add_argument("--h1", type=int, default=512)
    ap.add_argument("--h2", type=int, default=256)
    ap.add_argument("--sym", choices=("s3", "s4", "none"), default=None)
    ap.add_argument("--bid-model", type=str, default=None)
    ap.add_argument("--seed", type=int, default=1)
    args = ap.parse_args()

    sym = args.sym if args.sym is not None else ("s3" if args.family in ("trump2v2", "trump1v3") else "none")
    env = make_env(kw_cpp, args.family, args.num_envs, seed=args.seed, threads=args.threads)
    if args.bid_model:
        env.use_bid_model(args.bid_model, TAGS["bid"].decode())

    teacher = QGRUWithAux(env.STATE_DIM, env.PLY_DIM, env.ACTION_DIM, n_belief_seats=env.BELIEF_SEATS)
    teacher.load_state_dict(torch.load(args.q_ckpt, map_location="cpu"))
    fast = FastPolicy(env.STATE_DIM, env.POLICY_DIM, h1=args.h1, h2=args.h2)

    cfg = distill.DistillConfig(rounds=args.rounds, epochs=args.epochs, seed=args.seed)
    augment = (lambda b: random_suit_augment(b, sym)) if sym != "none" else None
    distill.train(env, teacher, fast, cfg, augment=augment)

    out_path = Path(args.out)
    fast.export_bin(out_path, tag=TAGS["fast"])
    torch.save(fast.state_dict(), out_path.with_suffix(".pt"))


if __name__ == "__main__":
    main()
