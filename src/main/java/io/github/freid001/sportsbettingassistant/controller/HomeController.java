package io.github.freid001.sportsbettingassistant.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The Bets and Horse Racing pages. "/" is the template's: Football once set up (application.yaml's local-app.home),
 * else Setup; until then the template's SetupGate sends these pages to Setup too.
 */
@Controller
public class HomeController {

    /** Bets: every recommended bet across the upcoming games. */
    @GetMapping("/bets")
    public String bets() {
        return "betting/bets";
    }

    @GetMapping("/horse-racing")
    public String horseRacing() {
        return "betting/horse-racing";
    }
}
