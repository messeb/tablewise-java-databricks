package net.messeb.tablewise.application.port;

import java.util.List;
import net.messeb.tablewise.domain.knowledge.KnowledgeChunk;
import net.messeb.tablewise.domain.restaurant.Restaurant;

/**
 * Where data leaves the service for the lakehouse. Databricks: a Unity Catalog volume read by Auto
 * Loader and the jobs. Local: a directory with the same layout.
 */
public interface LandingZone {

    /** Writes one batch of serialized events as a new NDJSON file; returns its location. */
    String appendEvents(String stream, List<String> payloads);

    PublishResult publishRestaurants(List<Restaurant> restaurants);

    PublishResult publishKnowledge(List<KnowledgeChunk> chunks);

    List<FileEntry> list(String directory);

    record PublishResult(String location, long records) {}

    record FileEntry(String path, boolean directory, Long size) {}
}
