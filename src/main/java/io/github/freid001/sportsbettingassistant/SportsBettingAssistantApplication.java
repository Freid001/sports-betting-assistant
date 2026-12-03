package io.github.freid001.sportsbettingassistant;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

import io.github.clockworkcastle.quartermaster.LocalApp;

/**
 * Sports Betting Assistant, built on the Java Local App Template (io.github.clockworkcastle:quartermaster): the
 * template gives it Setup, Settings, Storage, API keys, themes and the desktop start; this app adds its pages and
 * pieces (see BettingUi, BettingSchema, the settings package).
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan   // application.yaml's settings, typed (the config package)
public class SportsBettingAssistantApplication {

    /** Starts the app. From its jar (double-clicked, or the .exe made from it) it runs as a desktop program. */
    public static void main(String[] args) {
        LocalApp.run(SportsBettingAssistantApplication.class, args);
    }
}
