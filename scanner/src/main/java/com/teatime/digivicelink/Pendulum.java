package com.teatime.digivicelink;

import java.util.List;

/**
 * Pendulums that can be recorded but not scanned yet. The version is the third digit of the first word; the names come
 * from other projects' notes and have not been checked against a real Pendulum here.
 */
public enum Pendulum {
    PEN20("Pendulum Ver.20th", 6, List.of("Silver Black", "Silver Blue", "Dukemon Color", "Beelzebumon Color")),
    PENZ("Pendulum Z", 6, List.of("Nature Spirits", "Deep Savers", "Nightmare Soldiers", "Wind Guardians",
            "Metal Empire", "Virus Busters"));

    public final String label;
    private final int firstVersion;
    private final List<String> versions;

    Pendulum(String label, int firstVersion, List<String> versions) {
        this.label = label;
        this.firstVersion = firstVersion;
        this.versions = versions;
    }

    /** The version a first word stands for, or null when the word does not fit this Pendulum. */
    public String version(int firstWord) {
        int i = (firstWord >> 4 & 15) - firstVersion;
        return (firstWord & 15) == 0xE && i >= 0 && i < versions.size() ? versions.get(i) : null;
    }
}
