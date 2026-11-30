package com.sportsbettingassistant.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class DesktopModeTest {

    @Test
    void theAppIsOnlyForThisComputerOnAnUncommonPortAtSportsbettingLocalhost() throws Exception {
        String yaml = Files.readString(Path.of("src/main/resources/application.yaml"));
        assertThat(yaml).as("only this computer can open it").contains("address: 127.0.0.1").contains("port: 8517");
        assertThat(DesktopMode.PORT).isEqualTo(8517);
        assertThat(DesktopMode.url(8517)).isEqualTo("http://127.0.0.1:8517/");   // checked from here
        String was = System.getProperty("os.name");
        try {
            System.setProperty("os.name", "Windows 11");
            assertThat(DesktopMode.browserUrl(8517)).isEqualTo("http://sportsbetting.localhost:8517/");
            System.setProperty("os.name", "Mac OS X");
            assertThat(DesktopMode.browserUrl(8517)).as("Safari: plain localhost").isEqualTo("http://localhost:8517/");
        } finally {
            System.setProperty("os.name", was);
        }
    }

    @Test
    void windowsAndMacHaveAScreenSoBrowseWorksFromAnIdeToo() {
        String was = System.getProperty("os.name");
        try {
            System.setProperty("os.name", "Windows 11");
            assertThat(DesktopMode.hasScreen()).isTrue();
            System.setProperty("os.name", "Mac OS X");
            assertThat(DesktopMode.hasScreen()).isTrue();
        } finally {
            System.setProperty("os.name", was);
        }
    }

    @Test
    void theLogIsUnderFreid001() {
        assertThat(DesktopMode.logFile().toString().replace('\\', '/')).endsWith(".freid001/sports-betting-assistant/app.log");
    }
}
