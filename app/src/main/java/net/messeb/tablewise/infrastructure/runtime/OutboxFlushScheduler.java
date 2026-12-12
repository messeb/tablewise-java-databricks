package net.messeb.tablewise.infrastructure.runtime;

import net.messeb.tablewise.application.publishing.PublishToLandingZone;
import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Flushes the outbox to the landing zone on a fixed delay. */
@Component
class OutboxFlushScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxFlushScheduler.class);

    private final PublishToLandingZone publishing;
    private final boolean enabled;

    OutboxFlushScheduler(PublishToLandingZone publishing, TablewiseProperties properties) {
        this.publishing = publishing;
        this.enabled = properties.events().publishEnabled();
    }

    @Scheduled(initialDelayString = "${tablewise.events.flush-interval:30s}", fixedDelayString = "${tablewise.events.flush-interval:30s}")
    void flush() {
        if (!enabled) return;
        try {
            publishing.flushOutbox();
        } catch (RuntimeException e) {
            log.warn("Outbox flush failed, will retry: {}", e.getMessage());
        }
    }
}
