#pragma once
// Configurable ruleset flags for Kleurenwiezen (docs/RULES.md, section 5).

namespace kw {

struct Config {
    bool allow_solo5 = true;
    bool allow_piccolo = true;
    bool allow_troel = true;
    bool allow_royal_troel = true;
    bool allow_pass_parole = true;
    int max_proposals_per_suit = 2;
    bool abondance_overtricks = false;
    int slam_accept_score = 30;
    bool early_terminate_miserie = false;

    /** Default profile: Pagat / Belgian Colour Whist main ruleset. */
    static constexpr Config pagat() { return Config{}; }

    /** Whisthub basic scoring variant (Abondance scores overtricks up to 12 -> 30). */
    static constexpr Config whisthub() {
        Config c;
        c.abondance_overtricks = true;
        return c;
    }

    /** Common variant omitting Solo 5 and Piccolo, with 26 for 13-trick Accept/Troel. */
    static constexpr Config noSolo5NoPiccolo() {
        Config c;
        c.allow_solo5 = false;
        c.allow_piccolo = false;
        c.slam_accept_score = 26;
        return c;
    }

    constexpr int minSoloLevel() const { return allow_solo5 ? 5 : 6; }
};

}  // namespace kw
