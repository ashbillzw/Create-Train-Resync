package com.ashbill.trainresync.disc.client;

import com.ashbill.trainresync.disc.VoiceCatalog;
import com.ashbill.trainresync.disc.VoiceCatalog.Voice;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Properties;

final class VoiceSelection {
    private final Path file;
    private final Properties preferences = new Properties();
    final List<List<Voice>> rows;
    int selected;

    VoiceSelection(VoiceCatalog catalog, Path file) {
        this.file = file;
        var groups = new LinkedHashMap<String, List<Voice>>();
        for (Voice v : catalog.voices()) groups.computeIfAbsent(v.group(), k -> new ArrayList<>()).add(v);
        rows = List.copyOf(groups.values());
        if (rows.isEmpty() || !Files.isRegularFile(file)) return;
        try (var input = Files.newInputStream(file)) {
            preferences.load(input);
        } catch (IOException | IllegalArgumentException ex) {
            preferences.clear();
        }
        for (int i = 0; i < rows.size(); i++)
            if (rows.get(i).get(0).group().equals(preferences.getProperty("selected"))) selected = i;
    }

    Voice choice(int row) {
        var variants = rows.get(row);
        String language = preferences.getProperty("lang." + variants.get(0).group());
        for (Voice v : variants) if (v.language().equals(language)) return v;
        return variants.get(0);
    }

    String id() { return rows.isEmpty() ? "" : choice(selected).id(); }

    void choose(int row, int column) {
        if (column < 0) selected = row;
        else {
            var variants = rows.get(row);
            if (variants.size() == 1) return;
            if (variants.get(column) == choice(row)) column = (column + 1) % variants.size();
            var v = variants.get(column);
            preferences.setProperty("lang." + v.group(), v.language());
        }
        preferences.setProperty("selected", choice(selected).group());
        try {
            Files.createDirectories(file.getParent());
            try (var output = Files.newOutputStream(file)) {
                preferences.store(output, null);
            }
        } catch (IOException ex) {
            System.getLogger("DiscClient").log(System.Logger.Level.WARNING, "Cannot save voice preferences", ex);
        }
    }
}
