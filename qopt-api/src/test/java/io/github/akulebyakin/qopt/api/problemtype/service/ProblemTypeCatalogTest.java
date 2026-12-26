package io.github.akulebyakin.qopt.api.problemtype.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;

class ProblemTypeCatalogTest {

    private final ProblemTypeCatalog catalog = new ProblemTypeCatalog(JsonMapper.builder().build());

    /** Fails when a check is added without its card in qopt/problem-types.json (docs/checks/README.md, section 5). */
    @Test
    void everyKindOfProblemHasOneCompleteCard() {
        assertThat(catalog.list()).extracting(ProblemTypeCard::type).containsExactlyInAnyOrder(ProblemType.values());
        assertThat(catalog.list()).allSatisfy(card -> {
            assertThat(List.of(card.name(), card.group(), card.description(), card.foundWhen(), card.fix(),
                    card.fixCheck(), card.now().label(), card.afterFix().label())).noneMatch(String::isBlank);
            assertThat(card.now().bars()).isNotEmpty().allMatch(length -> length > 0);
            assertThat(card.afterFix().bars()).isNotEmpty().allMatch(length -> length > 0);
            assertThat(catalog.get(card.type())).isSameAs(card);
        });
    }

    @Test
    void theCardsOfAGroupStandTogether() {
        List<String> groups = new ArrayList<>();
        catalog.list().forEach(card -> {
            if (groups.isEmpty() || !groups.getLast().equals(card.group())) {
                groups.add(card.group());
            }
        });
        assertThat(groups).doesNotHaveDuplicates();
    }

    @Test
    void aMissingOrRepeatedCardStopsTheStart() {
        List<ProblemTypeCard> cards = catalog.list();
        List<ProblemTypeCard> missing = cards.subList(1, cards.size());
        List<ProblemTypeCard> twice = new ArrayList<>(cards);
        twice.add(cards.getFirst());

        assertThatThrownBy(() -> new ProblemTypeCatalog(missing)).hasMessageContaining("no card of N_PLUS_ONE");
        assertThatThrownBy(() -> new ProblemTypeCatalog(twice)).hasMessageContaining("two cards of N_PLUS_ONE");
    }
}
