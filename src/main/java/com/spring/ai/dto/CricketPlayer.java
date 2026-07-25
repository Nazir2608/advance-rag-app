package com.spring.ai.dto;

public record CricketPlayer(
        Integer id,
        String name,
        String country,

        String role,

        Integer matches,

        Integer runs,

        Double average,

        Integer centuries,

        Integer wickets,

        Double economy,

        String team) {
}