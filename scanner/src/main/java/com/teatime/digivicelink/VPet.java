package com.teatime.digivicelink;

import java.util.List;

/**
 * A supported V-Pet and the code that answers its battle request ("V2": the V-Pet starts). We always reply as a weak
 * Child, so a scan is a real battle against the weakest opponent.
 */
public enum VPet {
    /** The V-Pet decides the outcome and we return the matching one (^3 swaps win and lose). */
    ORIGINAL("Original V-Pet", 2, "V2-FC03-F^30^3", List.of()),
    /** Single battle. We reply as Betamon (power 10), tamer LINK, mirroring the V-Pet's hits. */
    DM20("Digital Monster Ver.20th", 10,
            "V2-090C-0B0E-000E-00EE-11FE-00AE-000E-000E-000E-@0^F^FE", List.of()),
    /** We reply as Agumon. ^0 copies the Pendulum's own version, so no version connection is unlocked. */
    PEN20("Pendulum Ver.20th", 10, "V2-00^0E-1D8E-000E-000E-000E-000E-000E-000E-000E-@C^F^FE",
            List.of("Silver Black", "Silver Blue", "Dukemon Color", "Beelzebumon Color")),
    /** We reply as number 4, a Virus Child in both lists (Sunarizamon or Tinkermon), and copy the version as above. */
    PENZ("Pendulum Z", 6, "V2-03^0E-212E-288E-182E-018E-@8^1^FE",
            List.of("Nature Spirits", "Deep Savers", "Nightmare Soldiers", "Wind Guardians", "Metal Empire", "Virus Busters"));

    /** Pendulums count their versions from here; DM20 versions are lower. */
    static final int FIRST_PENDULUM_VERSION = 6;

    public final String label;
    public final int words;
    public final String code;
    private final List<String> versions;

    VPet(String label, int words, String code, List<String> versions) {
        this.label = label;
        this.words = words;
        this.code = code;
        this.versions = versions;
    }

    public boolean isPendulum() {
        return !versions.isEmpty();
    }

    /** The Pendulum's version name, or null when this kind of V-Pet has no such version. */
    public String versionName(int version) {
        int i = version - FIRST_PENDULUM_VERSION;
        return i >= 0 && i < versions.size() ? versions.get(i) : null;
    }

    /** The version in a Pendulum's first word, or -1 when the word is not this Pendulum's. */
    public int versionIn(int firstWord) {
        int version = firstWord >> 4 & 15;
        return (firstWord & 15) == 0xE && versionName(version) != null ? version : -1;
    }

    /**
     * The code that speaks to a Ver.20th first. Some sources say it never starts by itself. There is nothing to copy the
     * version from yet, so it has to be given. Laid out like the published battle codes, in which the Pendulum wins.
     */
    static String openingCode(int version) {
        return String.format("V1-00%XE-1D8E-000E-000E-000E-000E-000E-000E-000E-@CF0E", version);
    }

    /** Which list the numbers belong to. */
    public Roster roster(int version) {
        return switch (this) {
            case ORIGINAL, DM20 -> Roster.DM20;
            case PEN20 -> Roster.PEN20;
            case PENZ -> version < FIRST_PENDULUM_VERSION + 3 ? Roster.PENZ1 : Roster.PENZ2;
        };
    }

    /** Looks up a kind of V-Pet by its short name. */
    public static VPet named(String name) {
        for (VPet v : values()) if (v.name().equalsIgnoreCase(name)) return v;
        throw new IllegalArgumentException("Unknown V-Pet '" + name + "'. Use dm20, original, pen20 or penz.");
    }
}
