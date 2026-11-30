package com.unifilm;

import java.time.LocalDateTime;

/**
 * One movie read from another site's list, before it has been matched to TMDB.
 *
 * @param title   title as the other site spells it
 * @param altTitle another spelling to try (e.g. the English title of an anime), or null
 * @param year    release year if known
 * @param tmdbId  TMDB id if the other site already told us (Letterboxd RSS does)
 * @param status  where it goes in the list
 * @param score   1-10, or null
 * @param review  review text, or null
 * @param when    when it was watched / logged, or null for "now"
 * @param anime   true for MyAnimeList entries: lets the matcher accept TMDB's best Japanese animation hit
 */
public record ImportItem(
        String title,
        String altTitle,
        Integer year,
        Long tmdbId,
        WatchStatus status,
        Integer score,
        String review,
        LocalDateTime when,
        boolean anime
) {
}
