package com.teatime.digivicelink;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** One entry of the DM20 numbering, which is also used to name the original V-Pet's Digimon. */
public record Digimon(int index, String name, String stage, String attribute, int minPower) {
    private static final List<Digimon> ALL = load();

    /** Returns null when the index is not in the table. */
    public static Digimon byIndex(int index) {
        return index >= 0 && index < ALL.size() ? ALL.get(index) : null;
    }

    /** Looks up a name (capitals and spaces do not matter) or an index number. Returns null when there is none. */
    public static Digimon find(String text) {
        String wanted = text.replace(" ", "");
        if (wanted.matches("\\d{1,3}")) return byIndex(Integer.parseInt(wanted));
        for (Digimon d : ALL) if (d.name().replace(" ", "").equalsIgnoreCase(wanted)) return d;
        return null;
    }

    public static int count() {
        return ALL.size();
    }

    private static List<Digimon> load() {
        List<Digimon> list = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                Digimon.class.getResourceAsStream("/digivicelink/dm20.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split("\t", -1);
                int index = Integer.parseInt(f[0]);
                if (index != list.size()) throw new IllegalStateException("dm20.tsv is out of order at " + index);
                list.add(new Digimon(index, f[1], f[2], f[3], f[4].isEmpty() ? -1 : Integer.parseInt(f[4])));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return List.copyOf(list);
    }
}
