package net.messeb.tablewise.application.port;

import net.messeb.tablewise.domain.knowledge.KnowledgeChunk;

/** One knowledge chunk (menu, policy) with its search score. */
public record KnowledgeHit(String chunkId, String restaurantId, String title, String section, String content, double score) {

    public static KnowledgeHit of(KnowledgeChunk chunk, double score) {
        return new KnowledgeHit(chunk.chunkId(), chunk.restaurantId(), chunk.title(), chunk.section(), chunk.content(), score);
    }
}
