package pt.klx.learninghub.shared;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Monotonic counter bumped by every write that can change derived results.
 * Read models cache their snapshot against it, so dashboards, AI and exports always agree.
 * Inside a transaction the bump happens after commit, so no reader caches uncommitted state.
 */
@Component
public class DataVersion {

    private final AtomicLong value = new AtomicLong();

    public long get() {
        return value.get();
    }

    public void bump() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    value.incrementAndGet();
                }
            });
        } else {
            value.incrementAndGet();
        }
    }
}
