package net.messeb.tablewise.infrastructure.landing;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.messeb.tablewise.application.port.LandingZone;
import net.messeb.tablewise.domain.knowledge.KnowledgeChunk;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.infrastructure.persistence.EventJson;

/**
 * Landing zone as NDJSON files in a {@link FileStorage} (Unity Catalog volume or local directory).
 * Folder layout and field names are the contract with the Databricks pipeline and jobs.
 */
public class NdjsonLandingZone implements LandingZone {

    static final String RESTAURANTS_FILE = "restaurants/restaurants.json";
    static final String KNOWLEDGE_FILE = "knowledge/knowledge_chunks.json";

    private final FileStorage files;
    private final Clock clock;

    public NdjsonLandingZone(FileStorage files, Clock clock) {
        this.files = files;
        this.clock = clock;
    }

    @Override
    public String appendEvents(String stream, List<String> payloads) {
        String path = stream + "/date=" + LocalDate.now(clock) + "/events-" + clock.millis() + "-"
                + UUID.randomUUID().toString().substring(0, 8) + ".json";
        write(path, payloads);
        return files.location(path);
    }

    @Override
    public PublishResult publishRestaurants(List<Restaurant> restaurants) {
        String now = clock.instant().toString();
        write(RESTAURANTS_FILE, restaurants.stream().map(r -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("restaurant_id", r.id().value());
            row.put("name", r.name());
            row.put("city", r.city());
            row.put("cuisine", r.cuisine());
            row.put("capacity", r.capacity());
            row.put("avg_spend", r.avgSpend().doubleValue());
            row.put("opens_at", r.openingHours().opensAt().toString());
            row.put("closes_at", r.openingHours().closesAt().toString());
            row.put("published_at", now);
            return EventJson.JSON.writeValueAsString(row);
        }).toList());
        return new PublishResult(files.location(RESTAURANTS_FILE), restaurants.size());
    }

    @Override
    public PublishResult publishKnowledge(List<KnowledgeChunk> chunks) {
        String now = clock.instant().toString();
        write(KNOWLEDGE_FILE, chunks.stream().map(c -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("chunk_id", c.chunkId());
            row.put("restaurant_id", c.restaurantId());
            row.put("title", c.title());
            row.put("section", c.section());
            row.put("content", c.content());
            row.put("published_at", now);
            return EventJson.JSON.writeValueAsString(row);
        }).toList());
        return new PublishResult(files.location(KNOWLEDGE_FILE), chunks.size());
    }

    @Override
    public List<FileEntry> list(String directory) {
        return files.list(directory).stream().map(e -> new FileEntry(e.path(), e.directory(), e.size())).toList();
    }

    private void write(String path, List<String> lines) {
        files.write(path, lines.stream().collect(Collectors.joining("\n", "", "\n")).getBytes(StandardCharsets.UTF_8));
    }
}
