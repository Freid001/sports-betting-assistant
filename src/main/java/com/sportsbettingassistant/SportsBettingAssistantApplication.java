package com.sportsbettingassistant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.sportsbettingassistant.desktop.DesktopMode;

@SpringBootApplication
@EnableScheduling
public class SportsBettingAssistantApplication {

    /**
     * Starts the app. From its jar (double-clicked, or the .exe made from it) it runs as a desktop program: see
     * DesktopMode (opens the browser, icon by the clock, a second start just opens the browser).
     */
    public static void main(String[] args) {
        boolean desktop = DesktopMode.isDesktop(SportsBettingAssistantApplication.class);
        int port = Integer.getInteger("server.port", DesktopMode.PORT);
        if (desktop) {
            DesktopMode.logToFile();
            if (DesktopMode.alreadyRunning(port)) {
                DesktopMode.openBrowser(DesktopMode.browserUrl(port));   // a second start: the running one
                return;
            }
        }
        SpringApplication app = new SpringApplication(SportsBettingAssistantApplication.class);
        // the screen: the icon by the clock (desktop) and Storage's Browse… file window (also when run from an IDE)
        app.setHeadless(!(desktop || DesktopMode.hasScreen()));
        try {
            ConfigurableApplicationContext context = app.run(args);
            if (desktop) {
                DesktopMode.started(context);
            }
        } catch (RuntimeException e) {
            if (!desktop) {
                throw e;
            }
            DesktopMode.failed(e, port);
        }
    }
}
