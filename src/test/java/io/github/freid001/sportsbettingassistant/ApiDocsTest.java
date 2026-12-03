package io.github.freid001.sportsbettingassistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * The API docs (Swagger UI): every /api/... URL has a summary, is in a named group (not "xyz-controller"), and answers
 * Quartermaster's format, {"data": ..., "meta": ...} (ApiAnswer, D21): never JSON put together by hand. The Stats and
 * Live Stats ones still to move (the api-answers change, parts 2 and 3) are listed: the list only shrinks, and one
 * that has moved must come off it.
 */
class ApiDocsTest {

    /** Part 2 (stats in our own records) and part 3 (Live Stats): still hand-built JSON. */
    private static final Set<String> STILL_TO_MOVE = Set.of(
            "FootballStatsController.teamMatches", "FootballStatsController.teamSquad",
            "FootballStatsController.competitionMatches", "FootballStatsController.standings",
            "FootballStatsController.scorers", "FootballStatsController.headToHead",
            "LiveStatsController.state", "LiveStatsController.fixtures", "LiveStatsController.track",
            "LiveStatsController.follow", "LiveStatsController.postMatch", "LiveStatsController.replay",
            "LiveStatsController.match", "LiveStatsController.refreshEvents", "LiveStatsController.commentary",
            "LiveStatsController.lineups", "LiveStatsController.fetchLineups", "LiveStatsController.highlights",
            "LiveStatsController.fetchHighlights", "LiveStatsController.bbc");

    @Test
    void everyApiUrlIsDescribedAndGrouped() throws Exception {
        ClassPathScanningCandidateComponentProvider scan = new ClassPathScanningCandidateComponentProvider(false);
        scan.addIncludeFilter(new AnnotationTypeFilter(Controller.class));   // (@RestController too)
        List<String> undocumented = new ArrayList<>();
        List<String> notAnswers = new ArrayList<>();
        Set<String> stillHandBuilt = new TreeSet<>();
        int apis = 0;
        for (var bean : scan.findCandidateComponents("io.github.freid001.sportsbettingassistant")) {
            Class<?> c = Class.forName(bean.getBeanClassName());
            if (String.valueOf(c.getProtectionDomain().getCodeSource().getLocation()).contains("test-classes")) {
                continue;   // (the tests' own stand-in controllers)
            }
            RequestMapping base = AnnotatedElementUtils.findMergedAnnotation(c, RequestMapping.class);
            String prefix = base == null || base.path().length == 0 ? "" : base.path()[0];
            for (Method m : c.getDeclaredMethods()) {
                RequestMapping rm = AnnotatedElementUtils.findMergedAnnotation(m, RequestMapping.class);
                if (rm == null) {
                    continue;
                }
                String path = prefix + (rm.path().length == 0 ? "" : rm.path()[0]);
                if (!path.startsWith("/api/")) {
                    continue;   // a page, not the API
                }
                apis++;
                Operation op = m.getAnnotation(Operation.class);
                boolean grouped = c.isAnnotationPresent(Tag.class) || op != null && op.tags().length > 0;
                if (op == null || op.summary().isBlank() || !grouped) {
                    undocumented.add(c.getSimpleName() + "." + m.getName() + " " + path);
                }
                String name = c.getSimpleName() + "." + m.getName();
                if (STILL_TO_MOVE.contains(name) && !ApiAnswer.class.equals(m.getReturnType())) {
                    stillHandBuilt.add(name);
                } else if (!ApiAnswer.class.equals(m.getReturnType())) {
                    notAnswers.add(name + " " + path + ": " + m.getGenericReturnType().getTypeName());
                }
            }
        }
        assertThat(apis).as("found the API").isGreaterThan(0);
        assertThat(undocumented).as("give each an @Operation summary, and its controller a @Tag").isEmpty();
        assertThat(notAnswers).as("answer ApiAnswer.of(record): no String, ResponseEntity<String>, List or Map").isEmpty();
        assertThat(stillHandBuilt).as("moved to ApiAnswer: take it off STILL_TO_MOVE").containsExactlyInAnyOrderElementsOf(STILL_TO_MOVE);
    }
}
