package io.github.freid001.sportsbettingassistant.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.clockworkcastle.quartermaster.model.NavItem;
import io.github.clockworkcastle.quartermaster.model.UiSlot;

/**
 * The app's pieces in the template's pages (templates/betting/*.html): its pages in the top bar, the Stake bar on its
 * right, its rows in Settings' General card, its APIs card (keys, Odds Data, Live Data, usage), the words on Setup's
 * API Keys step, the boxes in the Clear / Reset / Delete pop-ups, and its scripts.
 */
@Configuration
public class BettingUi {

    @Bean public NavItem betsLink() { return new NavItem("Bets", "/bets", 10); }
    @Bean public NavItem footballLink() { return new NavItem("Football", "/football", 20); }
    @Bean public NavItem horseRacingLink() { return new NavItem("Horse Racing", "/horse-racing", 30); }

    /** Every page: the app's styles, the Stake Bar and match alert settings, its favicon. */
    @Bean public UiSlot head() { return new UiSlot("head", "betting/page", "head", 10); }
    /** The top bar's right: the £ stake buttons (pages that use them put them here). */
    @Bean public UiSlot navStake() { return new UiSlot("navEnd", "betting/page", "navStake", 10); }

    /** Settings' General card and Setup's first step: Stake Bar, Animations, Sounds, Try them. */
    @Bean public UiSlot generalRows() { return new UiSlot("generalRows", "betting/settings", "generalRows", 10); }
    /** Settings: the APIs card (API Keys, Odds Data, Live Data, and each API's usage) in place of the template's. */
    @Bean public UiSlot apisCard() { return new UiSlot("keysCard", "betting/settings", "apisCard", 10); }
    /** Setup's API Keys step: which keys and what for. */
    @Bean public UiSlot keysIntro() { return new UiSlot("keysIntro", "betting/settings", "keysIntro", 10); }
    @Bean public UiSlot resetBoxes() { return new UiSlot("resetBoxes", "betting/settings", "resetBoxes", 10); }
    @Bean public UiSlot clearBoxes() { return new UiSlot("clearBoxes", "betting/settings", "clearBoxes", 10); }
    @Bean public UiSlot deleteBoxes() { return new UiSlot("deleteBoxes", "betting/settings", "deleteBoxes", 10); }
    /** Setup and Settings: the app's scripts (settings-page.js) and its Favourites pop-up. */
    @Bean public UiSlot pageEnd() { return new UiSlot("pageEnd", "betting/settings", "pageEnd", 10); }
}
