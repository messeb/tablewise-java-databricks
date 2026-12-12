package net.messeb.tablewise.infrastructure.sql;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Checks generated SQL before it runs: a single SELECT (or WITH ... SELECT) statement, no
 * statements that change data or settings. The warehouse principal should also have read-only
 * grants; this check is the second line of defence.
 */
public final class ReadOnlySqlGuard {

    private static final Pattern FORBIDDEN = Pattern.compile(
            "\\b(insert|update|delete|merge|drop|create|alter|grant|revoke|truncate|call|copy|put|optimize|vacuum|"
                    + "refresh|replace|set|use|attach|detach|execute|exec|restore|msck|load|unload|install)\\b");

    private ReadOnlySqlGuard() {}

    /** @return the statement without a trailing semicolon or code fences */
    public static String check(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new UnsafeSqlException("Empty SQL");
        }
        String cleaned = sql.trim()
                .replaceAll("^```(?:sql)?\\s*", "")
                .replaceAll("\\s*```$", "")
                .trim();
        while (cleaned.endsWith(";")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        }
        String withoutStrings = cleaned.replaceAll("'(?:[^']|'')*'", "''");
        String lower = withoutStrings.toLowerCase(Locale.ROOT);
        if (lower.contains(";")) {
            throw new UnsafeSqlException("Only one statement is allowed");
        }
        if (lower.contains("--") || lower.contains("/*")) {
            throw new UnsafeSqlException("Comments are not allowed");
        }
        if (!(lower.startsWith("select") || lower.startsWith("with"))) {
            throw new UnsafeSqlException("Only SELECT queries are allowed");
        }
        var matcher = FORBIDDEN.matcher(lower);
        if (matcher.find()) {
            throw new UnsafeSqlException("Keyword not allowed in a read-only query: " + matcher.group(1));
        }
        return cleaned;
    }

    public static class UnsafeSqlException extends IllegalArgumentException {
        public UnsafeSqlException(String message) {
            super(message);
        }
    }
}
