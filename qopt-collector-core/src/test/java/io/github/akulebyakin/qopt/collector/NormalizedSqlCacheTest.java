package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NormalizedSqlCacheTest {

    private final NormalizedSqlCache cache = new NormalizedSqlCache();

    @Test
    void returnsTheNormalizedTextOnceComputed() {
        String sql = "select * from owners where last_name = 'Smith' and id = ?";

        String first = cache.normalize(sql);

        assertThat(first).isEqualTo(SqlNormalizer.normalize(sql)).doesNotContain("Smith");
        assertThat(cache.normalize(new String(sql))).isSameAs(first);
        assertThat(cache.size()).isEqualTo(1);
    }

    @Test
    void staysBoundedAndCorrectWhenEveryTextIsDifferent() {
        for (int i = 0; i < NormalizedSqlCache.MAX_ENTRIES + 50; i++) {
            assertThat(cache.normalize("select name from item where id = " + i))
                    .isEqualTo("select name from item where id = ?");
        }

        assertThat(cache.size()).isEqualTo(NormalizedSqlCache.MAX_ENTRIES);
    }

    @Test
    void doesNotKeepAVeryLongText() {
        String sql = "select '" + "x".repeat(NormalizedSqlCache.MAX_LENGTH) + "'";

        assertThat(cache.normalize(sql)).isEqualTo("select ?");
        assertThat(cache.size()).isZero();
    }
}
