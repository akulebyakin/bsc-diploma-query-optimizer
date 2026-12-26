package io.github.akulebyakin.qopt.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ResultDifferenceTest {

    private static final IgnoredFields IGNORED = new IgnoredFields(List.of("created_at"));

    static Map<String, String> response(String json) {
        return JsonFields.digests("response ", List.of(json), IGNORED);
    }

    static ResultDifference between(String old, String changed) {
        return ResultDifference.between(List.of(response(old), response(old)), List.of(response(changed)));
    }

    @Test
    void equalTextsWithOtherOrderOfMembersAreTheSame() {
        assertThat(between("{\"a\":1,\"b\":[1,2]}", "{\"b\":[1,2],\"a\":1}").same()).isTrue();
    }

    @Test
    void namesTheFieldThatDiffers() {
        assertThat(between("{\"types\":[{\"name\":\"cat\"},{\"name\":\"dog\"}]}",
                "{\"types\":[{\"name\":\"cat\"},{\"name\":\"cow\"}]}").differentFields())
                .containsExactly("response types[].name");
    }

    @Test
    void aChangedOrderTypeOrSizeIsADifference() {
        assertThat(between("[1,2]", "[2,1]").same()).isFalse();
        assertThat(between("{\"a\":1}", "{\"a\":\"1\"}").same()).isFalse();
        assertThat(between("{\"a\":[]}", "{\"a\":[[]]}").same()).isFalse();
        assertThat(between("{\"a\":[]}", "{}").differentFields()).containsExactly("response a[]");
        assertThat(between("{\"a\":{}}", "{}").differentFields()).containsExactly("response a");
        assertThat(between("[[1],[2]]", "[[1,2],[]]").same()).isFalse();
        assertThat(between("{\"a\":null}", "{}").same()).isFalse();
    }

    @Test
    void ignoresFieldsByNameInBothSpellings() {
        assertThat(between("{\"createdAt\":1,\"b\":{\"created_at\":1}}", "{\"createdAt\":2,\"b\":{\"created_at\":3}}")
                .same()).isTrue();
    }

    @Test
    void textThatIsNoJsonIsComparedWhole() {
        assertThat(between("<p>1</p>", "<p>1</p>").same()).isTrue();
        assertThat(between("<p>1</p>", "<p>2</p>").same()).isFalse();
    }

    @Test
    void aFieldThatTheOldVersionChangesItselfProvesNothing() {
        ResultDifference d = ResultDifference.between(List.of(response("{\"n\":1,\"m\":1}"), response("{\"n\":2,\"m\":1}")),
                List.of(response("{\"n\":3,\"m\":1}")));
        assertThat(d.same()).isTrue();
        assertThat(d.unstableFields()).containsExactly("response n");
    }

    @Test
    void aFieldThatOnlyTheNewVersionChangesFromRunToRunDiffers() {
        assertThat(ResultDifference.between(List.of(response("{\"n\":1}"), response("{\"n\":1}")),
                List.of(response("{\"n\":1}"), response("{\"n\":2}"))).differentFields()).containsExactly("response n");
    }

    @Test
    void needsACheckedRunOfBoth() {
        assertThatThrownBy(() -> ResultDifference.between(List.of(), List.of(Map.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
