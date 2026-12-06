package io.github.freid001.sportsbettingassistant.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import io.github.freid001.sportsbettingassistant.service.SettingsService;

/**
 * What every page's head needs from the app's settings (the template's PageModel gives the theme and whether it's set
 * up): whether the Stake Bar is shown, and the match page's alerts.
 */
@ControllerAdvice
public class ThemeAdvice {

    private final SettingsService settings;

    public ThemeAdvice(SettingsService settings) {
        this.settings = settings;
    }

    /** Stake Bar on or off: the page head hides the top bar's stake buttons when off. */
    @ModelAttribute("stakeBar")
    public boolean stakeBar() {
        return settings.stakeBar();
    }

    /** The match page's alerts: {animations, sounds} (on unless switched off in Settings). */
    @ModelAttribute("matchAlerts")
    public Map<String, Object> matchAlerts() {
        return Map.of("animations", settings.animations(), "sounds", settings.sounds());
    }
}
