package io.github.akulebyakin.qopt.collector;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SqlNormalizerTest {

    private static String n(String sql) {
        return SqlNormalizer.normalize(sql);
    }

    @Test
    void keepsHibernateSqlWithPlaceholdersUnchanged() {
        String sql = "select v1_0.pet_id,v1_0.id,v1_0.visit_date from visits v1_0 where v1_0.pet_id=? offset ? rows";
        assertThat(n(sql)).isEqualTo(sql);
    }

    @Test
    void replacesStringAndNumberLiterals() {
        assertThat(n("select * from owners where last_name = 'Davis' and id = 42 limit 10"))
                .isEqualTo("select * from owners where last_name = ? and id = ? limit 10");
        assertThat(n("select 3.14, .5, 1e10, 2.5E-3, 0x1F from t")).isEqualTo("select ?, ?, ?, ?, ? from t");
        assertThat(n("where x in (1,2,3) and y=-7")).isEqualTo("where x in (?,?,?) and y=-?");
    }

    @Test
    void keepsRowCountsAndTheConstantOfExists() {
        // ADR 0071: part of the statement, not of the data; without them the statement cannot be replayed
        assertThat(n("select a.id from articles a order by a.id desc limit 20 offset 40"))
                .isEqualTo("select a.id from articles a order by a.id desc limit 20 offset 40");
        assertThat(n("select id from t OFFSET 5 ROWS FETCH  FIRST 10 rows only"))
                .isEqualTo("select id from t OFFSET 5 ROWS FETCH  FIRST 10 rows only");
        assertThat(n("select id from t fetch next 3 rows only")).isEqualTo("select id from t fetch next 3 rows only");
        assertThat(n("where exists(select 1 from tags t where t.id = 7)"))
                .isEqualTo("where exists(select 1 from tags t where t.id = ?)");
        assertThat(n("where exists ( select 1 from tags t)")).isEqualTo("where exists ( select 1 from tags t)");
    }

    @Test
    void masksEveryOtherNumberNearThoseKeywords() {
        assertThat(n("select id from t limit 2.5")).isEqualTo("select id from t limit ?");
        assertThat(n("select id from t limit 1e3")).isEqualTo("select id from t limit ?");
        assertThat(n("select id from t limit 10 + 5")).isEqualTo("select id from t limit ? + ?");
        assertThat(n("select id from t limit '10'")).isEqualTo("select id from t limit ?");
        assertThat(n("select id from t where credit_limit = 10")).isEqualTo("select id from t where credit_limit = ?");
        assertThat(n("select daily_limit 10")).isEqualTo("select daily_limit ?");
        assertThat(n("select t.limit 10")).isEqualTo("select t.limit ?");
        assertThat(n("select 1 from t")).isEqualTo("select ? from t");
        assertThat(n("where exists(select 41111 from t)")).isEqualTo("where exists(select ? from t)");
    }

    @Test
    void keepsDigitsInsideIdentifiersAndPositionalParameters() {
        assertThat(n("select t1.col2 from tab3 t1 where t1.a = $1 and t1.b = $12"))
                .isEqualTo("select t1.col2 from tab3 t1 where t1.a = $1 and t1.b = $12");
    }

    @Test
    void handlesEscapedQuotes() {
        assertThat(n("where name = 'O''Brien' and x = 1")).isEqualTo("where name = ? and x = ?");
        assertThat(n("where name = E'it\\'s \\\\ fine' and x = 1")).isEqualTo("where name = ? and x = ?");
        assertThat(n("where a = '' and b = ''''")).isEqualTo("where a = ? and b = ?");
    }

    @Test
    void backslashQuoteInPlainStringMasksToTheEndOfTheStatement() {
        // standard_conforming_strings=off or MySQL: \' is an escape; PostgreSQL default: it closes the string
        String a = n("select * from t where name = 'it\\'s secret' and x = 1");
        assertThat(a).isEqualTo("select * from t where name = ?");
        assertThat(a).doesNotContain("secret").doesNotContain("it").doesNotContain("'");
        String b = n("select * from owners where last_name = 'O\\'Brien' and id = 7");
        assertThat(b).isEqualTo("select * from owners where last_name = ?");
        assertThat(b).doesNotContain("Brien").doesNotContain("7");
        assertThat(n("where a = 'x\\\\' and b = 'secret'")).isEqualTo("where a = ?").doesNotContain("secret");
    }

    @Test
    void hibernateEscapeLiteralKeepsTheFollowingPlaceholders() {
        // PetClinic owner list (bench/petclinic/raw/2026-10-29-linux/spike-sh-hibernate-sql.txt): two JDBC parameters,
        // the pattern and the page size; each needs its own ? after masking (B12 defect, REFUSED verification)
        String list = "select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,o1_0.telephone"
                + " from owners o1_0 where o1_0.last_name like ? escape '\\' fetch first ? rows only";
        assertThat(n(list)).isEqualTo("select o1_0.id,o1_0.address,o1_0.city,o1_0.first_name,o1_0.last_name,"
                + "o1_0.telephone from owners o1_0 where o1_0.last_name like ? escape ? fetch first ? rows only");
        // the count statement ends with the literal; unchanged
        assertThat(n("select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape '\\'"))
                .isEqualTo("select count(o1_0.id) from owners o1_0 where o1_0.last_name like ? escape ?");
        assertThat(n("where a like ? escape '\\' and b like ? escape '\\' offset ? rows"))
                .isEqualTo("where a like ? escape ? and b like ? escape ? offset ? rows");
        assertThat(n("where a like ? escape '\\' and city = 'Madison' limit 5"))
                .isEqualTo("where a like ? escape ? and city = ? limit 5").doesNotContain("Madison");
    }

    @Test
    void backslashQuoteStaysFailClosedWhenTheStandardReadingIsNotTheOnlyCompleteOne() {
        // both readings terminate every literal, with different boundaries
        assertThat(n("select * from t where name = 'a\\'b\\'c' and x = 1")).isEqualTo("select * from t where name = ?");
        // neither reading is complete
        assertThat(n("where a = '\\' and b = 'open")).isEqualTo("where a = ?");
        // an unterminated comment or dollar quote after the literal makes the standard reading incomplete
        assertThat(n("where a like ? escape '\\' /* 'secret")).isEqualTo("where a like ? escape ?");
        assertThat(n("where a like ? escape '\\' and b = $$secret")).isEqualTo("where a like ? escape ?");
    }

    @Test
    void handlesPrefixedStringsAndCasts() {
        assertThat(n("select B'1010', X'1F', N'abc', U&'d\\0061t' from t")).isEqualTo("select ?, ?, ?, ? from t");
        assertThat(n("where created > '2026-01-01'::date")).isEqualTo("where created > ?::date");
    }

    @Test
    void keepsQuotedIdentifiers() {
        assertThat(n("select \"user\".\"e'mail\" from \"user\" where \"user\".id = 5"))
                .isEqualTo("select \"user\".\"e'mail\" from \"user\" where \"user\".id = ?");
    }

    @Test
    void removesComments() {
        assertThat(n("/* load Owner 'secret' */ select 1 -- trailing 'x' 42\nfrom t"))
                .isEqualTo("  select ?  \nfrom t");
        assertThat(n("select /* outer /* nested 7 */ still */ 1")).isEqualTo("select   ?");
    }

    @Test
    void replacesDollarQuotedStrings() {
        assertThat(n("select $$it's 4111$$, $fn$body 'x' $fn$ from t")).isEqualTo("select ?, ? from t");
    }

    @Test
    void identifierEndingInLetterBeforeQuoteIsNotAPrefix() {
        // "type'..." can only appear in malformed SQL, but must still not leak the literal
        assertThat(n("select name'x' from t")).doesNotContain("x'");
    }

    @Test
    void unterminatedLiteralIsReplacedToTheEnd() {
        assertThat(n("select 'secret")).isEqualTo("select ?");
        assertThat(n("select /* secret")).isEqualTo("select  ");
        assertThat(n("select $$secret")).isEqualTo("select ?");
    }

    @Test
    void nullAndEmptyAreReturnedAsIs() {
        assertThat(n(null)).isNull();
        assertThat(n("")).isEmpty();
    }

    /** Hibernate writes them for an empty IN list; masked, they look like a condition that can match rows (ADR 0105). */
    @Test
    void keepsAConditionOfTwoConstants() {
        for (String sql : new String[] {"select o.id from owners o where (1=0)", "select 1 from t where 1 = 1 and a=?",
                "select o.id from owners o where o.city=? and (1=0) order by o.id"}) {
            assertThat(SqlNormalizer.normalize(sql)).as(sql).endsWith(sql.substring(sql.indexOf("where")));
        }
        assertThat(SqlNormalizer.normalize("select id from t where a+1=0 and 1=0+b and 1=05 and 11=0"))
                .isEqualTo("select id from t where a+?=? and ?=?+b and ?=? and ?=?");
    }
}
