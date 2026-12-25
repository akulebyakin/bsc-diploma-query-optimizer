package io.github.akulebyakin.qopt.api.assistant.web;

import io.github.akulebyakin.qopt.api.assistant.service.AssistantViews;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AnswerSources;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantConversation;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantInfo;
import io.github.akulebyakin.qopt.api.assistant.web.dto.AssistantMessage;
import io.github.akulebyakin.qopt.api.assistant.web.dto.MessageExchange;

/** Views of the assistant service to the DTOs of the contract. */
final class AssistantMapper {

    private AssistantMapper() {
    }

    static AssistantInfo info(AssistantViews.Info i) {
        return new AssistantInfo(i.model(), i.fallbackModel(), i.maxMessageLength(), i.historyMessages(),
                i.historyTtlHours(), i.label(), i.promptVersion());
    }

    static AssistantConversation conversation(AssistantViews.Conversation c) {
        return new AssistantConversation(c.id(), c.projectId(), c.problemId(), c.problemType(), c.createdAt(), c.expiresAt(),
                c.messages().stream().map(AssistantMapper::message).toList());
    }

    static MessageExchange exchange(AssistantViews.Exchange e) {
        return new MessageExchange(message(e.question()), message(e.answer()));
    }

    static AssistantMessage message(AssistantViews.Message m) {
        AssistantViews.Sources s = m.sources();
        return new AssistantMessage(m.id(), m.role(), m.text(), m.createdAt(), m.language(), m.label(),
                s == null ? null : new AnswerSources(s.tools(), s.refs(), s.model(), s.fallbackUsed(),
                        s.inputTokens(), s.outputTokens(), s.latencyMs(), s.traceId()),
                m.feedback(), m.containsSql(), m.changesData(), m.template());
    }
}
