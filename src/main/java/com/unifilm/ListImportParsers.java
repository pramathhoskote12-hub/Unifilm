package com.unifilm;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import tools.jackson.databind.JsonNode;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Turns other sites' exports into a plain list of {@link ImportItem}s.
 *
 * Letterboxd: the export ZIP (Settings > Data > Export your data) or any of its CSV files,
 *             or the public RSS feed of a username (recent diary only).
 * MyAnimeList: the XML export (myanimelist.net/panel.php?go=export, .xml or .xml.gz),
 *              or the public list of a username. Only entries of type "Movie" are kept,
 *              because UniFilm tracks movies.
 */
public final class ListImportParsers {

    /** Hard limit so a huge file can't keep the server busy for ages. */
    public static final int MAX_ITEMS = 3000;

    private ListImportParsers() {
    }

    /** What came out of a file: the movies, plus how many entries we left out on purpose. */
    public record Parsed(List<ImportItem> items, int skippedNotMovies) {
    }


    /* =====================================================
       LETTERBOXD EXPORT (ZIP or CSV)
       ===================================================== */

    public static Parsed letterboxdExport(String fileName, byte[] bytes) throws IOException {

        Map<String, byte[]> csvFiles = new LinkedHashMap<>();
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);

        if (name.endsWith(".zip") || looksLikeZip(bytes)) {
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    String entryName = entry.getName().toLowerCase(Locale.ROOT);
                    // Only the top-level files: the "deleted/", "orphaned/" and "likes/" folders aren't your list.
                    if (!entry.isDirectory() && !entryName.contains("/") && entryName.endsWith(".csv")) {
                        csvFiles.put(entryName, readLimited(zip, 20_000_000));
                    }
                }
            }
        } else {
            csvFiles.put(name.isEmpty() ? "upload.csv" : name, bytes);
        }

        // One entry per film, keyed by name + year. Diary/review rows point at diary entries,
        // not films, so the Letterboxd URI can't be used as the key.
        Map<String, Builder> films = new LinkedHashMap<>();

        // Order matters: watchlist first, so watched/ratings/reviews can upgrade it.
        List<String> order = List.of("watchlist.csv", "watched.csv", "diary.csv", "ratings.csv", "reviews.csv");
        List<String> names = new ArrayList<>(csvFiles.keySet());
        names.sort(Comparator.comparingInt(n -> order.contains(n) ? order.indexOf(n) : 99));

        boolean understoodAny = false;

        for (String csvName : names) {
            List<Map<String, String>> rows = csv(new String(csvFiles.get(csvName), StandardCharsets.UTF_8));
            if (rows.isEmpty() || !rows.get(0).containsKey("Name")) {
                continue;   // profile.csv, comments.csv, etc.
            }
            String kind = csvName.endsWith("watchlist.csv") ? "watchlist"
                    : rows.get(0).containsKey("Review") ? "reviews"
                    : rows.get(0).containsKey("Watched Date") ? "diary"
                    : rows.get(0).containsKey("Rating") ? "ratings"
                    : csvName.endsWith("watched.csv") || csvName.equals("upload.csv") || !csvName.contains("list") ? "watched"
                    : null;
            if (kind == null) {
                continue;
            }
            understoodAny = true;

            for (Map<String, String> row : rows) {
                String title = row.getOrDefault("Name", "").trim();
                if (title.isEmpty()) continue;
                Integer year = parseInt(row.get("Year"));
                Builder b = films.computeIfAbsent(title.toLowerCase(Locale.ROOT) + "|" + year,
                        k -> new Builder(title, year));

                LocalDateTime when = parseDate(row.getOrDefault("Watched Date", row.get("Date")));
                Integer score = letterboxdScore(row.get("Rating"));

                switch (kind) {
                    case "watchlist" -> {
                        if (b.status == null) b.status = WatchStatus.PLAN_TO_WATCH;
                        b.laterOf(when);
                    }
                    case "watched", "diary" -> {
                        b.status = WatchStatus.COMPLETED;
                        b.laterOf(when);
                        if (score != null) b.score = score;
                    }
                    case "ratings" -> {
                        b.status = WatchStatus.COMPLETED;
                        if (score != null) b.score = score;
                        b.laterOf(when);
                    }
                    case "reviews" -> {
                        b.status = WatchStatus.COMPLETED;
                        if (score != null) b.score = score;
                        String review = row.get("Review");
                        if (review != null && !review.isBlank()) b.review = review.trim();
                        b.laterOf(when);
                    }
                    default -> { }
                }
            }
        }

        if (!understoodAny) {
            throw new IllegalArgumentException("That doesn't look like a Letterboxd export. Upload the ZIP from Letterboxd > Settings > Data.");
        }

        return new Parsed(films.values().stream().limit(MAX_ITEMS).map(Builder::build).toList(), 0);
    }


    /* =====================================================
       LETTERBOXD RSS (recent diary of a username)
       ===================================================== */

    public static Parsed letterboxdRss(String xml) throws Exception {
        Document doc = xml(xml.getBytes(StandardCharsets.UTF_8));
        NodeList items = doc.getElementsByTagName("item");
        Map<Long, ImportItem> byId = new LinkedHashMap<>();

        for (int i = 0; i < items.getLength(); i++) {
            Element item = (Element) items.item(i);
            Long tmdbId = parseLong(text(item, "tmdb:movieId"));
            String title = text(item, "letterboxd:filmTitle");
            if (tmdbId == null || title == null) {   // list updates and other non-diary items
                continue;
            }
            Integer score = letterboxdScore(text(item, "letterboxd:memberRating"));
            LocalDateTime when = parseDate(text(item, "letterboxd:watchedDate"));
            // The feed is newest first, so keep the first (latest) entry for each film.
            byId.putIfAbsent(tmdbId, new ImportItem(title, null, parseInt(text(item, "letterboxd:filmYear")),
                    tmdbId, WatchStatus.COMPLETED, score, null, when, false));
        }
        return new Parsed(new ArrayList<>(byId.values()), 0);
    }


    /* =====================================================
       MYANIMELIST XML EXPORT (.xml or .xml.gz)
       ===================================================== */

    public static Parsed malExport(byte[] bytes) throws Exception {
        if (bytes.length > 2 && (bytes[0] & 0xff) == 0x1f && (bytes[1] & 0xff) == 0x8b) {
            try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                bytes = readLimited(in, 50_000_000);
            }
        }

        Document doc;
        try {
            doc = xml(bytes);
        } catch (Exception e) {
            throw new IllegalArgumentException("That doesn't look like a MyAnimeList export. Upload the .xml.gz file from MyAnimeList > Export.");
        }
        if (doc.getElementsByTagName("myanimelist").getLength() == 0) {
            throw new IllegalArgumentException("That doesn't look like a MyAnimeList export. Upload the .xml.gz file from MyAnimeList > Export.");
        }

        NodeList anime = doc.getElementsByTagName("anime");
        List<ImportItem> items = new ArrayList<>();
        int skipped = 0;

        for (int i = 0; i < anime.getLength() && items.size() < MAX_ITEMS; i++) {
            Element a = (Element) anime.item(i);
            if (!"movie".equalsIgnoreCase(text(a, "series_type"))) {
                skipped++;
                continue;
            }
            String title = text(a, "series_title");
            if (title == null) continue;

            Integer score = parseInt(text(a, "my_score"));
            LocalDateTime when = parseDate(text(a, "my_finish_date"));
            if (when == null) when = parseDate(text(a, "my_start_date"));

            items.add(new ImportItem(title, null, null, null, malStatus(text(a, "my_status")),
                    score != null && score > 0 ? score : null, null, when, true));
        }
        return new Parsed(items, skipped);
    }


    /* =====================================================
       MYANIMELIST PUBLIC LIST (load.json pages)
       ===================================================== */

    public static Parsed malJson(List<JsonNode> pages) {
        List<ImportItem> items = new ArrayList<>();
        int skipped = 0;

        for (JsonNode page : pages) {
            for (JsonNode a : page) {
                if (items.size() >= MAX_ITEMS) break;
                if (!"movie".equalsIgnoreCase(a.path("anime_media_type_string").asString(""))) {
                    skipped++;
                    continue;
                }
                String title = a.path("anime_title").asString("").trim();
                if (title.isEmpty()) continue;
                String english = a.path("anime_title_eng").asString("").trim();

                int score = a.path("score").asInt(0);
                long updated = a.path("updated_at").asLong(0);
                LocalDateTime when = updated > 0
                        ? LocalDateTime.ofInstant(Instant.ofEpochSecond(updated), ZoneId.systemDefault())
                        : null;

                items.add(new ImportItem(title, english.isEmpty() || english.equalsIgnoreCase(title) ? null : english,
                        malYear(a.path("anime_start_date_string").asString("")), null,
                        malStatus(a.path("status").asInt(2)), score > 0 ? score : null, null, when, true));
            }
        }
        return new Parsed(items, skipped);
    }


    /* =====================================================
       HELPERS
       ===================================================== */

    private static final class Builder {
        final String title;
        final Integer year;
        WatchStatus status;
        Integer score;
        String review;
        LocalDateTime when;

        Builder(String title, Integer year) {
            this.title = title;
            this.year = year;
        }

        void laterOf(LocalDateTime t) {
            if (t != null && (when == null || t.isAfter(when))) when = t;
        }

        ImportItem build() {
            WatchStatus s = status == null ? WatchStatus.COMPLETED : status;
            boolean planning = s == WatchStatus.PLAN_TO_WATCH;
            return new ImportItem(title, null, year, null, s,
                    planning ? null : score, planning ? null : review, when, false);
        }
    }

    /** Letterboxd rates 0.5 to 5 stars; UniFilm uses 1 to 10. */
    static Integer letterboxdScore(String rating) {
        if (rating == null || rating.isBlank()) return null;
        try {
            double stars = Double.parseDouble(rating.trim());
            int score = (int) Math.round(stars * 2);
            return score >= 1 && score <= 10 ? score : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static WatchStatus malStatus(String status) {
        if (status == null) return WatchStatus.COMPLETED;
        return switch (status.trim().toLowerCase(Locale.ROOT)) {
            case "watching" -> WatchStatus.WATCHING;
            case "on-hold", "on hold" -> WatchStatus.ON_HOLD;
            case "dropped" -> WatchStatus.DROPPED;
            case "plan to watch" -> WatchStatus.PLAN_TO_WATCH;
            default -> WatchStatus.COMPLETED;
        };
    }

    static WatchStatus malStatus(int status) {
        return switch (status) {
            case 1 -> WatchStatus.WATCHING;
            case 3 -> WatchStatus.ON_HOLD;
            case 4 -> WatchStatus.DROPPED;
            case 6 -> WatchStatus.PLAN_TO_WATCH;
            default -> WatchStatus.COMPLETED;
        };
    }

    private static final Pattern FOUR_DIGIT_YEAR = Pattern.compile("(19|20)\\d\\d");
    private static final Pattern MM_DD_YY = Pattern.compile("^\\d{2}-\\d{2}-(\\d{2})$");

    /** MAL writes start dates like "07-14-01" (MM-DD-YY) or with a 4-digit year. */
    static Integer malYear(String date) {
        if (date == null || date.isBlank()) return null;
        Matcher four = FOUR_DIGIT_YEAR.matcher(date);
        if (four.find()) return Integer.parseInt(four.group());
        Matcher two = MM_DD_YY.matcher(date.trim());
        if (two.matches()) {
            int yy = Integer.parseInt(two.group(1));
            return yy > 40 ? 1900 + yy : 2000 + yy;
        }
        return null;
    }

    static LocalDateTime parseDate(String s) {
        if (s == null || s.isBlank() || s.startsWith("0000")) return null;
        try {
            LocalDate d = LocalDate.parse(s.trim().substring(0, Math.min(10, s.trim().length())));
            return d.isAfter(LocalDate.now()) ? null : d.atTime(20, 0);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static Integer parseInt(String s) {
        try {
            return s == null || s.isBlank() ? null : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static Long parseLong(String s) {
        try {
            return s == null || s.isBlank() ? null : Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean looksLikeZip(byte[] b) {
        return b.length > 3 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4;
    }

    private static byte[] readLimited(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IllegalArgumentException("That file is too big.");
        }
        return out.toByteArray();
    }

    /** Parses XML with external entities turned off (so an uploaded file can't read server files). */
    private static Document xml(byte[] bytes) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        f.setNamespaceAware(false);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }

    private static String text(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) return null;
        Node n = list.item(0);
        String t = n.getTextContent();
        return t == null || t.isBlank() ? null : t.trim();
    }


    /** Small CSV reader: handles quoted fields, "" escapes and line breaks inside quotes. */
    static List<Map<String, String>> csv(String text) {
        if (text.startsWith("﻿")) text = text.substring(1);

        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                row.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(field.toString());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }

        List<Map<String, String>> out = new ArrayList<>();
        if (rows.isEmpty()) return out;
        List<String> header = rows.get(0).stream().map(String::trim).toList();
        for (int r = 1; r < rows.size(); r++) {
            List<String> cells = rows.get(r);
            if (cells.size() == 1 && cells.get(0).isBlank()) continue;
            Map<String, String> m = new LinkedHashMap<>();
            for (int c = 0; c < header.size(); c++) {
                m.put(header.get(c), c < cells.size() ? cells.get(c) : "");
            }
            out.add(m);
        }
        return out;
    }
}
