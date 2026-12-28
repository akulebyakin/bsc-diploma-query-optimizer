package io.github.akulebyakin.qopt.api.suggestion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import io.github.akulebyakin.qopt.api.suggestion.persistence.BatchWriteRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.IndexRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.OrmFixRecommendation;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RecommendationEntity;
import io.github.akulebyakin.qopt.api.suggestion.persistence.RewriteRecommendation;
import io.github.akulebyakin.qopt.commons.suggestion.OrmChange;

import org.junit.jupiter.api.Test;

class SuggestionChangesTest {

    @Test
    void indexChangeIsTheDdlAndTheDiffAddsIt() {
        IndexRecommendation index = mock(IndexRecommendation.class);
        when(index.getIndexDdl()).thenReturn("CREATE INDEX i ON t (c);");

        assertThat(SuggestionChanges.change(index)).isEqualTo("CREATE INDEX i ON t (c);");
        assertThat(SuggestionChanges.diff(index)).isEqualTo("+CREATE INDEX i ON t (c);");
        assertThat(SuggestionChanges.expectedEffect(index)).isNull();
    }

    @Test
    void rewriteDiffRemovesEveryLineOfTheOldQueryAndAddsTheNewOne() {
        RewriteRecommendation rewrite = mock(RewriteRecommendation.class);
        when(rewrite.getBeforeSql()).thenReturn("select *\nfrom t\n");
        when(rewrite.getRewrittenSql()).thenReturn("select id from t");
        when(rewrite.getExplanation()).thenReturn("fewer columns");

        assertThat(SuggestionChanges.change(rewrite)).isEqualTo("select id from t");
        assertThat(SuggestionChanges.diff(rewrite)).isEqualTo("-select *\n-from t\n+select id from t");
        assertThat(SuggestionChanges.expectedEffect(rewrite)).isEqualTo("fewer columns");
    }

    @Test
    void ormChangeFallsBackFromSnippetToIndexToTemplateToSummary() {
        OrmFixRecommendation orm = mock(OrmFixRecommendation.class);
        when(orm.getOrmChanges()).thenReturn(List.of(new OrmChange("BATCH_SIZE", " ", "@BatchSize(size = 20)")));
        assertThat(SuggestionChanges.change(orm)).isEqualTo("@BatchSize(size = 20)");

        when(orm.getOrmChanges()).thenReturn(List.of(new OrmChange("FETCH", "Owner.pets", null)));
        when(orm.getSupportingIndexDdl()).thenReturn("CREATE INDEX x ON pets (owner_id)");
        assertThat(SuggestionChanges.change(orm)).isEqualTo("CREATE INDEX x ON pets (owner_id)");

        when(orm.getSupportingIndexDdl()).thenReturn(null);
        when(orm.getAfterSqlTemplate()).thenReturn("select ... where owner_id = any(?)");
        assertThat(SuggestionChanges.change(orm)).isEqualTo("select ... where owner_id = any(?)");

        when(orm.getAfterSqlTemplate()).thenReturn(null);
        when(orm.getSummary()).thenReturn("Fetch pets with owners");
        assertThat(SuggestionChanges.change(orm)).isEqualTo("Fetch pets with owners");
        assertThat(SuggestionChanges.diff(orm)).isEmpty();
    }

    @Test
    void batchWriteChangeIsTheBatchSizeSetting() {
        BatchWriteRecommendation batch = mock(BatchWriteRecommendation.class);
        when(batch.getBatchRows()).thenReturn(12);

        assertThat(SuggestionChanges.change(batch)).isEqualTo("hibernate.jdbc.batch_size=12");
        assertThat(SuggestionChanges.diff(batch)).isEqualTo("""
                +hibernate.jdbc.batch_size=12
                +// or for this place only:
                +session.setJdbcBatchSize(12);""");
    }

    @Test
    void unknownKindShowsItsSummary() {
        RecommendationEntity other = mock(RecommendationEntity.class);
        when(other.getSummary()).thenReturn("Something");

        assertThat(SuggestionChanges.change(other)).isEqualTo("Something");
        assertThat(SuggestionChanges.diff(other)).isEmpty();
    }
}
