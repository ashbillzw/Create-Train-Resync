package com.ashbill.trainresync.disc;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.IntStream;

public final class DiscIndexTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static long plays(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonArray().get(0)
                .getAsJsonObject().get("plays").getAsLong();
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("disc-index");
        Path index = dir.resolve("library.json");
        Path previous = dir.resolve("library.previous.json");
        String prefix = "https://example.invalid/discs/create-cn/";
        String hash = "a".repeat(64);
        UUID owner = UUID.randomUUID();
        Path audio = dir.resolve(hash + ".mp3");
        String replacement = "b".repeat(64);
        Path second = dir.resolve(replacement + ".mp3");
        Files.createFile(audio);
        try {
            try (var library = new DiscIndex(index, dir, prefix)) {
                var song = library.register("file", owner, hash, 10, 123);
                check(plays(index) == 0, "New track should be saved immediately");
                library.played(prefix + "b".repeat(64) + ".mp3");
                library.played(song.url().replace("create-cn", "train-cn"));
                library.flush();
                check(Files.notExists(previous), "Unknown tracks should not trigger a save");
                IntStream.range(0, 1000).parallel().forEach(i -> library.played(song.url()));
                check(Files.notExists(previous) && plays(index) == 0, "Playback should not write the index");
                library.flush();
                check(plays(index) == 1000 && plays(previous) == 0, "One write for the whole batch");
                library.flush();
                check(plays(previous) == 0, "Clean interval must not rotate backups");
                library.played(song.url());
            }
            check(plays(index) == 1001 && plays(previous) == 1000, "Shutdown flush");
            try (var library = new DiscIndex(index, dir, prefix)) {
                var song = library.reuse("file", owner);
                check(song != null && song.seconds() == 10, "Reload");
                library.played(song.url());
                library.reuse("file", UUID.randomUUID());
                check(plays(index) == 1001, "Adding an uploader must preserve unflushed plays");
            }
            check(plays(index) == 1002, "Counters survive restart and intervening saves");
            String old = JsonParser.parseString(Files.readString(index)).getAsJsonArray().get(0).toString();
            Files.delete(audio);
            Files.createFile(second);
            try (var library = new DiscIndex(index, dir, prefix)) {
                check(library.reuse("file", owner) == null, "Missing MP3");
                library.register("file", owner, replacement, 9, 100);
                library.register("file", owner, replacement, 9, 100);
            }
            var rows = JsonParser.parseString(Files.readString(index)).getAsJsonArray();
            check(rows.size() == 2, "Preserve old recording");
            var first = rows.get(0).getAsJsonObject();
            int prior = first.get("hash").getAsString().equals(hash) ? 0 : 1;
            var history = rows.get(prior).getAsJsonObject();
            check(history.getAsJsonArray("sources").size() == 0 && history.get("plays").getAsLong() == 1002,
                    "Rebinding only detaches the old source");
            String current = rows.get(1 - prior).toString();
            for (String legacy : new String[]{"[" + old + "," + current + "]", "[" + current + "," + old + "]"}) {
                Files.writeString(index, legacy);
                try (var library = new DiscIndex(index, dir, prefix)) {
                    check(library.reuse("file", owner).seconds() == 9, "Prefer existing MP3 in either order");
                }
                check(Files.readString(index).split("\"file\"", -1).length == 2, "Persist one binding");
                try (var library = new DiscIndex(index, dir, prefix)) {
                    check(library.reuse("file", owner).seconds() == 9, "Keep replacement after restart");
                }
            }
            System.out.println("Disc batching, shutdown and source replacement passed");
        } finally {
            Files.deleteIfExists(second);
            Files.deleteIfExists(audio);
            Files.deleteIfExists(previous);
            Files.deleteIfExists(index);
            Files.deleteIfExists(dir.resolve("library.tmp"));
            Files.delete(dir);
        }
    }
}
