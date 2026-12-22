package com.bulkorder.api.tenancy;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Runs work against one tenant schema. A transaction that is already open for
 * that schema is reused; otherwise a new one starts after the schema is chosen,
 * so the connection is checked out on the right search path.
 */
@Component
public class TenantScope {
    private final TransactionTemplate requiredNew;

    public TenantScope(PlatformTransactionManager manager) {
        this.requiredNew = new TransactionTemplate(manager);
        this.requiredNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void run(String tenantId, Runnable work) {
        call(tenantId, () -> {
            work.run();
            return null;
        });
    }

    public <T> T call(String tenantId, Supplier<T> work) {
        if (TenantContext.active(tenantId) && TransactionSynchronizationManager.isActualTransactionActive()) {
            return work.get();
        }
        String previous = TenantContext.get();
        TenantContext.use(tenantId);
        try {
            return requiredNew.execute(status -> work.get());
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.use(previous);
            }
        }
    }
}
