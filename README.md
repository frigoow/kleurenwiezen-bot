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

### C++ engine, C App API, and tests

```bash
git clone --recurse-submodules https://github.com/frigoow/kleurenwiezen-bot.git
cd kleurenwiezen-bot

cmake -B build -S cpp -DCMAKE_BUILD_TYPE=Release
cmake --build build -j
ctest --test-dir build --output-on-failure

# 4-table cyclic duplicate duel (1 agent A vs 3 agent B across all 4 seats)
./build/kw_duel --a rule --b random --deals 400 --threads 4
./build/kw_duel --a hybrid:1 --b rule --deals 100 --threads 4
```

### Python extension (`kw_cpp`), smoke tests, and training pipeline

```bash
cmake -B build -S cpp -DCMAKE_BUILD_TYPE=Release -DKW_PYTHON=ON \
  -Dpybind11_DIR=$(python -c 'import pybind11; print(pybind11.get_cmake_dir())')
cmake --build build -j --target kw_cpp

PYTHONPATH=build:python:cardbot-framework/python pytest -v python/tests/test_pipeline.py
```

When ready to train (zero weights required to run baselines or smoke tests):

```bash
# 1. Specialist QGRU + BeliefNet via DMC (per family: trump2v2, trump1v3, closed_low_nt, open_miserie)
PYTHONPATH=build:python:cardbot-framework/python python -m kw.train_dmc --family trump2v2 --out-dir checkpoints

# 2. Distill each specialist into a 512x256 FastPolicy
PYTHONPATH=build:python:cardbot-framework/python python -m kw.train_distill --family trump2v2 \
  --q-ckpt checkpoints/kw_trump2v2_q.pt --out checkpoints/kw_trump2v2_fast.bin

# 3. Train counterfactual mixed-table BidNet (streaming EMA)
PYTHONPATH=build:python:cardbot-framework/python python -m kw.train_bidding \
  --model-dir checkpoints --out checkpoints/kw_bid.bin

# 4. Refit card-play specialists on learned BidNet deals & optional ExIt
PYTHONPATH=build:python:cardbot-framework/python python -m kw.train_dmc --family trump2v2 \
  --bid-model checkpoints/kw_bid.bin --resume-q checkpoints/kw_trump2v2_q.pt --lr 1e-4 --out-dir checkpoints
```

### Desktop & Android App (Kotlin Multiplatform + `:platform` + JNI)

```bash
cd app

# Run desktop app (builds kw_mobile JNI library automatically via CMake)
./build.sh -Pmanille.skipAndroidApp=true :kw-desktop:run

# Run JNI engine tests + offscreen Compose/Skia render tests
./build.sh -Pmanille.skipAndroidApp=true :kw:desktopTest :kw-desktop:test

# Build Android debug APK (requires Android SDK & NDK)
./build.sh assembleDebug
```

## License

Apache-2.0. See [LICENSE](LICENSE).
