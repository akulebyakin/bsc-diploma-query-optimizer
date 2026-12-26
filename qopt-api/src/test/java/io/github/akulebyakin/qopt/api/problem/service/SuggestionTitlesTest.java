package io.github.akulebyakin.qopt.api.problem.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SuggestionTitlesTest {

    @Test
    void anNPlusOneFixIsNamedByWhatItDoes() {
        assertThat(SuggestionTitles.of("N+1 on purchase_order -> order_line.order_id: up to 20 statements per request at"
                + " ShopService.latestOrders():39; batch the loads with @BatchSize(size = 32) on the order_line"
                + " collection")).isEqualTo("Load order_line in batches");
        assertThat(SuggestionTitles.of("N+1 on ? -> review.product_id: up to 12 aggregate queries per request at"
                + " unknown location; read all values with one query and GROUP BY product_id"))
                .isEqualTo("Read the review values with one query");
    }

    @Test
    void everyOtherSummaryStays() {
        assertThat(SuggestionTitles.of("Add an index on customer.email")).isEqualTo("Add an index on customer.email");
        assertThat(SuggestionTitles.of("N+1 on owners")).isEqualTo("N+1 on owners");
        assertThat(SuggestionTitles.of(null)).isNull();
    }
}
