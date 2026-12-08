package com.seatlock.common;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * Explicit pagination envelope. Returning Spring's {@code Page} directly would leak its internal
 * JSON shape into the API contract, which changes between Spring versions.
 * <p>
 * Django analogue: DRF's {@code PageNumberPagination} response: count, next/previous, results.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext) {

    public static <T> PageResponse<T> of(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.hasNext());
    }
}
