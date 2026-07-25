package com.spring.ai.service;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.TranslationQueryTransformer;
import org.springframework.ai.rag.retrieval.join.ConcatenationDocumentJoiner;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.stream.Collectors;

import static org.springframework.ai.chat.memory.ChatMemory.CONVERSATION_ID;

@Service
public class ChatService {

    private final ChatClient chatClient;

    @Value("classpath:prompts/system-message.st")
    private Resource systemMessage;

    @Value("classpath:prompts/user-message.st")
    private Resource userMessage;

    private final VectorStore vectorStore;

    private final ChatClient ragChatClient;


    private final Logger logger = LoggerFactory.getLogger(ChatService.class);

    public ChatService(ChatClient chatClient, VectorStore vectorStore, @Qualifier("ragChatClient") ChatClient ragChatClient) {
        this.chatClient = chatClient;
        this.vectorStore = vectorStore;
        this.ragChatClient = ragChatClient;
    }

    public void saveData(List<String> list) {
        List<Document> documentList = list.stream().map(Document::new).collect(Collectors.toList());
        this.vectorStore.add(documentList);

    }

    public @Nullable String getResponse(String userQuery, String conversationId) {

        var advisor = RetrievalAugmentationAdvisor.builder()

                .queryTransformers(RewriteQueryTransformer.builder()
                                .chatClientBuilder(ragChatClient.mutate())
                                .build(),
                        TranslationQueryTransformer.builder().chatClientBuilder(ragChatClient.mutate()).targetLanguage("English").build()

                )
                .queryExpander(MultiQueryExpander.builder().chatClientBuilder(ragChatClient.mutate()).numberOfQueries(3).build())
                .documentRetriever(
                        VectorStoreDocumentRetriever.builder()
                                .vectorStore(vectorStore)
                                .topK(3)
                                .similarityThreshold(0.3)
                                .build()
                )
                .documentJoiner(new ConcatenationDocumentJoiner())
                .queryAugmenter(ContextualQueryAugmenter.builder().build())
//                .documentPostProcessors()
                .build();


        //actual call to llm
        return chatClient
                .prompt()
                .advisors(advisor)
                .advisors(a -> a.param(CONVERSATION_ID, conversationId))
                .user(userQuery)
                .call()
                .content();
    }
}
