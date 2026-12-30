package com.teatime.digivicelink;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Which Digimobs species stands for each Digimon a V-Pet can send. Checked against Digimobs 2.5.6. */
public final class DigimobsSpecies {
    private static final Map<Integer, String> IDS = load();

    private DigimobsSpecies() {}

    /** Returns null when Digimobs does not have this Digimon. */
    public static String idFor(Digimon digimon) {
        return IDS.get(digimon.index());
    }

    private static Map<Integer, String> load() {
        Map<Integer, String> ids = new HashMap<>();
        try (InputStream in = DigimobsSpecies.class.getResourceAsStream("/digivicelink/digimobs.tsv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split("\t", -1);
                if (!f[1].isEmpty()) ids.put(Integer.parseInt(f[0]), f[1]);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Map.copyOf(ids);
    }
}
