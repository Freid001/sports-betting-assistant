package io.github.freid001.sportsbettingassistant.model;

import java.util.Map;
import java.util.Set;

/** Our competitions: tournament names, the codes the tables use, and their GOAL API league ids. One list for the whole app. */
public final class Competitions {

    /** Our tournament names (The Odds API keys without "soccer_") -> competition codes used in the tables. */
    public static final Map<String, String> CODES = Map.of(
            "epl", "PL",
            "england_league1", "EL1",
            "uefa_champs_league", "CL",
            "uefa_europa_league", "EL",
            "uefa_europa_conference_league", "ECL",
            "uefa_nations_league", "UNL",
            "fifa_world_cup", "WC",
            "uefa_european_championship", "EC");

    /** Competition code -> GOAL API league id (from GET /leagues). Domestic leagues are here for form and tables. */
    public static final Map<String, String> GOAL_LEAGUES = Map.ofEntries(
            Map.entry("PL", "cmr77dvkr005nrx06lp7rvp49"),
            Map.entry("ELC", "cmr77dvkr005hrx068xaahpuh"),
            Map.entry("EL1", "cmr77dvkr005lrx061tywzotk"),
            Map.entry("BL1", "cmr77dvgm0002rx06rt2uqxii"),
            Map.entry("PD", "cmr77dvnt006nrx063v3w622e"),
            Map.entry("SA", "cmr77dvpd006yrx06zig7907g"),
            Map.entry("FL1", "cmr77dvqg007crx06q1kaceyo"),
            Map.entry("DED", "cmr77dvrh007vrx0664phtxs5"),
            Map.entry("PPL", "cmr77dvun00adrx06xz20yfxe"),
            Map.entry("BSA", "cmr77dvww00bfrx061thkr8z4"),
            Map.entry("CL", "cmr77dw3900f5rx06j05wgzv4"),
            Map.entry("EL", "cmr77dw3900f6rx06tuqwft2d"),
            Map.entry("ECL", "cmr77dw3900f9rx06laad8onf"),
            Map.entry("UNL", "cmr77dw4800fgrx06rwmig2h8"),
            Map.entry("EC", "cmr77dw4800ferx06u57oohrh"),
            Map.entry("WC", "cmr77dw4s00fmrx069yvhf8ce"));

    /**
     * Teams in each competition, for guessing the squads a first refresh fetches before any fixtures are saved: all
     * of them, national teams too (better too high than too low; in season every club plays within 2 weeks).
     */
    public static final Map<String, Integer> CLUBS = Map.ofEntries(
            Map.entry("PL", 20), Map.entry("ELC", 24), Map.entry("EL1", 24), Map.entry("BL1", 18), Map.entry("PD", 20),
            Map.entry("SA", 20), Map.entry("FL1", 18), Map.entry("DED", 18), Map.entry("PPL", 18), Map.entry("BSA", 20),
            Map.entry("CL", 36), Map.entry("EL", 36), Map.entry("ECL", 36),
            Map.entry("UNL", 54), Map.entry("EC", 24), Map.entry("WC", 48));

    /**
     * About how many games a season has, for the History estimate (spec 001): a league's clubs play each other home
     * and away; a 36-team European cup about 189 with its knockouts; the Euro, World Cup and Nations League their own
     * size; anything else 400 (better too high than low).
     */
    public static int seasonGames(String code) {
        int clubs = CLUBS.getOrDefault(code, 0);
        if (CUPS.contains(code)) {
            // a tournament's own size: the Euro 51 games, the 48-team World Cup 104, the Nations League about 184
            // (league phase, quarter-finals, play-offs and finals); a 36-club European cup 189 (league phase and knockouts)
            return CUP_GAMES.getOrDefault(code, clubs == 36 ? 189 : 400);
        }
        return clubs > 0 ? clubs * (clubs - 1) : 400;
    }

    /** Display names saved with the tables (GOAL API's own names are the same or close). */
    public static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("PL", "Premier League"), Map.entry("ELC", "Championship"), Map.entry("EL1", "League One"),
            Map.entry("BL1", "Bundesliga"), Map.entry("PD", "La Liga"), Map.entry("SA", "Serie A"),
            Map.entry("FL1", "Ligue 1"), Map.entry("DED", "Eredivisie"), Map.entry("PPL", "Primeira Liga"),
            Map.entry("BSA", "Brasileirão"), Map.entry("CL", "UEFA Champions League"), Map.entry("EL", "UEFA Europa League"),
            Map.entry("ECL", "UEFA Conference League"), Map.entry("UNL", "UEFA Nations League"),
            Map.entry("EC", "UEFA Euro"), Map.entry("WC", "FIFA World Cup"));

    /** Cup competitions (the rest are leagues): the match page shows a team's domestic league position for these. */
    public static final Set<String> CUPS = Set.of("CL", "EL", "ECL", "UNL", "EC", "WC");

    /** How many games a tournament's edition plays (History's pages: 100 games a page). */
    static final Map<String, Integer> CUP_GAMES = Map.of("EC", 51, "WC", 104, "UNL", 184);

    /** A team's country -> its domestic league, so Champions League clubs get their league form and table too. */
    public static final Map<String, String> COUNTRY_LEAGUES = Map.of(
            "England", "PL", "Germany", "BL1", "Spain", "PD", "Italy", "SA",
            "France", "FL1", "Netherlands", "DED", "Portugal", "PPL", "Brazil", "BSA");

    /** Our tournament name for a competition code ("PL" -> "epl"), or null. */
    public static String tournament(String code) {
        return CODES.entrySet().stream().filter(e -> e.getValue().equals(code)).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    public static String type(String code) {
        return CUPS.contains(code) ? "CUP" : "LEAGUE";
    }

    private Competitions() {
    }
}
