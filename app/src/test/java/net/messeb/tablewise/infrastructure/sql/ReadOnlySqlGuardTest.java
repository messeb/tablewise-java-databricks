package net.messeb.tablewise.infrastructure.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.messeb.tablewise.infrastructure.sql.ReadOnlySqlGuard.UnsafeSqlException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class ReadOnlySqlGuardTest {

    @Test
    void acceptsSelectAndStripsFencesAndSemicolon() {
        assertThat(ReadOnlySqlGuard.check("```sql\nSELECT * FROM t WHERE name = 'drop table';\n```"))
                .isEqualTo("SELECT * FROM t WHERE name = 'drop table'");
        assertThat(ReadOnlySqlGuard.check("WITH x AS (SELECT 1 AS a) SELECT a FROM x")).startsWith("WITH");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "DELETE FROM reservations",
        "SELECT 1; DROP TABLE reservations",
        "SELECT * FROM t -- comment",
        "WITH x AS (DELETE FROM t RETURNING *) SELECT * FROM x",
        "UPDATE t SET a = 1",
        "SELECT 1 /* hi */",
        ""
    })
    void rejectsUnsafeStatements(String sql) {
        assertThatThrownBy(() -> ReadOnlySqlGuard.check(sql)).isInstanceOf(UnsafeSqlException.class);
    }
}
