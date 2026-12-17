package io.github.freid001.sportsbettingassistant.config;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import io.github.clockworkcastle.quartermaster.model.ApiKey;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.model.odds.OddsProvider;
import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;
import io.github.freid001.sportsbettingassistant.model.odds.Quota;

/**
 * The two APIs the app has keys for, as the template's ApiKey beans: The Odds API (bookmaker odds; optional: the app
 * works without it, odds off) and GOAL API (stats, badges, live scores; required). Each gets the template's API Keys step in Setup, its row on Settings (in the APIs
 * card) and its ⓘ pop-up; Save tries the key first.
 */
public final class BettingApis {

    private BettingApis() {
    }

    /** One API: what the pages say about it, and how its key is tried. */
    record Described(String name, String label, String getKeyUrl, List<String> uses, List<String> plans, String plansUrl,
            String checkCost, boolean required, Supplier<Check> checker) implements ApiKey {
        @Override
        public Check check() {
            return checker == null ? Check.fails("Not checked here.") : checker.get();
        }
    }

    public static Described odds(Supplier<ApiKey.Check> checker) {
        return new Described("odds-api", "The Odds API", "https://dash.the-odds-api.com/api-subscriptions",
                List.of("Bookmaker odds for every match", "Recommended Bets", "In-play odds during followed games"),
                List.of("Free: 500 credits a month", "Paid: from $30 a month (20,000 credits) up to $249 (15 million)"),
                "https://the-odds-api.com/#get-access", "free: no credits used", false, checker);
    }

    static Described goal(Supplier<ApiKey.Check> checker) {
        return new Described("goal-api", "GOAL API", "https://goal-api.com/dashboard/api-keys",
                List.of("Results, form and league tables", "Top scorers and head to head", "Team badges",
                        "Live scores and match stats"),
                List.of("Free: 1,000 calls a day", "Paid plans available"), "https://goal-api.com/pricing", "1 GOAL API call",
                true, checker);
    }

    /** An API as described, with no check (tests). */
    public static ApiKey described(String name) {
        return "odds-api".equals(name) ? odds(null) : goal(null);
    }

    /** The Odds API: its key tried on the sports list (free: no credits used). */
    @Component
    @Order(1)
    public static class OddsApiKey implements ApiKey {
        private final ObjectProvider<OddsProvider> odds;
        private final Described d = odds(null);

        public OddsApiKey(ObjectProvider<OddsProvider> odds) {
            this.odds = odds;
        }

        public String name() { return d.name(); }
        public String label() { return d.label(); }
        public String getKeyUrl() { return d.getKeyUrl(); }
        public List<String> uses() { return d.uses(); }
        public List<String> plans() { return d.plans(); }
        public String plansUrl() { return d.plansUrl(); }
        public String checkCost() { return d.checkCost(); }
        public boolean required() { return d.required(); }

        @Override
        public Check check() {
            try {
                Quota q = odds.getObject().quota();
                return Check.works(q.remaining() == null ? null : String.valueOf(q.remaining()));
            } catch (OddsRefused e) {
                return Check.fails(e.reason() != null ? e.reason() : "The API refused the key.");
            }
        }
    }

    /** GOAL API: its key tried with one call (the leagues list, 1 result). */
    @Component
    @Order(2)
    public static class GoalApiKey implements ApiKey {
        private final ObjectProvider<GoalApiClient> goal;
        private final Described d = goal(null);

        public GoalApiKey(ObjectProvider<GoalApiClient> goal) {
            this.goal = goal;
        }

        public String name() { return d.name(); }
        public String label() { return d.label(); }
        public String getKeyUrl() { return d.getKeyUrl(); }
        public List<String> uses() { return d.uses(); }
        public List<String> plans() { return d.plans(); }
        public String plansUrl() { return d.plansUrl(); }
        public String checkCost() { return d.checkCost(); }
        public boolean required() { return d.required(); }

        @Override
        public Check check() {
            GoalApiClient c = goal.getObject();
            c.getJson("/leagues", Map.of("limit", "1"));
            return Check.works(Objects.toString(c.usage().get("remaining"), null));
        }
    }
}
