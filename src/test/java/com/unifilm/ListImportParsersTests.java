package com.unifilm;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ListImportParsersTests {

    @Test
    void csvHandlesQuotesCommasAndLineBreaks() {
        List<Map<String, String>> rows = ListImportParsers.csv(
                "Name,Review\n\"Hello, World\",\"line one\nline \"\"two\"\"\"\nPlain,ok\n");
        assertEquals(2, rows.size());
        assertEquals("Hello, World", rows.get(0).get("Name"));
        assertEquals("line one\nline \"two\"", rows.get(0).get("Review"));
        assertEquals("ok", rows.get(1).get("Review"));
    }

    @Test
    void letterboxdZipMergesFilesPerFilm() throws Exception {
        byte[] zip = zip(Map.of(
                "watched.csv", "Date,Name,Year,Letterboxd URI\n2025-01-03,Parasite,2019,u1\n",
                "ratings.csv", "Date,Name,Year,Letterboxd URI,Rating\n2025-01-03,Parasite,2019,u1,4.5\n",
                "reviews.csv", "Date,Name,Year,Letterboxd URI,Rating,Rewatch,Review,Tags,Watched Date\n"
                        + "2025-01-04,Parasite,2019,d1,4.5,,\"So good\",,2025-01-03\n",
                "watchlist.csv", "Date,Name,Year,Letterboxd URI\n2025-02-01,Parasite,2019,u1\n2025-02-01,Past Lives,2023,u2\n",
                "deleted/watched.csv", "Date,Name,Year,Letterboxd URI\n2025-01-01,Cats,2019,u3\n"));

        List<ImportItem> items = ListImportParsers.letterboxdExport("export.zip", zip).items();

        assertEquals(2, items.size());
        ImportItem parasite = items.stream().filter(i -> i.title().equals("Parasite")).findFirst().orElseThrow();
        assertEquals(WatchStatus.COMPLETED, parasite.status());   // watched beats watchlist
        assertEquals(9, parasite.score());                         // 4.5 stars -> 9/10
        assertEquals("So good", parasite.review());
        ImportItem pastLives = items.stream().filter(i -> i.title().equals("Past Lives")).findFirst().orElseThrow();
        assertEquals(WatchStatus.PLAN_TO_WATCH, pastLives.status());
    }

    @Test
    void letterboxdRejectsRandomFiles() {
        assertThrows(IllegalArgumentException.class,
                () -> ListImportParsers.letterboxdExport("notes.csv", "hello".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void malExportKeepsOnlyMovies() throws Exception {
        String xml = "<?xml version=\"1.0\"?><myanimelist>"
                + "<anime><series_title><![CDATA[Kimi no Na wa.]]></series_title><series_type>Movie</series_type>"
                + "<my_score>9</my_score><my_status>Completed</my_status><my_finish_date>2024-09-14</my_finish_date></anime>"
                + "<anime><series_title>Death Note</series_title><series_type>TV</series_type>"
                + "<my_score>8</my_score><my_status>Watching</my_status></anime>"
                + "</myanimelist>";
        ByteArrayOutputStream gz = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(gz)) {
            out.write(xml.getBytes(StandardCharsets.UTF_8));
        }

        ListImportParsers.Parsed parsed = ListImportParsers.malExport(gz.toByteArray());

        assertEquals(1, parsed.items().size());
        assertEquals(1, parsed.skippedNotMovies());
        assertEquals("Kimi no Na wa.", parsed.items().get(0).title());
        assertEquals(9, parsed.items().get(0).score());
        assertTrue(parsed.items().get(0).anime());
    }

    @Test
    void malExportRefusesExternalEntities() {
        String evil = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"
                + "<myanimelist><anime><series_title>&e;</series_title></anime></myanimelist>";
        assertThrows(IllegalArgumentException.class,
                () -> ListImportParsers.malExport(evil.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void malYearsAndScores() {
        assertEquals(2000, ListImportParsers.malYear("10-21-00"));
        assertEquals(1997, ListImportParsers.malYear("07-12-97"));
        assertEquals(2016, ListImportParsers.malYear("2016-08-26"));
        assertEquals(7, ListImportParsers.letterboxdScore("3.5"));
        assertNull(ListImportParsers.letterboxdScore(""));
    }

    private static byte[] zip(Map<String, String> files) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, String> f : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(f.getKey()));
                zip.write(f.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
