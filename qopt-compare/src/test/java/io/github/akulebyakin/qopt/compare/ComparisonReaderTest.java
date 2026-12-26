package io.github.akulebyakin.qopt.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ComparisonReaderTest {

    static String document(String trigger, String more) {
        return """
                {"schemaVersion":1,"before":{"image":"shop:1"},"after":{"image":"shop:2"},"snapshotFile":"shop.dump",
                 "trigger":%s,"measure":"POST /orders/{id}/ship"%s}""".formatted(trigger, more);
    }

    @Test
    void fillsInTheDefaults() throws Exception {
        Comparison c = ComparisonReader.read(document("{\"type\":\"command\",\"command\":[\"./run-test.sh\",\"Ship\"]}", ""));

        assertThat(c.trigger()).isEqualTo(new Trigger.Command(java.util.List.of("./run-test.sh", "Ship")));
        assertThat(c.warmupRuns()).isEqualTo(10);
        assertThat(c.measuredRuns()).isEqualTo(30);
        assertThat(c.minRunMs()).isEqualTo(200);
        assertThat(c.checkedRuns()).isEqualTo(3);
        assertThat(c.resetDatabase()).isTrue();
        assertThat(c.timeout()).isEqualTo(Duration.ofMinutes(1));
        assertThat(c.application().port()).isEqualTo(8080);
        assertThat(c.application().readyPath()).isEqualTo("/actuator/health");
        assertThat(c.kafka()).isNull();
        assertThat(c.sha256()).hasSize(64);
    }

    @Test
    void readsServicesKafkaAndContainers() throws Exception {
        Comparison c = ComparisonReader.read(document(
                "{\"type\":\"message\",\"topic\":\"orders\",\"value\":{\"id\":1}}", """
                ,"services":[{"method":"POST","path":"/mail/*","status":202,"body":{"ok":true},"delayMs":30}],
                "kafka":{"outgoingTopics":["shipped"]},
                "containers":[{"name":"redis","image":"redis:8.2"}]"""));

        assertThat(c.trigger()).isEqualTo(new Trigger.Message("orders", null, "{\"id\":1}"));
        assertThat(c.services()).containsExactly(
                new Comparison.FakeService("POST", "/mail/*", 202, "{\"ok\":true}", Duration.ofMillis(30)));
        assertThat(c.services().get(0).answers("POST", "/mail/42")).isTrue();
        assertThat(c.services().get(0).answers("GET", "/mail/42")).isFalse();
        assertThat(c.services().get(0).answers("POST", "/sms")).isFalse();
        assertThat(c.kafka().outgoingTopics()).containsExactly("shipped");
        assertThat(c.containers()).extracting(Comparison.Support::name).containsExactly("redis");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            ",\"measuredRuns\":5",
            ",\"checkedRuns\":50",
            ",\"warmup\":5",
            ",\"services\":[{\"path\":\"/a\",\"delayMs\":0}]",
            ",\"snapshotFile\":\"../shop.dump\""})
    void refusesWhatCannotGiveAFairTest(String more) {
        assertThatThrownBy(() -> ComparisonReader.read(document("{\"type\":\"schedule\"}", more)))
                .isInstanceOf(InvalidComparisonException.class);
    }

    @Test
    void refusesAMessageWithoutABroker() {
        assertThatThrownBy(() -> ComparisonReader.read(
                document("{\"type\":\"message\",\"topic\":\"orders\",\"value\":1}", "")))
                .isInstanceOf(InvalidComparisonException.class).hasMessageContaining("kafka");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[]", "{}"})
    void refusesWhatIsNoComparison(String text) {
        assertThatThrownBy(() -> ComparisonReader.read(text)).isInstanceOf(InvalidComparisonException.class);
    }
}
