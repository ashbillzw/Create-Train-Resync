package com.ashbill.trainresync.disc;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** IDs identify a specific voice AND language. Keep the service's presentation order. */
public record VoiceCatalog(List<Voice> voices) {
    public record Voice(String id, String group, String name, String language) {}
    public static final VoiceCatalog EMPTY = new VoiceCatalog(List.of());
    private static final Gson JSON = new Gson();
    private static final Set<String> LANGUAGES = Set.of("zh", "en", "ja", "ko", "ru");

    public static VoiceCatalog parse(String json) {
        var catalog = JSON.fromJson(json, VoiceCatalog.class);
        var result = new ArrayList<Voice>();
        var ids = new HashSet<String>();
        var cells = new HashSet<String>();
        for (Voice v : catalog.voices) {
            if (v == null || v.id == null || !v.id.matches("[a-z0-9_-]{1,64}")
                    || v.language == null || !LANGUAGES.contains(v.language)) continue;
            // Before grouped voices the service advertised only the installed Shizuka variants.
            if (v.group == null && (v.id.equals("shizuka") || v.id.equals("shizuka-zh")))
                v = new Voice(v.id, "shizuka", "SoVITS-乌冬", v.language);
            if (v.group == null || !v.group.matches("[a-z0-9_-]{1,64}") || v.name == null
                    || v.name.isBlank() || v.name.length() > 64 || ids.contains(v.id)
                    || !cells.add(v.group + ":" + v.language)) continue;
            ids.add(v.id);
            result.add(v);
        }
        return new VoiceCatalog(List.copyOf(result));
    }

    public boolean contains(String id) {
        return voices.stream().anyMatch(v -> v.id.equals(id));
    }

    String json() { return JSON.toJson(this); }
}
