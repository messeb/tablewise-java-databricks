package net.messeb.tablewise.application.concierge;

import java.util.List;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.port.AiAssistant;
import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.application.port.KnowledgeSearch;

/** Retrieval-augmented answers about menus and house rules. */
@UseCase
public class AnswerGuestQuestion {

    private static final int CONTEXT_CHUNKS = 4;

    private final KnowledgeSearch search;
    private final AiAssistant ai;

    public AnswerGuestQuestion(KnowledgeSearch search, AiAssistant ai) {
        this.search = search;
        this.ai = ai;
    }

    public Answer ask(String question, String restaurantId) {
        List<KnowledgeHit> hits = search.search(question, restaurantId, CONTEXT_CHUNKS);
        return new Answer(question, ai.answerGuestQuestion(question, hits), hits);
    }

    public record Answer(String question, String answer, List<KnowledgeHit> sources) {}
}
