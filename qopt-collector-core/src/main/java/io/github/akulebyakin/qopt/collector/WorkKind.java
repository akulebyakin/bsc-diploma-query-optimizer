package io.github.akulebyakin.qopt.collector;

/**
 * Kind of background work; the first word of the name of its runs (ADR 0086). The platform derives the kind of an
 * endpoint from this word (column {@code endpoint.kind}).
 */
public enum WorkKind {
    /** Temporal activity, one attempt */
    ACTIVITY,
    /** scheduled job, one execution */
    JOB,
    /** Kafka listener, one call (a record or a batch) */
    KAFKA,
    /** RabbitMQ listener, one call */
    RABBIT,
    /** JMS listener, one call */
    JMS,
    /** asynchronous method, one call */
    ASYNC,
    /** anything else, one use of a database connection */
    OTHER
}
