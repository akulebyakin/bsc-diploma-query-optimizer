package io.github.akulebyakin.qopt.worker.messaging;

import java.time.Clock;

import io.github.akulebyakin.qopt.commons.events.AnalysisCompleted;
import io.github.akulebyakin.qopt.commons.events.VerificationCompleted;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisObserver;
import io.github.akulebyakin.qopt.worker.verification.VerificationObserver;

import org.springframework.stereotype.Component;

/** Publishes {@code analysis.completed} and {@code verification.completed} once the worker committed the result. */
@Component
class CompletionEvents implements AnalysisObserver, VerificationObserver {

    private final EventPublisher publisher;
    private final Clock clock;

    CompletionEvents(EventPublisher publisher, Clock clock) {
        this.publisher = publisher;
        this.clock = clock;
    }

    @Override
    public void finished(AnalysisObserver.Finished analysis) {
        publisher.publish(AnalysisCompleted.of(clock.instant(), analysis.projectId(), analysis.analysisRunId()));
    }

    @Override
    public void finished(VerificationObserver.Finished verification) {
        publisher.publish(VerificationCompleted.of(clock.instant(), verification.projectId(),
                verification.verificationId(), verification.status()));
    }
}
