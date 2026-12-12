package net.messeb.tablewise.application.port;

/** "Ask your data". Databricks: Genie or LLM text-to-SQL on the warehouse. Local: question templates. */
public interface DataQuestions {

    DataAnswer ask(String question);

    record DataAnswer(String question, String answer, String sql, TabularResult result, String engine) {}
}
