package com.spring.ai.controller;

import com.spring.ai.helper.Helper;
import com.spring.ai.service.ChatService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.io.IOException;

@RestController
@RequestMapping
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/load-data")
    public String loadData() {
        chatService.saveData(Helper.getData());
        return "Data saved successfully into MariaDB Vector Store.";
    }

    @GetMapping("/chat")
    public ResponseEntity<String> getResponse(@RequestParam(value = "q", required = true) String query, @RequestParam String conversationId) {
        return ResponseEntity.ok(chatService.getResponse(query, conversationId));
    }

    @GetMapping("/load-text-data")
    public String loadTextData() {
        chatService.loadTextData();
        return "Company handbook loaded successfully into Vector Store.";
    }

    @GetMapping("/load-pdf-data")
    public String loadPdfData() {
        chatService.loadPdfData();
        return "pdf loaded successfully into Vector Store.";
    }

    @GetMapping("/ask")
    public String ask(@RequestParam String query) {
        return chatService.getResponse(query, "conversation-1");
    }

    @GetMapping("/load-json")
    public String loadJson() throws IOException {
        chatService.loadJsonData();
        return "Cricket JSON Loaded Successfully";
    }


}
