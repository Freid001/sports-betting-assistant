package io.github.freid001.sportsbettingassistant.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.freid001.localapp.AppInfo;
import io.github.freid001.localapp.model.NavItem;
import io.github.freid001.sportsbettingassistant.config.BettingUi;

class HomeControllerTest {

    @Test
    void theAppsPagesAreBetsFootballAndHorseRacingAndItOpensAtFootball() {
        HomeController home = new HomeController();
        assertThat(home.bets()).isEqualTo("betting/bets");
        assertThat(home.horseRacing()).isEqualTo("betting/horse-racing");
        BettingUi ui = new BettingUi();
        assertThat(List.of(ui.betsLink(), ui.footballLink(), ui.horseRacingLink()).stream().map(NavItem::label))
                .containsExactly("Bets", "Football", "Horse Racing");
        assertThat(AppInfo.load(Map.of()).home()).isEqualTo("/football");   // "/" once set up (the template's)
    }
}
