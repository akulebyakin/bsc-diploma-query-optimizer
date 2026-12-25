package io.github.akulebyakin.qopt.api.problemtype.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.ProblemType;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * The catalogue of everything the platform can find (operation {@code listProblemTypes}, ADR 0084), read once from
 * {@value #RESOURCE} of {@code qopt-service-commons}. Every {@link ProblemType} has exactly one card: without it the
 * service does not start and {@code ProblemTypeCatalogTest} fails, so a new check cannot be forgotten here.
 */
@Service
public class ProblemTypeCatalog {

    static final String RESOURCE = "qopt/problem-types.json";

    private final List<ProblemTypeCard> cards;
    private final Map<ProblemType, ProblemTypeCard> byType = new EnumMap<>(ProblemType.class);

    @Autowired
    public ProblemTypeCatalog(JsonMapper json) {
        this(read(json));
    }

    ProblemTypeCatalog(List<ProblemTypeCard> cards) {
        this.cards = List.copyOf(cards);
        for (ProblemTypeCard card : cards) {
            if (byType.put(card.type(), card) != null) {
                throw new IllegalStateException(RESOURCE + " has two cards of " + card.type());
            }
        }
        for (ProblemType type : ProblemType.values()) {
            if (!byType.containsKey(type)) {
                throw new IllegalStateException(RESOURCE + " has no card of " + type);
            }
        }
    }

    /** All cards in the order of the file, which keeps the cards of a group together. */
    public List<ProblemTypeCard> list() {
        return cards;
    }

    public ProblemTypeCard get(ProblemType type) {
        return byType.get(type);
    }

    private static List<ProblemTypeCard> read(JsonMapper json) {
        try (InputStream in = ProblemTypeCatalog.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("resource " + RESOURCE + " is missing");
            }
            return json.readValue(in, new TypeReference<List<ProblemTypeCard>>() { });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
