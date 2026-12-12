package net.messeb.tablewise.application.publishing;

import java.lang.System.Logger.Level;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.port.EventOutbox;
import net.messeb.tablewise.application.port.LandingZone;
import net.messeb.tablewise.application.port.LandingZone.FileEntry;
import net.messeb.tablewise.application.port.LandingZone.PublishResult;
import net.messeb.tablewise.domain.knowledge.KnowledgeRepository;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;

/**
 * Ships outbox events and reference data to the landing zone (a Unity Catalog volume on
 * Databricks), where Auto Loader and the jobs pick them up.
 */
@UseCase
public class PublishToLandingZone {

    private static final System.Logger LOG = System.getLogger(PublishToLandingZone.class.getName());

    private final EventOutbox outbox;
    private final LandingZone landingZone;
    private final RestaurantRepository restaurants;
    private final KnowledgeRepository knowledge;
    private final PublishingSettings settings;
    private final Clock clock;

    public PublishToLandingZone(EventOutbox outbox, LandingZone landingZone, RestaurantRepository restaurants,
            KnowledgeRepository knowledge, PublishingSettings settings, Clock clock) {
        this.outbox = outbox;
        this.landingZone = landingZone;
        this.restaurants = restaurants;
        this.knowledge = knowledge;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Writes pending events, one file per stream and batch. Events are marked published only after
     * the file is written, so delivery is at least once (the pipeline deduplicates by key).
     *
     * @return number of events written per stream
     */
    public synchronized Map<String, Integer> flushOutbox() {
        Map<String, Integer> written = new LinkedHashMap<>();
        for (String stream : EventOutbox.STREAMS) {
            List<EventOutbox.Entry> batch = outbox.pending(stream, settings.batchSize());
            if (!batch.isEmpty()) {
                String location = landingZone.appendEvents(stream, batch.stream().map(EventOutbox.Entry::payload).toList());
                outbox.markPublished(batch.stream().map(EventOutbox.Entry::id).toList(), clock.instant());
                LOG.log(Level.INFO, "Published {0} {1} to {2}", batch.size(), stream, location);
            }
            written.put(stream, batch.size());
        }
        return written;
    }

    public PublishResult publishRestaurants() {
        return landingZone.publishRestaurants(restaurants.findAll());
    }

    public PublishResult publishKnowledge() {
        return landingZone.publishKnowledge(knowledge.findAll());
    }

    public List<FileEntry> browse(String directory) {
        return landingZone.list(directory == null ? "" : directory);
    }
}
