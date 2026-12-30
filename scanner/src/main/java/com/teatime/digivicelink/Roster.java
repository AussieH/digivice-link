package com.teatime.digivicelink;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The Digimon a V-Pet can hold, by the number it sends for them. */
public enum Roster {
    /** Also names the original V-Pet's Digimon. */
    DM20,
    /** Shared by all four Pendulum Ver.20th versions. Numbers start at 1. */
    PEN20,
    /** Pendulum Z: Nature Spirits, Deep Savers and Nightmare Soldiers. */
    PENZ1,
    /** Pendulum Z: Wind Guardians, Metal Empire and Virus Busters. */
    PENZ2;

    private final List<Digimon> all = load(name().toLowerCase());

    public List<Digimon> all() {
        return all;
    }

    /** Returns null when the number is not in the list. */
    public Digimon byIndex(int index) {
        int i = index - all.get(0).index();
        return i >= 0 && i < all.size() ? all.get(i) : null;
    }

    /** Looks up a name (capitals and spaces do not matter) or a number. Returns null when there is none. */
    public Digimon find(String text) {
        String wanted = text.replace(" ", "");
        if (wanted.matches("\\d{1,3}")) return byIndex(Integer.parseInt(wanted));
        for (Digimon d : all) if (d.name().replace(" ", "").equalsIgnoreCase(wanted)) return d;
        return null;
    }

    private static List<Digimon> load(String file) {
        List<Digimon> list = new ArrayList<>();
        try (InputStream in = Roster.class.getResourceAsStream("/digivicelink/" + file + ".tsv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split("\t", -1);
                int index = Integer.parseInt(f[0]);
                if (!list.isEmpty() && index != list.get(0).index() + list.size()) {
                    throw new IllegalStateException(file + ".tsv is out of order at " + index);
                }
                list.add(new Digimon(index, f[1], f[2], f[3], f[4].isEmpty() ? -1 : Integer.parseInt(f[4]),
                        f[5].isEmpty() ? null : f[5]));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return List.copyOf(list);
    }
}
