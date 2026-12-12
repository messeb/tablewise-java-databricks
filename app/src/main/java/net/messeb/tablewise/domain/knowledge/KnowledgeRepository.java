package net.messeb.tablewise.domain.knowledge;

import java.util.List;

public interface KnowledgeRepository {
    List<KnowledgeChunk> findAll();
}
