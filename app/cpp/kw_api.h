#pragma once
// Kleurenwiezen plain C interface for Android/desktop apps (JNI bridge & tests),
// matching Belote/app/cpp/belot_api.h conventions:
//   - Seats 0..3 clockwise; actions: 0..51 = card/discard, 52..95 = auction/Troel choice.
//   - Every seat only sees its own view (kw_view JSON): own cards, exposed Open Misere
//     hands after trick 1, public auction/play record, cumulative session scores.
//   - Return >= 0 on success, < 0 on error (kw_last_error()). Text functions return text
//     length and write into buf only when len + 1 <= cap (buf == NULL queries length).

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct KwSession KwSession;

enum {
    KW_ACTION_BID_BASE = 52,
    KW_LEVELS = 3,  // 0 = FastPolicy/Rule (instant), 1 = Normal (64w), 2 = Strong (192w + BMCS-lite)
};

const char* kw_last_error(void);

/**
 * Loads binary model weights from `dir` (kw_bid.bin and kw_{trump2v2,trump1v3,
 * closed_low_nt,open_miserie}_{fast,belief,q}.bin). Missing files are skipped cleanly.
 * Returns number of files loaded.
 */
int kw_models_load(const char* dir);
int kw_models_info(char* buf, int cap);

/** New Kleurenwiezen session (num_deals == 0: endless session; >0: fixed deal count). */
KwSession* kw_new(uint64_t seed, int num_deals);
KwSession* kw_clone(const KwSession* game);
void kw_free(KwSession* game);

/** Starts the next deal after the current deal finishes (dealer rotates unless pass-out). */
int kw_next_deal(KwSession* game);

/** Observer view for `seat` as JSON. */
int kw_view(const KwSession* game, int seat, char* buf, int cap);
/** Raw remaining hand bitmask for `seat` (debug / open-cards mode). */
int kw_hand(const KwSession* game, int seat, int64_t* out_mask);

/** Applies `action` for `seat` (fails if not seat's turn or illegal). */
int kw_apply(KwSession* game, int seat, int action);

/** Bot pick for `seat` at strength `level` (0..2). Never call on UI thread for level >= 1. */
int kw_bot_action(const KwSession* game, int seat, int level, uint64_t seed, int* out_action);

/** Per-legal-action expected table points for `seat` (hints), plus recommended pick in `out_pick`. */
int kw_hint(const KwSession* game, int seat, int level, uint64_t seed, int* actions, double* values, int cap,
            int* out_pick);

/** Replay-based save / restore string. */
int kw_save(const KwSession* game, char* buf, int cap);
KwSession* kw_load(const char* text);

#ifdef __cplusplus
}
#endif
