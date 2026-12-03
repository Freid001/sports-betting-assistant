package io.github.freid001.sportsbettingassistant.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.RowMapper;

/**
 * Small helpers for the repositories' JdbcClient SQL, so values are stored exactly as they always were:
 * true / false as 1 / 0, times as ISO-8601 text (UTC); and a query's first row, if any (a null row counts as none).
 */
public final class Sql {

    private Sql() {
    }

    /** Reads one row of a query result (a ResultSet at that row). */
    @FunctionalInterface
    public interface Row<T> {
        T read(ResultSet rs) throws SQLException;
    }

    /** The values for a statement's ? parameters, as they're stored: booleans as 1 / 0, Instants as ISO-8601 text. */
    public static Object[] values(Object... args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            out[i] = a instanceof Boolean b ? (b ? 1 : 0) : a instanceof Instant t ? t.toString() : a;
        }
        return out;
    }

    /** A row reader as Spring's RowMapper. */
    public static <T> RowMapper<T> map(Row<T> row) {
        return (rs, rowNum) -> row.read(rs);
    }

    /** The first row, if there is one and it isn't null. */
    public static <T> Optional<T> first(List<T> rows) {
        return rows.isEmpty() ? Optional.empty() : Optional.ofNullable(rows.get(0));
    }
}
