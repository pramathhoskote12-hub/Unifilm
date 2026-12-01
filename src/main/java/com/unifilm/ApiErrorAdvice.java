package com.unifilm;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.util.Map;

/**
 * Turns TMDB failures into a small JSON error instead of a stack trace page,
 * so the front end can show a friendly message.
 */
@RestControllerAdvice
public class ApiErrorAdvice {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ApiErrorAdvice.class);

    @ExceptionHandler(HttpClientErrorException.NotFound.class)
    public ResponseEntity<Map<String, String>> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "Movie not found."));
    }

    @ExceptionHandler(RestClientException.class)
    public ResponseEntity<Map<String, String>> tmdbDown(RestClientException e) {
        LOG.warn("TMDB request failed: {}", e.toString());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("error", "Could not reach the movie database. Try again in a minute."));
    }

    @ExceptionHandler(MalService.MalException.class)
    public ResponseEntity<Map<String, String>> malDown(MalService.MalException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
    }
}
