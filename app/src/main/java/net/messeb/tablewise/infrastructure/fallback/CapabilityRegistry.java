package net.messeb.tablewise.infrastructure.fallback;

import net.messeb.tablewise.infrastructure.fallback.Capability;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** Remembers, per capability, which provider is configured and which one answered recently. */
@Component
public class CapabilityRegistry {

    private final Map<Capability, Entry> entries = new EnumMap<>(Capability.class);
    private final Clock clock;

    public CapabilityRegistry(Clock clock) {
        this.clock = clock;
    }

    public synchronized void configure(Capability capability, Provider provider, String reason) {
        entries.put(capability, new Entry(provider, reason));
    }

    public synchronized void recordSuccess(Capability capability, Provider provider) {
        Entry e = entry(capability);
        e.lastProvider = provider;
        e.lastCallAt = clock.instant();
        (provider == Provider.DATABRICKS ? e.databricksCalls : e.localCalls).incrementAndGet();
    }

    public synchronized void recordFallback(Capability capability, Throwable error) {
        Entry e = entry(capability);
        e.fallbacks.incrementAndGet();
        e.lastError = summarize(error);
        e.lastErrorAt = clock.instant();
    }

    public synchronized void recordFailure(Capability capability, Throwable error) {
        Entry e = entry(capability);
        e.lastError = summarize(error);
        e.lastErrorAt = clock.instant();
    }

    public synchronized List<CapabilityStatus> snapshot() {
        List<CapabilityStatus> result = new ArrayList<>();
        for (Capability c : Capability.values()) {
            Entry e = entry(c);
            result.add(new CapabilityStatus(c, c.databricksFeature(), e.configured, e.reason, e.lastProvider, e.lastCallAt,
                    e.databricksCalls.get(), e.localCalls.get(), e.fallbacks.get(), e.lastError, e.lastErrorAt));
        }
        return result;
    }

    private Entry entry(Capability capability) {
        return entries.computeIfAbsent(capability, c -> new Entry(Provider.LOCAL, "not configured"));
    }

    private static String summarize(Throwable error) {
        String message = error.getMessage() == null ? "" : ": " + error.getMessage();
        String text = error.getClass().getSimpleName() + message;
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }

    public enum Provider {
        DATABRICKS,
        LOCAL
    }

    public record CapabilityStatus(
            Capability capability,
            String databricksFeature,
            Provider configured,
            String reason,
            Provider lastProvider,
            Instant lastCallAt,
            long databricksCalls,
            long localCalls,
            long fallbacks,
            String lastError,
            Instant lastErrorAt) {}

    private static final class Entry {
        final Provider configured;
        final String reason;
        Provider lastProvider;
        Instant lastCallAt;
        String lastError;
        Instant lastErrorAt;
        final AtomicLong databricksCalls = new AtomicLong();
        final AtomicLong localCalls = new AtomicLong();
        final AtomicLong fallbacks = new AtomicLong();

        Entry(Provider configured, String reason) {
            this.configured = configured;
            this.reason = reason;
        }
    }
}
