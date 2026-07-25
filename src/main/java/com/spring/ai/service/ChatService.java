package com.spring.ai.service;

import com.spring.ai.dto.CricketPlayer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.TranslationQueryTransformer;
import org.springframework.ai.rag.retrieval.join.ConcatenationDocumentJoiner;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.springframework.ai.chat.memory.ChatMemory.CONVERSATION_ID;

@Service
public class ChatService {

    // Main ChatClient used for actual user conversations (Memory + Logger + SafeGuard).
    private final ChatClient chatClient;

    @Value("classpath:prompts/system-message.st")
    private Resource systemMessage;

    @Value("classpath:prompts/user-message.st")
    private Resource userMessage;

    @Value("classpath:data/company-handbook.txt")
    private Resource companyHandbook;

    @Value("classpath:data/spring-ai-guide.pdf")
    private Resource springaipdf;

    @Value("classpath:data/cricket-data.json")
    private Resource cricketJson;

    // Vector database used to store and retrieve document embeddings.
    private final VectorStore vectorStore;

    // Dedicated ChatClient for internal RAG operations (No Chat Memory).
    private final ChatClient ragChatClient;

    private final ObjectMapper objectMapper;

    private final Logger logger = LoggerFactory.getLogger(ChatService.class);

    public ChatService(ChatClient chatClient, VectorStore vectorStore, @Qualifier("ragChatClient") ChatClient ragChatClient, ObjectMapper objectMapper) {
        this.chatClient = chatClient;
        this.vectorStore = vectorStore;
        this.ragChatClient = ragChatClient;
        this.objectMapper = objectMapper;
    }

    // Converts plain text into Documents and stores them in the Vector Database.
    public void saveData(List<String> list) {
        // Convert each String into a Spring AI Document.
        List<Document> documentList = list.stream().map(Document::new).collect(Collectors.toList());
        // Generate embeddings and store them in the vector database.
        vectorStore.add(documentList);
    }

    // Executes the complete Advanced RAG pipeline and returns the LLM response.
    public @Nullable String getResponse(String userQuery, String conversationId) {

        // Build the Retrieval-Augmented Generation pipeline.
        var advisor = RetrievalAugmentationAdvisor.builder()

                // Step 1: Improve the user query before retrieval.
                .queryTransformers(
                        // Rewrite vague queries into better search queries.
                        RewriteQueryTransformer.builder()
                                .chatClientBuilder(ragChatClient.mutate())
                                .build(),

                        // Translate the query into the language used by the Vector Database.
                        TranslationQueryTransformer.builder()
                                .chatClientBuilder(ragChatClient.mutate())
                                .targetLanguage("English")
                                .build()
                )

                // Step 2: Generate multiple search queries to improve retrieval accuracy.
                .queryExpander(
                        MultiQueryExpander.builder()
                                .chatClientBuilder(ragChatClient.mutate())
                                .numberOfQueries(3)
                                .build()
                )

                // Step 3: Retrieve the most relevant documents from the Vector Database.
                .documentRetriever(
                        VectorStoreDocumentRetriever.builder()
                                .vectorStore(vectorStore)          // Search this vector database.
                                .topK(5)                           // Return top 3 matching documents.
                         //       .similarityThreshold(0.3)          // Ignore documents below 30% similarity.
                                .build()
                )

                // Step 4: Merge all retrieved documents into a single context.
                .documentJoiner(new ConcatenationDocumentJoiner())

                // Step 5: Combine retrieved context with the user's question.
                .queryAugmenter(ContextualQueryAugmenter.builder().build())

                // Build the complete RAG pipeline.
                .build();

        // Execute the final LLM request.
        return chatClient
                .prompt()
                .advisors(advisor)
                .advisors(a -> a.param(CONVERSATION_ID, conversationId))
                .user(userQuery)
                .call()
                .content();
    }

    public void loadTextData() {
        logger.info("Loading company handbook into Vector Store...");
        // Read the text file
        TextReader reader = new TextReader(companyHandbook);

        List<Document> documents = reader.get();

        List<Document> chunks = new ArrayList<>();

        // Create smaller chunks (800 characters)
        final int chunkSize = 800;

        for (Document document : documents) {

            String text = document.getText();

            for (int start = 0; start < text.length(); start += chunkSize) {

                int end = Math.min(start + chunkSize, text.length());

                Document chunk = new Document(text.substring(start, end));

                chunks.add(chunk);
            }
        }

        logger.info("Total Chunks Created : {}", chunks.size());

        for (int i = 0; i < chunks.size(); i++) {
            logger.info("Chunk {} Length : {}", i + 1, chunks.get(i).getText().length());
        }

        // Generate embeddings and store in Vector Store
        vectorStore.add(chunks);

        logger.info("Successfully loaded {} chunks into Vector Store.", chunks.size());
    }

    public void loadPdfData() {
        logger.info("Loading PDF...");

        PagePdfDocumentReader reader=new PagePdfDocumentReader(springaipdf);

        List<Document> documents = reader.get();

        logger.info("Pages : {}", documents.size());

        TokenTextSplitter splitter = TokenTextSplitter.builder().build();

        List<Document> chunks = splitter.apply(documents);

        logger.info("Chunks : {}", chunks.size());

        vectorStore.add(chunks);

        logger.info("PDF loaded successfully.");
    }

    public void loadJsonData() throws IOException {

        logger.info("Loading Cricket JSON...");

        List<CricketPlayer> players = objectMapper.readValue(cricketJson.getInputStream(), new TypeReference<List<CricketPlayer>>() {});

        List<Document> documents = new ArrayList<>();

        for (CricketPlayer player : players) {

            String content = """
                Player Name : %s
                Country : %s
                Role : %s
                Matches : %s
                Runs : %s
                Average : %s
                Centuries : %s
                Wickets : %s
                Economy : %s
                Team : %s
                """.formatted(
                    player.name(),
                    player.country(),
                    player.role(),
                    player.matches(),
                    player.runs(),
                    player.average(),
                    player.centuries(),
                    player.wickets(),
                    player.economy(),
                    player.team()
            );

            Document document = new Document(content,
                    Map.of("player", player.name(), "country", player.country(), "role", player.role()));

            documents.add(document);
        }

        vectorStore.add(documents);

        logger.info("Loaded {} cricket players.", documents.size());
    }
}
