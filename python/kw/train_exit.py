"""Expert Iteration (ExIt) wrapper for Kleurenwiezen 52-card trump families (cardbot.train.exit).

Relabels self-play decisions with the C++ HybridEngine search (FastPolicy CRN + BeliefNet + QBlend
+ EndgameSolver) and fits a sharpened QGRU/FastPolicy on the search targets.

Usage:
  python -m kw.train_exit --family trump2v2 --q-ckpt checkpoints/kw_trump2v2_q.pt \
      --model-dir checkpoints --out checkpoints/kw_trump2v2_q_exit.bin
"""

from __future__ import annotations

import argparse
from pathlib import Path

import torch

from cardbot.train import exit as exit_train
from kw import FAMILIES, TAGS, make_env
from kw.models import QGRUWithAux
from kw.symmetry import random_suit_augment


def main() -> None:
    import kw_cpp

    ap = argparse.ArgumentParser(description="Expert Iteration for Kleurenwiezen QGRU")
    ap.add_argument("--family", choices=FAMILIES, required=True)
    ap.add_argument("--q-ckpt", type=str, required=True)
    ap.add_argument("--out", type=str, required=True)
    ap.add_argument("--num-envs", type=int, default=256)
    ap.add_argument("--threads", type=int, default=8)
    ap.add_argument("--rounds", type=int, default=20)
    ap.add_argument("--epochs", type=int, default=4)
    ap.add_argument("--sym", choices=("s3", "s4", "none"), default=None)
    ap.add_argument("--bid-model", type=str, default=None)
    ap.add_argument("--seed", type=int, default=1)
    args = ap.parse_args()

    sym = args.sym if args.sym is not None else ("s3" if args.family in ("trump2v2", "trump1v3") else "none")
    env = make_env(kw_cpp, args.family, args.num_envs, seed=args.seed, threads=args.threads)
    if args.bid_model:
        env.use_bid_model(args.bid_model, TAGS["bid"].decode())

    model = QGRUWithAux(env.STATE_DIM, env.PLY_DIM, env.ACTION_DIM, n_belief_seats=env.BELIEF_SEATS)
    model.load_state_dict(torch.load(args.q_ckpt, map_location="cpu"))

    cfg = exit_train.ExItConfig(rounds=args.rounds, epochs=args.epochs, seed=args.seed)
    augment = (lambda b: random_suit_augment(b, sym)) if sym != "none" else None
    exit_train.train(env, model, cfg, augment=augment)

    out_path = Path(args.out)
    model.export_bin(out_path, tag=TAGS["q"])
    torch.save(model.state_dict(), out_path.with_suffix(".pt"))


if __name__ == "__main__":
    main()
