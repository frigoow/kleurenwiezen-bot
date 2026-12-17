"""Kleurenwiezen Python training stack built on cardbot-framework."""

from __future__ import annotations

FAMILIES = ("trump2v2", "trump1v3", "closed_low_nt", "open_miserie")

TAGS = {
    "q": b"KWQ1",
    "fast": b"KWP1",
    "belief": b"KWB2",
    "bid": b"KWB1",
}


def make_env(kw_cpp, family: str, num_envs: int, seed: int = 1, threads: int = 4):
    cls_map = {
        "trump2v2": kw_cpp.BatchEnvTrump2v2,
        "trump1v3": kw_cpp.BatchEnvTrump1v3,
        "closed_low_nt": kw_cpp.BatchEnvClosedLowNT,
        "open_miserie": kw_cpp.BatchEnvOpenMiserie,
    }
    if family not in cls_map:
        raise ValueError(f"Unknown family {family!r}; expected one of {FAMILIES}")
    return cls_map[family](num_envs, seed=seed, threads=threads)
