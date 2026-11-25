package io.github.akulebyakin.qopt.api.testsupport;

import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/**
 * A transaction manager without a resource, for unit tests of services that use {@code TransactionTemplate}: it runs
 * the callbacks, rolls back on exceptions and calls the registered synchronizations (e.g. {@code afterCommit}).
 */
public class NoTransactions extends AbstractPlatformTransactionManager {

    private static final long serialVersionUID = 1L;

    private int commits;
    private int rollbacks;

    @Override
    protected Object doGetTransaction() {
        return new Object();
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        // nothing to begin
    }

    @Override
    protected void doCommit(DefaultTransactionStatus status) {
        commits++;
    }

    @Override
    protected void doRollback(DefaultTransactionStatus status) {
        rollbacks++;
    }

    public int commits() {
        return commits;
    }

    public int rollbacks() {
        return rollbacks;
    }
}
