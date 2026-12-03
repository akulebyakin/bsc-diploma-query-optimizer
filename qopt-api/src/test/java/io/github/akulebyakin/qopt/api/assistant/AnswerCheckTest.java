package io.github.akulebyakin.qopt.api.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.akulebyakin.qopt.api.assistant.service.guard.AnswerCheck;
import org.junit.jupiter.api.Test;

class AnswerCheckTest {

    @Test
    void flagsSqlAdviceAndDataChangingStatementsButNotAnIndex() {
        AnswerCheck.Flags index = AnswerCheck.of("Try this index:\n```sql\nCREATE INDEX i ON owners (last_name);\n```");
        assertThat(index.containsSql()).isTrue();
        assertThat(index.changesData()).isFalse();

        AnswerCheck.Flags drop = AnswerCheck.of("You could run\n  DROP TABLE owners;");
        assertThat(drop.containsSql()).isTrue();
        assertThat(drop.changesData()).isTrue();

        assertThat(AnswerCheck.of("An index lets PostgreSQL select fewer rows.").containsSql()).isFalse();
        assertThat(AnswerCheck.of(null).containsSql()).isFalse();
        assertThat(AnswerCheck.of("create unique index u on t (a)").changesData()).isFalse();
        assertThat(AnswerCheck.of("create table t (a int)").changesData()).isTrue();
    }
}
