package io.github.freid001.sportsbettingassistant.support;

import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;

import java.util.Map;
import java.util.Optional;

import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/**
 * The saved stats as JSON, for the repository tests: each record as Jackson writes it (as the pages get it), lists
 * under the name they had before they were records ({"matches": [...]}, {"squad": [...]}).
 */
public final class StatsJson {

    private StatsJson() {
    }

    public static Optional<String> matchesJson(FootballRepository tables, String code, String status) {
        return tables.competitionMatches(code, status).map(list -> json(Map.of("matches", list)));
    }

    public static Optional<String> teamResults(FootballRepository tables, long teamId) {
        return tables.teamResults(teamId).map(list -> json(Map.of("matches", list)));
    }

    public static Optional<String> squadJson(FootballRepository tables, long teamId) {
        return tables.squad(teamId).map(list -> json(Map.of("squad", list)));
    }

    public static Optional<String> teamsJson(FootballRepository tables, String code) {
        return tables.teams(code).map(JsonOf::json);
    }

    public static Optional<String> scorersJson(FootballRepository tables, String code) {
        return tables.scorers(code).map(JsonOf::json);
    }

    public static Optional<String> standingsJson(FootballRepository tables, String code) {
        return tables.standings(code).map(JsonOf::json);
    }

    public static Optional<String> headToHeadJson(FootballRepository tables, long gameId) {
        return tables.headToHead(gameId).map(JsonOf::json);
    }
}
