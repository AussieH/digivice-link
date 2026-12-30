package com.teatime.digivicelink;

import com.teatime.digivicelink.ScanResult.Status;
import java.util.List;

/** Turns the words a toy sent into a Digimon. Layouts: dmcomm.github.io/orig_battle and dmcomm-python's dm20.py. */
public final class VPetDecoder {
    static final List<String> ATTRIBUTES = List.of("Vaccine", "Data", "Virus", "Free");
    static final String ENGLISH = " ABCDEFGHIJKLMNOPQRSTUVWXYZ-!?";

    private VPetDecoder() {}

    public static ScanResult decode(Toy toy, List<Integer> words) {
        if (words.isEmpty()) return ScanResult.failed(Status.INCOMPLETE, toy, "The toy sent nothing.");
        // The original's first word carries its own inverse, which a DM20's name never does.
        boolean looksOriginal = selfInverse(words.get(0));
        if (toy == Toy.DM20 && looksOriginal) {
            return ScanResult.failed(Status.BAD_DATA, toy, "This looks like an original V-Pet, not a DM20.");
        }
        if (toy == Toy.ORIGINAL && !looksOriginal) {
            return ScanResult.failed(Status.BAD_DATA, toy, "First word failed its check: bad contact, or not an original V-Pet.");
        }
        if (words.size() < toy.words) {
            return ScanResult.failed(Status.INCOMPLETE, toy,
                    "Got " + words.size() + " of " + toy.words + " words. Hold the prongs steady and scan again.");
        }
        return toy == Toy.ORIGINAL ? original(words) : dm20(words);
    }

    private static ScanResult original(List<Integer> w) {
        Toy toy = Toy.ORIGINAL;
        if (!selfInverse(w.get(1))) {
            return ScanResult.failed(Status.BAD_DATA, toy, "Second word failed its check. Scan again.");
        }
        int effort = w.get(0) >> 4 & 0xF;
        int slot = w.get(0) & 0xF;
        int version = w.get(1) >> 4 & 0xF;
        if (version > 4) {
            return ScanResult.failed(Status.UNSUPPORTED, toy,
                    "This toy reports version code " + version + ", which does not identify its Digimon.");
        }
        if (slot < 3 || slot > 14) {
            return ScanResult.failed(Status.BAD_DATA, toy, "Slot " + slot + " is not a Digimon that can battle.");
        }
        // Slot 3 is the first Child. DM20 numbers each version's Digimon in the same order, 16 apart, from Baby I = 0.
        Digimon d = Digimon.byIndex(version * 16 + slot - 1);
        return new ScanResult(Status.OK, toy, d, version + 1, d.attribute(), -1, effort, null, "");
    }

    private static ScanResult dm20(List<Integer> w) {
        Toy toy = Toy.DM20;
        int sum = 0;
        for (int i = 0; i < toy.words; i++) {
            for (int v = w.get(i); v != 0; v >>= 4) sum += v & 0xF;
        }
        if ((sum & 0xF) != 0) return ScanResult.failed(Status.BAD_DATA, toy, "Checksum failed. Scan again.");
        if ((w.get(2) >> 8 & 3) != 0) {
            return ScanResult.failed(Status.UNSUPPORTED, toy, "Choose the single battle on the toy, not tag or copy.");
        }
        int index = w.get(3) >> 6;
        Digimon d = Digimon.byIndex(index);
        if (d == null) return ScanResult.failed(Status.UNSUPPORTED, toy, "Unknown DM20 Digimon number " + index + ".");
        return new ScanResult(Status.OK, toy, d, w.get(2) >> 4 & 0xF, ATTRIBUTES.get(w.get(3) >> 4 & 3),
                w.get(5) >> 4 & 0xFF, -1, tamer(w.get(0), w.get(1)), "");
    }

    /** English toys only; Japanese toys use another alphabet, so their names come out as other letters or '?'. */
    private static String tamer(int a, int b) {
        StringBuilder name = new StringBuilder();
        for (int c : new int[] {a & 0xFF, a >> 8, b & 0xFF, b >> 8}) {
            name.append(c < ENGLISH.length() ? ENGLISH.charAt(c) : '?');
        }
        return name.toString().strip();
    }

    private static boolean selfInverse(int word) {
        return (word >> 8 ^ word & 0xFF) == 0xFF;
    }
}
