package com.affiliatelink.common;

import ch.qos.logback.classic.Logger;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty("management.opentelemetry.logging.export.otlp.endpoint")
class BusinessLogExport {

    private final Logger logger = (Logger) BusinessTelemetry.LOG;
    private final OpenTelemetryAppender appender = new OpenTelemetryAppender();

    BusinessLogExport(OpenTelemetry openTelemetry) {
        appender.setName("OTLP_BUSINESS");
        appender.setContext(logger.getLoggerContext());
        appender.setCaptureKeyValuePairAttributes(true);
        appender.setOpenTelemetry(openTelemetry);
    }

    @PostConstruct
    void start() {
        appender.start();
        logger.addAppender(appender);
    }

    @PreDestroy
    void stop() {
        logger.detachAppender(appender);
        appender.stop();
    }
}
