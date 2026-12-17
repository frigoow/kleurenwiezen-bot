# kleurenwiezen-bot

A C++17, PyTorch, and Kotlin Multiplatform (Android + desktop) engine and bot
stack for **Kleurenwiezen** (Belgian Colour Whist, [Pagat / Whisthub rules](https://www.pagat.com/boston/kleurenwiezen.html)),
built on [cardbot-framework](https://github.com/frigoow/cardbot-framework).

- **Rules:** [docs/RULES.md](docs/RULES.md) — exact Pagat 3-stage auction
  (*Troel*, *Wachten*, *Vraag/Meegaan*, *Pass Parôle*, *Solo 5–8*,
  *Kleine/Grote/Open Miserie*, *Piccolo*, *Abondance 9–12*, *Solo Slam*),
  zero-sum scoring, and regional flags in `kw::Config`.
- **Architecture & Roadmap:** [docs/PLAN.md](docs/PLAN.md) — 4 specialist
  contract families, exact 4-bucket *Kleine Miserie* & *Troel* sampler,
  counterfactual `BidNet` + BMCS-lite search, and KMP app on `:platform`.

## Build and Test

```bash
git clone --recurse-submodules https://github.com/frigoow/kleurenwiezen-bot.git
cd kleurenwiezen-bot

cmake -B build -S cpp -DCMAKE_BUILD_TYPE=Release
cmake --build build -j
ctest --test-dir build --output-on-failure

# 4-table cyclic duplicate duel (1 agent A vs 3 agent B across all 4 seats)
./build/kw_duel --a rule --b random --deals 400 --threads 4
```

## License

Apache-2.0. See [LICENSE](LICENSE).
