package com.affiliatelink.common;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class BusinessTelemetry {

    public static final Logger LOG = LoggerFactory.getLogger("affiliate.business");

    private BusinessTelemetry() {
    }

    public static void countAfterCommit(MeterRegistry meters, String name, String tag, String value) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            meters.counter(name, tag, value).increment();
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                meters.counter(name, tag, value).increment();
            }
        });
    }
}
