package io.github.akulebyakin.qopt.api.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ChatMessage;
import io.github.akulebyakin.qopt.api.assistant.service.llm.Completion;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmException;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ModelRouter;
import org.junit.jupiter.api.Test;

class ModelRouterTest {

    final List<String> attempts = new ArrayList<>();
    final List<String> fallbacks = new ArrayList<>();
    final ModelRouter.Listener listener = new ModelRouter.Listener() {
        @Override
        public void attempt(String model, String outcome) {
            attempts.add(model + ":" + outcome);
        }

        @Override
        public void fallback(String fromModel, String toModel) {
            fallbacks.add(fromModel + "->" + toModel);
        }
    };

    static ScriptedLlmClient answering(String model) {
        return new ScriptedLlmClient(model, m -> new Completion(model, "ok", List.of(), 1, 1));
    }

    static List<ChatMessage> question() {
        return List.of(ChatMessage.user("q"));
    }

    @Test
    void retriesARetryableFailureOnceThenUsesTheFallback() {
        ScriptedLlmClient primary = answering("p");
        ScriptedLlmClient fallback = answering("f");
        primary.failWith(LlmException.Kind.SERVER);
        ModelRouter.Routed routed = new ModelRouter(primary, Optional.of(fallback), listener)
                .complete(question(), List.of(), false);
        assertThat(routed.fallbackUsed()).isTrue();
        assertThat(routed.client()).isSameAs(fallback);
        assertThat(attempts).containsExactly("p:server", "p:server", "f:ok");
        assertThat(fallbacks).containsExactly("p->f");
    }

    @Test
    void doesNotRetryAClientErrorButFallsBack() {
        ScriptedLlmClient primary = answering("p");
        primary.failWith(LlmException.Kind.CLIENT);
        new ModelRouter(primary, Optional.of(answering("f")), listener).complete(question(), List.of(), false);
        assertThat(attempts).containsExactly("p:client", "f:ok");
    }

    @Test
    void aSucceedingRetryNeedsNoFallback() {
        int[] calls = {0};
        ScriptedLlmClient flaky = new ScriptedLlmClient("p", m -> {
            if (calls[0]++ == 0) {
                throw new LlmException(LlmException.Kind.RATE_LIMITED, "429");
            }
            return new Completion("p", "ok", List.of(), 1, 1);
        });
        ModelRouter.Routed routed = new ModelRouter(flaky, Optional.of(answering("f")), listener)
                .complete(question(), List.of(), false);
        assertThat(routed.fallbackUsed()).isFalse();
        assertThat(fallbacks).isEmpty();
    }

    @Test
    void isUnavailableWhenBothFailOrNoFallbackExists() {
        ScriptedLlmClient primary = answering("p");
        ScriptedLlmClient fallback = answering("f");
        primary.failWith(LlmException.Kind.TIMEOUT);
        fallback.failWith(LlmException.Kind.SERVER);
        assertThatThrownBy(() -> new ModelRouter(primary, Optional.of(fallback), listener)
                .complete(question(), List.of(), false)).isInstanceOf(ModelRouter.Unavailable.class);
        assertThatThrownBy(() -> new ModelRouter(primary, Optional.empty(), listener)
                .complete(question(), List.of(), false)).isInstanceOf(ModelRouter.Unavailable.class);
    }

    @Test
    void staysOnTheFallbackWithinOneMessage() {
        ScriptedLlmClient primary = answering("p");
        ModelRouter.Routed routed = new ModelRouter(primary, Optional.of(answering("f")), listener)
                .complete(question(), List.of(), true);
        assertThat(routed.client().model()).isEqualTo("f");
        assertThat(primary.requests()).isEmpty();
    }

    @Test
    void anEmptyAnswerGoesToTheFallbackOnlyWhenOneExists() {
        ScriptedLlmClient fallback = answering("f");
        Optional<ModelRouter.Routed> routed = new ModelRouter(answering("p"), Optional.of(fallback), listener)
                .fallbackAfterEmptyAnswer(question(), List.of());
        assertThat(routed).hasValueSatisfying(r -> assertThat(r.client()).isSameAs(fallback));
        assertThat(fallbacks).containsExactly("p->f");
        assertThat(new ModelRouter(answering("p"), Optional.empty(), listener)
                .fallbackAfterEmptyAnswer(question(), List.of())).isEmpty();
        fallback.failWith(LlmException.Kind.SERVER);
        assertThatThrownBy(() -> new ModelRouter(answering("p"), Optional.of(fallback), listener)
                .fallbackAfterEmptyAnswer(question(), List.of())).isInstanceOf(ModelRouter.Unavailable.class);
    }
}
