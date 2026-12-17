// Unit tests for the plain C Kleurenwiezen app API (kw_api.h):
//   - session lifecycle, JSON views, bot actions, hints, save/load exact replay parity.

#include "kw_api.h"

#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

namespace {

int failures = 0;
#define CHECK(cond)                                                                                           \
    do {                                                                                                      \
        if (!(cond)) {                                                                                        \
            std::fprintf(stderr, "%s:%d: CHECK(%s) [err=%s]\n", __FILE__, __LINE__, #cond, kw_last_error());  \
            ++failures;                                                                                       \
        }                                                                                                     \
    } while (0)

std::string getView(const KwSession* g, int seat) {
    const int n = kw_view(g, seat, nullptr, 0);
    CHECK(n > 0);
    std::string s(std::size_t(n), '\0');
    CHECK(kw_view(g, seat, &s[0], n + 1) == n);
    return s;
}

std::string saveStr(const KwSession* g) {
    const int n = kw_save(g, nullptr, 0);
    CHECK(n > 0);
    std::string s(std::size_t(n), '\0');
    CHECK(kw_save(g, &s[0], n + 1) == n);
    return s;
}

}  // namespace

int main() {
    KwSession* g = kw_new(42, 2);
    CHECK(g != nullptr);

    // Play 1 full deal + start 2nd deal using level-0 & level-1 bot actions + hints
    int step = 0;
    while (step < 200) {
        const std::string v = getView(g, 0);
        // Parse to_move and phase from JSON
        auto findInt = [&](const char* key) {
            const auto pos = v.find(key);
            return std::stoi(v.substr(pos + std::strlen(key)));
        };
        const int phase = findInt("\"phase\":");
        if (phase == 4) break;
        const int tm = findInt("\"to_move\":");

        int act = -1;
        if (step == 0 || step == 10) {
            int acts[64];
            double vals[64];
            const int nh = kw_hint(g, tm, 1, 100 + std::uint64_t(step), acts, vals, 64, &act);
            CHECK(nh > 0 && act >= 0);
        } else {
            CHECK(kw_bot_action(g, tm, 0, 100 + std::uint64_t(step), &act) == 0);
        }
        CHECK(kw_apply(g, tm, act) == 0);
        ++step;
    }

    // Save & reload mid-session and verify identical view & hands
    const std::string saved = saveStr(g);
    KwSession* g2 = kw_load(saved.c_str());
    CHECK(g2 != nullptr);
    for (int s = 0; s < 4; ++s) {
        CHECK(getView(g, s) == getView(g2, s));
        int64_t m1 = 0, m2 = 0;
        CHECK(kw_hand(g, s, &m1) == 0 && kw_hand(g2, s, &m2) == 0 && m1 == m2);
    }

    // Advance to next deal on both
    CHECK(kw_next_deal(g) == 0 && kw_next_deal(g2) == 0);
    CHECK(getView(g, 0) == getView(g2, 0));

    kw_free(g);
    kw_free(g2);

    if (failures) {
        std::fprintf(stderr, "%d check(s) failed\n", failures);
        return 1;
    }
    std::printf("kw test_kw_api: all checks passed\n");
    return 0;
}
