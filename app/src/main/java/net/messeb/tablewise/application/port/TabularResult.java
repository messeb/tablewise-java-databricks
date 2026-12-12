package net.messeb.tablewise.application.port;

import java.util.List;

/** A small query result for display: column names and rows of values. */
public record TabularResult(List<String> columns, List<List<Object>> rows, String sql) {

    public static TabularResult empty(String sql) {
        return new TabularResult(List.of(), List.of(), sql);
    }
}
