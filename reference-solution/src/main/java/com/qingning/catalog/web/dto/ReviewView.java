package com.qingning.catalog.web.dto;

import com.qingning.catalog.domain.Review;

import java.time.LocalDateTime;

public record ReviewView(String id, int score, String content, LocalDateTime createdAt) {

    public static ReviewView from(Review review) {
        return new ReviewView(review.getId(), review.getScore(), review.getContent(), review.getCreatedAt());
    }
}
