package io.github.freid001.sportsbettingassistant.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.clockworkcastle.quartermaster.AppInfo;
import io.github.clockworkcastle.quartermaster.desktop.DesktopMode;

/** Who the app is (application.yaml's local-app), for the template: its port, address, data, registry and log. */
class DesktopModeTest {

    AppInfo app = AppInfo.load(Map.of());

    @Test
    void theAppIsOnlyForThisComputerOnAnUncommonPortAtSportsbettingLocalhost() {
        assertThat(app.name()).isEqualTo("Sports Betting Assistant");
        assertThat(app.port()).isEqualTo(8517);
        assertThat(DesktopMode.browserUrl(app, 8517)).isIn("http://sportsbetting.localhost:8517/", "http://localhost:8517/");
        assertThat(app.dbFile()).isEqualTo("sports-betting-assistant.db");
        assertThat(app.folder()).isEqualTo("Sports Betting Assistant");
    }

    @Test
    void theRegistryAndTheLogAreUnderIoGithubFreid001AndTheOldPlaceIsMovedAcross() {
        assertThat(app.registryNode()).isEqualTo("io.github.freid001/sportsbettingassistant");
        assertThat(app.oldRegistryNode()).isEqualTo("freid001/sportsbettingassistant");
        assertThat(DesktopMode.logFile(app).toString().replace('\\', '/')).endsWith("/.io.github.freid001/sports-betting-assistant/app.log");
        assertThat(app.about()).contains("github.com/Freid001/sports-betting-assistant");
    }
}
