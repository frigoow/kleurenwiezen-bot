"""Counterfactual streaming EMA BidNet trainer for Kleurenwiezen (cardbot.train.bidding).

Uses 1-pass streaming rollouts, Polyak EMA, paired-advantage loss over Pass (ref_slot=0),
and mixed-table opponents (50% self-play / 25% 2v2 mixed / 25% 1v3 mixed) to prevent private relays.

Usage:
  python -m kw.train_bidding --model-dir checkpoints --out checkpoints/kw_bid.bin
"""

from __future__ import annotations

import argparse
from pathlib import Path

import torch

from cardbot.models import BidNet
from cardbot.train import bidding
from kw import TAGS


def main() -> None:
    import kw_cpp

    ap = argparse.ArgumentParser(description="Train Kleurenwiezen counterfactual BidNet")
    ap.add_argument("--model-dir", type=str, default="", help="Dir containing kw_*_fast.bin playouts (else RuleAgent)")
    ap.add_argument("--out", type=str, default="checkpoints/kw_bid.bin")
    ap.add_argument("--iters", type=int, default=300)
    ap.add_argument("--deals-per-iter", type=int, default=4096)
    ap.add_argument("--samples", type=int, default=1)
    ap.add_argument("--threads", type=int, default=8)
    ap.add_argument("--table", choices=("mixed", "selfplay"), default="mixed")
    ap.add_argument("--hidden", type=int, default=256)
    ap.add_argument("--gru-hidden", type=int, default=96)
    ap.add_argument("--adv-weight", type=float, default=0.5)
    ap.add_argument("--ema-decay", type=float, default=0.992)
    ap.add_argument("--seed", type=int, default=1)
    args = ap.parse_args()

    benv = kw_cpp.BidEnv(threads=args.threads)
    benv.set_table_mode(args.table)
    if args.model_dir:
        loaded = benv.use_model_dir(args.model_dir, temperature=0.35)
        print(f"BidEnv loaded {loaded} playout model(s) from {args.model_dir}")
    else:
        benv.use_rule_play()
        print("BidEnv using RuleAgent playouts")

    bid_net = BidNet(benv.FEAT_DIM, benv.HIST_DIM, benv.NUM_BIDS, hidden=args.hidden, gru_hidden=args.gru_hidden)
    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    cfg = bidding.BidConfig(
        iters=args.iters,
        deals_per_iter=args.deals_per_iter,
        samples=args.samples,
        adv_weight=args.adv_weight,
        ref_slot=0,  # Pass = slot 0 (kActPass - kBidActionBase)
        ema_decay=args.ema_decay,
        tag=TAGS["bid"],
        out=out_path,
        seed=args.seed,
    )
    ema = bidding.train(benv, bid_net, cfg)
    ema.export_bin(out_path, tag=TAGS["bid"])
    torch.save(ema.state_dict(), out_path.with_suffix(".pt"))
    mean, ci95 = bidding.evaluate(benv, pairs=400, seed=args.seed + 77)
    print(f"BidNet vs RuleBidder (4-table cyclic, 400 deals): {mean:+.3f} +- {ci95:.3f} pts/deal")


if __name__ == "__main__":
    main()
