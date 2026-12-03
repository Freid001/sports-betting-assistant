package io.github.freid001.sportsbettingassistant.support;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.Sql;

/**
 * Tests' direct SQL (setting rows up, checking what was saved), through JdbcClient as the repositories do: the
 * template's Store.update / query / first are internal now. Values are stored as the app stores them (Sql.values).
 */
public final class Db {

    private Db() {
    }

    public static int update(Store store, String sql, Object... args) {
        return client(store).sql(sql).params(Sql.values(args)).update();
    }

    public static <T> List<T> query(Store store, String sql, Sql.Row<T> row, Object... args) {
        return client(store).sql(sql).params(Sql.values(args)).query(Sql.map(row)).list();
    }

    /** The first row, if there is one and it isn't null. */
    public static <T> Optional<T> first(Store store, String sql, Sql.Row<T> row, Object... args) {
        return Sql.first(query(store, sql, row, args));
    }

    private static JdbcClient client(Store store) {
        return JdbcClient.create(store.dataSource());
    }
}
