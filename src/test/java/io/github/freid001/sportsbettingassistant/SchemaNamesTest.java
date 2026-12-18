package io.github.freid001.sportsbettingassistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * Two answers with one simple name share one schema in the API description (springdoc keeps one), so a page's answer
 * would be described as the other's. The app's refresh estimate is RefreshEstimate, beside Steward's Estimate.
 */
class SchemaNamesTest {

    static String schema(String yaml, String name) {
        Matcher m = Pattern.compile("(?ms)^    " + name + ":\\n(.*?)(?=^    \\S)").matcher(yaml);
        return m.find() ? m.group(1) : "";
    }

    @Test
    void theRefreshEstimateAndStewardsEstimateAreDescribedApart() throws Exception {
        String yaml = Files.readString(Path.of("docs/openapi.yaml"));
        assertThat(schema(yaml, "RefreshEstimate")).as("the app's own").contains("competitions:");
        assertThat(schema(yaml, "Estimate")).as("Steward's").contains("affordable:").doesNotContain("competitions:");
    }
}
