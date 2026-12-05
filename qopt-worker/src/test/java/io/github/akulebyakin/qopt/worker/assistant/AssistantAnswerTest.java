package io.github.akulebyakin.qopt.worker.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;

/** The answer format and the safety checks before an assistant candidate is stored (ADR 0027). */
class AssistantAnswerTest {

    static final JsonMapper JSON = JsonMapper.builder().build();

    static AssistantAnswer check(String text) {
        return AssistantAnswer.check(text, "public", "owners", JSON);
    }

    @Test
    void aWellFormedAnswerWithSafeCandidatesIsUsed() {
        AssistantAnswer a = check("""
                {"explanation": "The LIKE prefix search cannot use the default B-tree index. Use a pattern index.",
                 "candidates": [
                   {"kind": "CREATE_INDEX", "sql": "CREATE INDEX owners_ln ON public.owners (last_name text_pattern_ops)"},
                   {"kind": "QUERY_REWRITE", "sql": "select o.id from owners o where o.last_name >= ? and o.last_name < ?"}]}""");
        assertThat(a.outcome()).isEqualTo(AssistantAnswer.USED);
        assertThat(a.candidates()).extracting(AssistantAnswer.Candidate::kind)
                .containsExactly("CREATE_INDEX", "QUERY_REWRITE");
        assertThat(a.explanation()).startsWith("The LIKE prefix search");
    }

    @Test
    void anAnswerWithoutCandidatesIsUsedForItsExplanation() {
        assertThat(check("{\"explanation\": \"No change helps.\", \"candidates\": []}").outcome())
                .isEqualTo(AssistantAnswer.USED);
    }

    @Test
    void answersInAnotherShapeAreInvalid() {
        assertThat(check("Sure! Here is my answer").outcome()).isEqualTo(AssistantAnswer.INVALID);
        assertThat(check("[]").note()).contains("object");
        assertThat(check("{\"explanation\": \"x\", \"candidates\": [], \"confidence\": 0.9}").note())
                .contains("confidence");
        assertThat(check("{\"explanation\": \" \", \"candidates\": []}").outcome()).isEqualTo(AssistantAnswer.INVALID);
        assertThat(check("{\"explanation\": \"x\", \"candidates\": [{}, {}, {}, {}]}").note()).contains("at most 3");
        assertThat(check("{\"explanation\": \"x\", \"candidates\": [{\"kind\": \"VACUUM\", \"sql\": \"vacuum\"}]}")
                .note()).contains("VACUUM");
        assertThat(check("{\"explanation\": \"x\", \"candidates\": [{\"kind\": \"CREATE_INDEX\"}]}").outcome())
                .isEqualTo(AssistantAnswer.INVALID);
    }

    @Test
    void candidatesThatCouldChangeDataOrOtherTablesAreUnsafeAndTheAnswerIsNotUsed() {
        assertThat(unsafe("CREATE_INDEX", "create index i on pets (name)")).contains("scanned table public.owners");
        assertThat(unsafe("CREATE_INDEX", "create index i on audit.owners (city)")).contains("scanned table");
        assertThat(unsafe("CREATE_INDEX", "create index i on owners (city); drop table owners"))
                .contains("single statement");
        assertThat(unsafe("CREATE_INDEX", "alter table owners add column x int")).contains("CREATE INDEX");
        assertThat(unsafe("QUERY_REWRITE", "delete from owners where id = ?")).contains("SELECT");
        assertThat(unsafe("QUERY_REWRITE", "with gone as (delete from owners returning id) select id from gone"))
                .contains("DELETE");
        assertThat(unsafe("QUERY_REWRITE", "select 1; select 2")).contains("single statement");
    }

    @Test
    void wordsInsideStringLiteralsAndQuotedNamesOfTheTableAreAccepted() {
        assertThat(check("""
                {"explanation": "x", "candidates": [
                  {"kind": "QUERY_REWRITE", "sql": "select o.id from owners o where o.note <> 'delete me'"},
                  {"kind": "CREATE_INDEX", "sql": "CREATE UNIQUE INDEX IF NOT EXISTS \\"i\\" ON \\"public\\".\\"owners\\" USING btree (id)"}]}""")
                .outcome()).isEqualTo(AssistantAnswer.USED);
    }

    @Test
    void aRewriteWithOneLongRunOfLiteralCharactersIsCheckedWithoutStackOverflow() {
        // SonarQube java:S5998 on main (CI run 47006614567): the literal pattern recursed once per character; here
        // the literal is one run of 9,940 characters without quotes, then a doubled quote
        String literal = "x".repeat(AssistantAnswer.MAX_SQL - 60) + "''y";
        String sql = "select o.id from owners o where o.note <> '" + literal + "'";
        assertThat(sql).hasSizeLessThanOrEqualTo(AssistantAnswer.MAX_SQL);
        AssistantAnswer a = check("{\"explanation\": \"x\", \"candidates\": [{\"kind\": \"QUERY_REWRITE\", \"sql\": "
                + JSON.writeValueAsString(sql) + "}]}");
        assertThat(a.outcome()).isEqualTo(AssistantAnswer.USED);
        String shorter = "x".repeat(AssistantAnswer.MAX_SQL - 100);
        assertThat(unsafe("QUERY_REWRITE", "select o.id from owners o where o.note <> '" + shorter + "' or o.id in "
                + "(select id from owners for update)")).contains("UPDATE");
    }

    @Test
    void aRewriteWithALiteralOfTheMaximumLengthIsCheckedWithoutAStackOverflow() {
        // the literal is replaced before the check for writing keywords; a regular expression that recurses once per
        // character of the literal could overflow the stack here (Sonar java:S5998)
        String sql = "select o.id from owners o where o.note <> '" + "it''s ".repeat(1_600) + "'";
        assertThat(sql.length()).isLessThanOrEqualTo(AssistantAnswer.MAX_SQL);
        assertThat(check("{\"explanation\": \"x\", \"candidates\": [{\"kind\": \"QUERY_REWRITE\", \"sql\": "
                + JSON.writeValueAsString(sql) + "}]}").outcome()).isEqualTo(AssistantAnswer.USED);
    }

    private static String unsafe(String kind, String sql) {
        AssistantAnswer a = check("{\"explanation\": \"x\", \"candidates\": [{\"kind\": \"" + kind + "\", \"sql\": "
                + JSON.writeValueAsString(sql) + "}]}");
        assertThat(a.outcome()).isEqualTo(AssistantAnswer.UNSAFE);
        assertThat(a.candidates()).isEmpty();
        return a.note();
    }
}
