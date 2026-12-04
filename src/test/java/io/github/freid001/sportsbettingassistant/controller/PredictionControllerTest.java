package io.github.freid001.sportsbettingassistant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.PredictionRepository;
import io.github.freid001.sportsbettingassistant.support.TempStore;

import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;

/** The prediction log comes a page at a time (D21): {"data": {"items", "totalItems", ..., "totalPages"}}. */
class PredictionControllerTest {

    @TempDir
    Path tmp;
    Store store;
    PredictionController controller;

    @BeforeEach
    void setUp() {
        store = TempStore.in(tmp);
        controller = new PredictionController(new PredictionRepository(store));
    }

    @AfterEach
    void stop() {
        store.close();
    }

    @Test
    void anEmptyLogIsOnePageOfNothing() {
        assertThat(json(controller.all(1, 500))).isEqualTo(
                "{\"data\":{\"items\":[],\"totalItems\":0,\"itemsPerPage\":500,\"pageIndex\":1,\"totalPages\":1}}");
    }

    @Test
    void aPageOutOfRangeIsRefused() {
        assertThatThrownBy(() -> controller.all(0, 50)).isInstanceOf(IllegalArgumentException.class);     // 400
        assertThatThrownBy(() -> controller.all(1, 501)).isInstanceOf(IllegalArgumentException.class);
    }
}
