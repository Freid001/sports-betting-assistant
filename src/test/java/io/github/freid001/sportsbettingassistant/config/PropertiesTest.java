package io.github.freid001.sportsbettingassistant.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

/** application.yaml's settings as typed records (@ConfigurationProperties): what it says, and the defaults without it. */
class PropertiesTest {

    @Test
    void theAppsApplicationYamlBindsToEachRecord() throws Exception {
        MockEnvironment env = new MockEnvironment();
        new YamlPropertySourceLoader().load("app", new ClassPathResource("application.yaml"))
                .forEach(s -> env.getPropertySources().addFirst(s));
        GoalApiProperties goal = GoalApiProperties.from(env);
        assertThat(goal.baseUrl()).isEqualTo("https://api.goal-api.com/v1");
        assertThat(goal.maxGames()).isEqualTo(20);
        assertThat(goal.leagues()).containsKey("epl").containsKey("uefa_champs_league");
        OddsApiProperties odds = OddsApiProperties.from(env);
        assertThat(odds.baseUrl()).isEqualTo("https://api.the-odds-api.com/v4");
        assertThat(odds.bookmakers()).containsKeys("skybet", "betway", "paddypower", "williamhill");
        assertThat(odds.bookmakers().get("skybet")).contains("btts");
        assertThat(FootballProperties.from(env).tournaments()).contains("epl", "uefa_champs_league");
        StatsProperties stats = StatsProperties.from(env);
        assertThat(stats.leagueScorers()).isTrue();
        assertThat(stats.otherLeagues()).isFalse();
        assertThat(stats.leagues()).contains("PL", "BL1");
        assertThat(env.getProperty("spring.threads.virtual.enabled")).as("background work on virtual threads").isEqualTo("true");
    }

    @Test
    void withNothingSetEachHasItsDefaults() {
        MockEnvironment env = new MockEnvironment();
        GoalApiProperties goal = GoalApiProperties.from(env);
        assertThat(goal.refreshMinutes()).isEqualTo(5);
        assertThat(goal.maxGames()).isEqualTo(20);
        assertThat(goal.reserveCalls()).isEqualTo(50);
        assertThat(goal.leagues()).isEmpty();
        assertThat(OddsApiProperties.from(env).bookmakers()).isNull();   // OddsCacheService: its own defaults
        assertThat(FootballProperties.from(env).tournaments()).isEmpty();
        assertThat(StatsProperties.from(env).leagues()).isNull();          // StatsRefreshService: its own defaults
        assertThat(StatsProperties.from(env).withLeagueScorers(false).leagueScorers()).isFalse();
    }

    @Test
    void settingsGivenOverrideTheDefaults() {
        MockEnvironment env = new MockEnvironment().withProperty("goal-api.refresh-minutes", "3")
                .withProperty("goal-api.leagues.epl", "L1").withProperty("stats.other-leagues", "true");
        GoalApiProperties goal = GoalApiProperties.from(env);
        assertThat(goal.refreshMinutes()).isEqualTo(3);
        assertThat(goal.leagues()).containsEntry("epl", "L1");
        assertThat(goal.with(1, 2, 3).maxGames()).isEqualTo(2);
        assertThat(StatsProperties.from(env).otherLeagues()).isTrue();
    }
}
