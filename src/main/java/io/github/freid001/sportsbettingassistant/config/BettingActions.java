package io.github.freid001.sportsbettingassistant.config;

import java.util.List;

import io.github.clockworkcastle.steward.Action;
import io.github.clockworkcastle.steward.Cost;
import io.github.clockworkcastle.steward.Priority;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;

/**
 * The app's work that spends calls, as Steward actions. The live refresh (every game followed, each due refresh) is
 * the one Steward learns the cost of: repeated and steady, so its average is a good guide. Everything the person
 * starts is exact (DECLARED) and priced by Steward through the template's offers (costs-from-steward).
 */
public final class BettingActions {

    /** One live refresh: about 2 calls per game followed (its competition's scores, its stats). */
    public static final Action LIVE_REFRESH = Action.of(GoalApiAllowance.NAME, "live refresh", Cost.each(2)).stepByStep();
    /** The same with Live Commentary on: 1 more call per game. Learnt apart, as its settings name says "commentary". */
    public static final Action LIVE_REFRESH_COMMENTARY = Action.of(GoalApiAllowance.NAME, "live refresh", Cost.each(3)).stepByStep();

    // ---- The work the person starts (costs-from-steward): declared to Steward as beans (BettingActionBeans), so the
    // template prices it (/api/allowances/…/confirmation), its pop-ups and its Show API Costs badges. Exact: 1 call or credit
    // a unit; the app counts the units (squads due, competitions, ticked markets...).
    private static final String GOAL = GoalApiAllowance.NAME, ODDS = OddsApiAllowance.NAME;
    /** Refresh Matches: a competition's teams list (once a season). */
    public static final Action TEAMS = Action.of(GOAL, "teams", Cost.each(1));
    /** Refresh Matches: a competition's fixtures. */
    public static final Action FIXTURES = Action.of(GOAL, "fixtures", Cost.each(1));
    /** Refresh Matches: results, tables and top scorers (a call per page). */
    public static final Action RESULTS = Action.of(GOAL, "results", Cost.each(1));
    /** Refresh Matches: a team's squad and season stats; as many as fit. */
    public static final Action SQUADS = Action.of(GOAL, "squads", Cost.each(1)).ranged();
    /** Refresh Matches: last season's results (optional: stops at 20% of the day left). */
    public static final Action HISTORY = Action.of(GOAL, "history", Cost.each(1)).ranged().at(Priority.OPTIONAL);
    /** Post-Match Analysis: one call per feed ticked. */
    public static final Action POST_MATCH = Action.of(GOAL, "post-match", Cost.each(1));
    /** Look for Highlights. */
    public static final Action HIGHLIGHTS = Action.of(GOAL, "highlights", Cost.each(1));
    /** Refresh Odds: a credit per market per competition with games. */
    public static final Action ODDS_REFRESH = Action.of(ODDS, "odds", Cost.each(1));
    /** Refresh Markets: a credit per extra market per game; as many as fit. */
    public static final Action EXTRA_MARKETS = Action.of(ODDS, "extra markets", Cost.each(1)).ranged();
    /** A bet window's odds: a credit per ticked market (essential: may spend the credits kept spare). */
    public static final Action BET_WINDOW = Action.of(ODDS, "bet window", Cost.each(1)).at(Priority.ESSENTIAL);
    /** Test: Fetch Live Odds: a credit per market. */
    public static final Action LIVE_ODDS_TEST = Action.of(ODDS, "live odds test", Cost.each(1));
    /** All of them, in the order they're declared. */
    public static final List<Action> DECLARED = List.of(TEAMS, FIXTURES, RESULTS, SQUADS, HISTORY, POST_MATCH, HIGHLIGHTS,
            ODDS_REFRESH, EXTRA_MARKETS, BET_WINDOW, LIVE_ODDS_TEST);

    /** A game is watched from just before kick-off to the final whistle: about 2 hours. */
    static final int MATCH_MINUTES = 120;

    private BettingActions() {
    }

    /** A live refresh's action under these settings. */
    public static Action liveRefresh(boolean commentary) {
        return commentary ? LIVE_REFRESH_COMMENTARY : LIVE_REFRESH;
    }

    /** The settings a live refresh's cost depends on, as Steward learns them, e.g. "every 2 min, commentary, 1 game". */
    public static String liveSettings(int refreshMinutes, boolean commentary, int games) {
        return "every " + refreshMinutes + " min" + (commentary ? ", commentary" : "") + ", " + games
                + (games == 1 ? " game" : " games");
    }

    /** How many refreshes a whole match takes at this rate. */
    public static long refreshesPerMatch(int refreshMinutes) {
        return refreshMinutes <= 0 ? 0 : (MATCH_MINUTES + refreshMinutes - 1) / refreshMinutes;
    }
}
