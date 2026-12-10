package com.ashbill.trainresync.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

public record TrainResyncConfig(boolean railwayDataProtection, String railwayTempArchive, boolean playerSponsorship,
                               boolean meituan, boolean tabPerformance, GameMenu gameMenu) {
    public record GameMenu(int probeIntervalMs, int probeTimeoutMs, int inactiveTimeoutMs) {
        public static final GameMenu DEFAULT = new GameMenu(1000, 5000, 2500);
    }

    public static final TrainResyncConfig DEFAULT = new TrainResyncConfig(false, null, false, false, false, GameMenu.DEFAULT);

    private static int milliseconds(com.google.gson.JsonObject object, String key, int fallback) {
        JsonElement value = object.get(key);
        if (value == null) return fallback;
        try {
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                int parsed = value.getAsBigDecimal().intValueExact();
                if (parsed > 0) return parsed;
            }
        } catch (ArithmeticException | NumberFormatException ignored) {}
        com.mojang.logging.LogUtils.getLogger().warn("Ignoring invalid gameMenu.{}; using {} ms", key, fallback);
        return fallback;
    }

    private static GameMenu gameMenu(JsonElement element) {
        if (element == null) return GameMenu.DEFAULT;
        if (!element.isJsonObject()) {
            com.mojang.logging.LogUtils.getLogger().warn("Ignoring non-object gameMenu configuration");
            return GameMenu.DEFAULT;
        }
        var object = element.getAsJsonObject();
        return new GameMenu(milliseconds(object, "probeIntervalMs", GameMenu.DEFAULT.probeIntervalMs()),
                milliseconds(object, "probeTimeoutMs", GameMenu.DEFAULT.probeTimeoutMs()),
                milliseconds(object, "inactiveTimeoutMs", GameMenu.DEFAULT.inactiveTimeoutMs()));
    }

    /** Select each configuration independently, so existing single-file installations still work. */
    public static Path file(Path configDirectory, String filename) {
        Path current = configDirectory.resolve("trainresync").resolve(filename);
        return Files.notExists(current) ? configDirectory.resolve("trainresync.json") : current;
    }

    private static boolean enabled(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean();
    }

    public static TrainResyncConfig load(Path path) throws IOException {
        try (Reader reader = Files.newBufferedReader(path)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) throw new IOException("Expected a JSON object: " + path);
            var settings = root.getAsJsonObject();
            JsonElement option = settings.get("railwayDataProtection");
            if (option != null && (!option.isJsonPrimitive() || !option.getAsJsonPrimitive().isBoolean())) {
                com.mojang.logging.LogUtils.getLogger().warn("Ignoring non-boolean railwayDataProtection in {}", path);
                option = null;
            }
            JsonElement archive = settings.get("railwayTempArchive");
            return new TrainResyncConfig(option != null && option.getAsBoolean(),
                    archive != null && archive.isJsonPrimitive() && archive.getAsJsonPrimitive().isString()
                            ? archive.getAsString() : null,
                    enabled(settings.get("playerSponsorship")), enabled(settings.get("meituan")),
                    enabled(settings.get("tabPerformance")), gameMenu(settings.get("gameMenu")));
        } catch (NoSuchFileException missing) {
            return DEFAULT;
        } catch (com.google.gson.JsonParseException invalid) {
            throw new IOException("Invalid TrainResync configuration: " + path, invalid);
        }
    }
}
