package net.messeb.tablewise.application.port;

import java.util.List;

/** Semantic search over menus and policies. Databricks: Vector Search. Local: TF-IDF in memory. */
public interface KnowledgeSearch {

    /** @param restaurantId optional; when set, only this restaurant's and group-wide chunks match */
    List<KnowledgeHit> search(String query, String restaurantId, int limit);
}
