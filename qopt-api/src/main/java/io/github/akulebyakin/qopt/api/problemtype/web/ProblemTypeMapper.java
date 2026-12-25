package io.github.akulebyakin.qopt.api.problemtype.web;

import java.util.List;

import io.github.akulebyakin.qopt.api.problemtype.service.ProblemTypeCard;
import io.github.akulebyakin.qopt.api.problemtype.web.dto.ProblemTypeExample;
import io.github.akulebyakin.qopt.api.problemtype.web.dto.ProblemTypeInfo;

/** Maps the cards of the catalogue to the contract's DTOs. */
final class ProblemTypeMapper {

    private ProblemTypeMapper() {
    }

    static List<ProblemTypeInfo> toInfos(List<ProblemTypeCard> cards) {
        return cards.stream().map(ProblemTypeMapper::toInfo).toList();
    }

    private static ProblemTypeInfo toInfo(ProblemTypeCard c) {
        return new ProblemTypeInfo(c.type(), c.name(), c.group(), c.description(), example(c.now()),
                example(c.afterFix()), c.foundWhen(), c.fix(), c.fixCode(), c.fixCheck());
    }

    private static ProblemTypeExample example(ProblemTypeCard.Example e) {
        return new ProblemTypeExample(e.label(), e.bars());
    }
}
