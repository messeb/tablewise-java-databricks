package net.messeb.tablewise.infrastructure.knowledge;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.messeb.tablewise.domain.knowledge.KnowledgeChunk;
import net.messeb.tablewise.domain.knowledge.KnowledgeRepository;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Repository;

/**
 * Menus and house rules as Markdown files under {@code classpath:knowledge/}. Each "## " section
 * becomes one chunk. The same chunks are published to the landing volume, where the Databricks job
 * builds the vector index from them, so local search and Vector Search see the same content.
 */
@Repository
public class ClasspathKnowledgeRepository implements KnowledgeRepository {

    private final List<KnowledgeChunk> chunks;

    public ClasspathKnowledgeRepository() {
        this.chunks = load();
    }

    @Override
    public List<KnowledgeChunk> findAll() {
        return chunks;
    }

    private static List<KnowledgeChunk> load() {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath*:knowledge/*.md");
            Arrays.sort(resources, Comparator.comparing(Resource::getFilename));
            List<KnowledgeChunk> loaded = new ArrayList<>();
            for (Resource resource : resources) {
                try (InputStream in = resource.getInputStream()) {
                    String name = resource.getFilename().replace(".md", "");
                    loaded.addAll(parse(name, new String(in.readAllBytes(), StandardCharsets.UTF_8)));
                }
            }
            return List.copyOf(loaded);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Front matter ({@code restaurant_id}, {@code title}) plus one chunk per "## " section. */
    public static List<KnowledgeChunk> parse(String docId, String markdown) {
        Map<String, String> meta = new HashMap<>();
        String body = markdown;
        if (markdown.startsWith("---")) {
            int end = markdown.indexOf("\n---", 3);
            for (String line : markdown.substring(3, end).split("\n")) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    meta.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
                }
            }
            body = markdown.substring(end + 4);
        }
        String restaurantId = meta.getOrDefault("restaurant_id", KnowledgeChunk.GROUP_WIDE);
        String title = meta.getOrDefault("title", docId);
        List<KnowledgeChunk> result = new ArrayList<>();
        String section = "Overview";
        StringBuilder content = new StringBuilder();
        for (String line : body.split("\n")) {
            if (line.startsWith("## ")) {
                add(result, docId, restaurantId, title, section, content);
                section = line.substring(3).trim();
                content.setLength(0);
            } else if (!line.startsWith("# ")) {
                content.append(line).append('\n');
            }
        }
        add(result, docId, restaurantId, title, section, content);
        return result;
    }

    private static void add(List<KnowledgeChunk> result, String docId, String restaurantId, String title, String section,
            StringBuilder content) {
        String text = content.toString().trim();
        if (!text.isEmpty()) {
            result.add(new KnowledgeChunk(docId + "-" + (result.size() + 1), restaurantId, title, section, text));
        }
    }
}
