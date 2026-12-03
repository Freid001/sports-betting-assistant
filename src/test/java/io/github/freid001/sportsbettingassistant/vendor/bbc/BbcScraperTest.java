package io.github.freid001.sportsbettingassistant.vendor.bbc;

import static io.github.freid001.sportsbettingassistant.support.JsonOf.jsonMap;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** BBC radio / TV coverage for the match page's Listen / Watch button. */
class BbcScraperTest {

    /** BBC's fixtures page, as it sends it (the parts that matter). */
    private static final String FIXTURES = "<ul>"
            + "<li><a class=\"ssrcss-x\" href=\"/sport/football/live/cwm25mem27lnt\"><span>Everton</span> 1 , <span>Liverpool</span> 1 at Full time</a></li>"
            + "<li><a class=\"ssrcss-y\" href=\"/sport/football/live/c111manutd\"><span>Arsenal</span> v <span>Manchester United</span></a></li>"
            + "<li><a class=\"ssrcss-z\" href=\"/sport/football/live/cjr4gwnw4674t\"><span>Arsenal</span> 1 , <span>Manchester City</span> 2 in progress</a></li>"
            + "<li><a href=\"/sport/football/live/cwolves1\">Wolves v Brighton</a></li>"
            + "</ul>";
    /** A game's live page with BBC's media player. */
    private static final String RADIO_PAGE = "<div class=\"ssrcss-1-MediaTitleWrapper e1\">Arsenal v Manchester City</div>"
            + "<p class=\"ssrcss-l3qap8-ChannelAttributionWrapper e1ceq7s50\">BBC Radio 5 Live</p>";

    @Test
    void theGamesLivePageIsFoundByBothTeamsNames() {
        assertThat(BbcScraper.liveLink(FIXTURES, "Arsenal Fc", "Manchester City")).isEqualTo("/sport/football/live/cjr4gwnw4674t");
        assertThat(BbcScraper.liveLink(FIXTURES, "Arsenal", "Manchester United")).as("not City").isEqualTo("/sport/football/live/c111manutd");
        assertThat(BbcScraper.liveLink(FIXTURES, "Wolverhampton Wanderers", "Brighton & Hove Albion")).as("BBC's names")
                .isEqualTo("/sport/football/live/cwolves1");
        assertThat(BbcScraper.liveLink(FIXTURES, "Chelsea", "Fulham")).isNull();
        assertThat(BbcScraper.liveLink(null, "Arsenal", "Fulham")).isNull();
    }

    @Test
    void theStationIsReadFromTheMediaPlayerAndSaysRadioOrTv() {
        assertThat(BbcScraper.station(RADIO_PAGE)).isEqualTo("BBC Radio 5 Live");
        assertThat(BbcScraper.station("<p>Live text only</p>")).isNull();
        assertThat(BbcScraper.kind("BBC Radio 5 Live")).isEqualTo("radio");
        assertThat(BbcScraper.kind("BBC Radio 5 Sports Extra")).isEqualTo("radio");
        assertThat(BbcScraper.kind("BBC One")).isEqualTo("tv");
        assertThat(BbcScraper.kind("BBC iPlayer")).isEqualTo("tv");
    }

    @Test
    void onlyCheckedWhileLiveAtMost4Times5MinutesApartAndAStationFoundIsKept() {
        List<String> asked = new ArrayList<>();
        Map<String, String> pages = new HashMap<>();
        pages.put("https://www.bbc.co.uk/sport/football/scores-fixtures/2026-11-29", FIXTURES);
        pages.put("https://www.bbc.co.uk/sport/football/live/cjr4gwnw4674t", "<p>no player yet</p>");
        BbcScraper bbc = new BbcScraper(url -> { asked.add(url); return pages.get(url); });
        Instant[] now = {Instant.parse("2026-11-29T16:35:00Z")};
        bbc.clock = () -> now[0];

        assertThat(jsonMap(bbc.coverage("g1", "Arsenal", "Manchester City", "2026-11-29T16:30:00Z", false))).isEmpty();
        assertThat(asked).as("not live (not being watched live): BBC isn't asked").isEmpty();

        assertThat(jsonMap(bbc.coverage("g1", "Arsenal", "Manchester City", "2026-11-29T16:30:00Z", true)))
                .containsEntry("checks", 1).containsEntry("done", false).doesNotContainKey("url");
        assertThat(asked).hasSize(2);   // the fixtures page, then the game's page
        jsonMap(bbc.coverage("g1", "Arsenal", "Manchester City", "2026-11-29T16:30:00Z", true));
        assertThat(asked).as("asked again under 5 minutes later: not yet").hasSize(2);

        now[0] = now[0].plus(Duration.ofMinutes(5));
        pages.put("https://www.bbc.co.uk/sport/football/live/cjr4gwnw4674t", RADIO_PAGE);   // BBC added the commentary
        Map<String, Object> got = jsonMap(bbc.coverage("g1", "Arsenal", "Manchester City", "2026-11-29T16:30:00Z", true));
        assertThat(asked).as("just the game's page this time").hasSize(3);
        assertThat(got).containsEntry("url", "https://www.bbc.co.uk/sport/football/live/cjr4gwnw4674t")
                .containsEntry("station", "BBC Radio 5 Live").containsEntry("kind", "radio");

        now[0] = now[0].plus(Duration.ofMinutes(30));
        assertThat(jsonMap(bbc.coverage("g1", "Arsenal", "Manchester City", "2026-11-29T16:30:00Z", true))).containsEntry("kind", "radio");
        assertThat(asked).as("found: kept, not asked again").hasSize(3);
    }

    @Test
    void aGameBbcDoesntCoverIsGivenUpOnAfter4Checks() {
        List<String> asked = new ArrayList<>();
        BbcScraper bbc = new BbcScraper(url -> { asked.add(url); return url.contains("scores-fixtures") ? FIXTURES : "<p>live text only</p>"; });
        Instant[] now = {Instant.parse("2026-11-29T16:35:00Z")};
        bbc.clock = () -> now[0];
        Map<String, Object> last = null;
        for (int i = 0; i < 10; i++) {
            last = jsonMap(bbc.coverage("g1", "Arsenal", "Manchester City", "2026-11-29T16:30:00Z", true));
            assertThat(last).doesNotContainKey("url");
            now[0] = now[0].plus(Duration.ofMinutes(5));
        }
        assertThat(last).containsEntry("checks", 4).containsEntry("done", true);
        assertThat(asked).as("the fixtures page once, the game's page 4 times").hasSize(5);
    }
}
