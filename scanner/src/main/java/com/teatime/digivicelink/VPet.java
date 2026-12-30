package com.teatime.digivicelink;

/** A supported V-Pet and the code that answers its battle request. The V-Pet always starts the battle ("V2"). */
public enum VPet {
    /**
     * Original V-Pet. We reply as a Ver.1 Child with no effort. The V-Pet decides the outcome and we return the
     * matching one (^3 swaps win and lose), so a scan is a real battle against the weakest opponent.
     */
    ORIGINAL("Original V-Pet", 2, "V2-FC03-F^30^3"),
    /** Digital Monster Ver.20th, single battle. We reply as Betamon (power 10), tamer LINK, mirroring the V-Pet's hits. */
    DM20("Digital Monster Ver.20th", 10,
            "V2-090C-0B0E-000E-00EE-11FE-00AE-000E-000E-000E-@0^F^FE");

    public final String label;
    public final int words;
    public final String code;

    VPet(String label, int words, String code) {
        this.label = label;
        this.words = words;
        this.code = code;
    }
}
