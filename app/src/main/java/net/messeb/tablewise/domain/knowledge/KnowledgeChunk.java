package net.messeb.tablewise.domain.knowledge;

import net.messeb.tablewise.domain.shared.Require;

/** One section of the knowledge base (menus, house rules). restaurantId "all" means group-wide. */
public record KnowledgeChunk(String chunkId, String restaurantId, String title, String section, String content) {

    public static final String GROUP_WIDE = "all";

    public KnowledgeChunk {
        chunkId = Require.notBlank(chunkId, "chunkId");
        restaurantId = restaurantId == null || restaurantId.isBlank() ? GROUP_WIDE : restaurantId;
        content = Require.notBlank(content, "content");
    }

    public boolean appliesTo(String restaurant) {
        return restaurant == null || restaurant.isBlank() || restaurantId.equals(restaurant) || restaurantId.equals(GROUP_WIDE);
    }
}
