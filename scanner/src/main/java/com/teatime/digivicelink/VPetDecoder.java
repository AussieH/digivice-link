package com.teatime.digivicelink;

import com.teatime.digivicelink.ScanResult.Status;
import java.util.List;

/** Turns the words a V-Pet sent into a Digimon. Layouts: dmcomm.github.io/orig_battle, dmcomm-python's dm20.py, and DESIGN.md for Pendulums. */
public final class VPetDecoder {
    static final List<String> ATTRIBUTES = List.of("Vaccine", "Data", "Virus", "Free");
    /** The stages a Pendulum Z numbers from 0. */
    static final List<String> PENZ_STAGES = List.of("II", "III", "IV", "V", "VI", "VI+");
    static final String ENGLISH = " ABCDEFGHIJKLMNOPQRSTUVWXYZ-!?";

    private VPetDecoder() {}

    public static ScanResult decode(VPet vpet, List<Integer> words) {
        if (words.isEmpty()) return ScanResult.failed(Status.INCOMPLETE, vpet, "The V-Pet sent nothing.");
        if (vpet.isPendulum()) return pendulum(vpet, words);
        // The original's first word carries its own inverse, which a DM20's name never does.
        boolean looksOriginal = selfInverse(words.get(0));
        if (vpet == VPet.DM20 && looksOriginal) {
            return ScanResult.failed(Status.BAD_DATA, vpet, "This looks like an original V-Pet, not a DM20.");
        }
        if (vpet == VPet.ORIGINAL && !looksOriginal) {
            return ScanResult.failed(Status.BAD_DATA, vpet, "First word failed its check: bad contact, or not an original V-Pet.");
        }
        if (words.size() < vpet.words) return incomplete(vpet, words);
        return vpet == VPet.ORIGINAL ? original(words) : dm20(words);
    }

    private static ScanResult incomplete(VPet vpet, List<Integer> words) {
        return ScanResult.failed(Status.INCOMPLETE, vpet,
                "Got " + words.size() + " of " + vpet.words + " words. Hold the prongs steady and scan again.");
    }

    static int digitSum(int... words) {
        int sum = 0;
        for (int w : words) for (int v = w; v != 0; v >>= 4) sum += v & 0xF;
        return sum & 0xF;
    }

    private static int digitSum(VPet vpet, List<Integer> w) {
        return digitSum(w.stream().limit(vpet.words).mapToInt(Integer::intValue).toArray());
    }

    /** Ver.20th and Z. Both send version, then number and attribute, and have the power in the fifth word. */
    private static ScanResult pendulum(VPet vpet, List<Integer> w) {
        int version = vpet.versionIn(w.get(0));
        if (version < 0) return ScanResult.failed(Status.BAD_DATA, vpet, "This does not look like a " + vpet.label + ".");
        if (vpet == VPet.PEN20 && w.size() == VPet.PENZ.words && digitSum(VPet.PENZ, w) == 8) {
            return ScanResult.failed(Status.BAD_DATA, vpet, "This looks like a Pendulum Z. Scan it as penz.");
        }
        if (w.size() < vpet.words) return incomplete(vpet, w);
        boolean pen20 = vpet == VPet.PEN20;
        for (int i = 0; i < vpet.words; i++) {
            if ((w.get(i) & 0xF) != 0xE) return ScanResult.failed(Status.BAD_DATA, vpet, "A word was garbled. Scan again.");
        }
        if (digitSum(vpet, w) != (pen20 ? 12 : 8)) {
            return ScanResult.failed(Status.BAD_DATA, vpet, "Checksum failed. Scan again.");
        }
        if (pen20 && (w.get(0) >> 8 & 3) != 0) {
            return ScanResult.failed(Status.UNSUPPORTED, vpet, "Choose the single battle on the V-Pet, not tag, copy or Jogress.");
        }
        if (pen20 && w.get(5) >> 14 == 2) {
            return ScanResult.failed(Status.UNSUPPORTED, vpet, "This is a copied Digimon, which uses another V-Pet's numbers.");
        }
        int index = w.get(1) >> 6 & (pen20 ? 0xFF : 0x7F);
        Digimon d = vpet.roster(version).byIndex(index);
        String attribute = ATTRIBUTES.get(w.get(1) >> 4 & 3);
        // Nobody has checked these layouts here with a real Pendulum, so a Digimon must agree with something else it sent.
        boolean fits = d != null && (pen20 ? d.attribute().equals(attribute) : d.stage().equals(stage(w.get(1) >> 13)));
        if (!fits) {
            return ScanResult.failed(Status.UNSUPPORTED, vpet, "This " + vpet.label + " sent number " + index
                    + ", which does not match our list, so nothing was changed.");
        }
        return new ScanResult(Status.OK, vpet, d, version, attribute, w.get(4) >> 4 & 0xFF, -1, null, "");
    }

    private static String stage(int number) {
        return number < PENZ_STAGES.size() ? PENZ_STAGES.get(number) : "";
    }

    private static ScanResult original(List<Integer> w) {
        VPet vpet = VPet.ORIGINAL;
        if (!selfInverse(w.get(1))) {
            return ScanResult.failed(Status.BAD_DATA, vpet, "Second word failed its check. Scan again.");
        }
        int effort = w.get(0) >> 4 & 0xF;
        int slot = w.get(0) & 0xF;
        int version = w.get(1) >> 4 & 0xF;
        if (version > 4) {
            return ScanResult.failed(Status.UNSUPPORTED, vpet,
                    "This V-Pet reports version code " + version + ", which does not identify its Digimon.");
        }
        if (slot < 3 || slot > 14) {
            return ScanResult.failed(Status.BAD_DATA, vpet, "Slot " + slot + " is not a Digimon that can battle.");
        }
        // Slot 3 is the first Child. DM20 numbers each version's Digimon in the same order, 16 apart, from Baby I = 0.
        Digimon d = Roster.DM20.byIndex(version * 16 + slot - 1);
        return new ScanResult(Status.OK, vpet, d, version + 1, d.attribute(), -1, effort, null, "");
    }

    private static ScanResult dm20(List<Integer> w) {
        VPet vpet = VPet.DM20;
        if (digitSum(vpet, w) != 0) return ScanResult.failed(Status.BAD_DATA, vpet, "Checksum failed. Scan again.");
        if ((w.get(2) >> 8 & 3) != 0) {
            return ScanResult.failed(Status.UNSUPPORTED, vpet, "Choose the single battle on the V-Pet, not tag or copy.");
        }
        if ((w.get(2) >> 4 & 0xF) >= VPet.FIRST_PENDULUM_VERSION) {
            return ScanResult.failed(Status.UNSUPPORTED, vpet, "This looks like a Pendulum Ver.20th. Scan it as pen20.");
        }
        int index = w.get(3) >> 6;
        Digimon d = Roster.DM20.byIndex(index);
        if (d == null) return ScanResult.failed(Status.UNSUPPORTED, vpet, "Unknown DM20 Digimon number " + index + ".");
        return new ScanResult(Status.OK, vpet, d, w.get(2) >> 4 & 0xF, ATTRIBUTES.get(w.get(3) >> 4 & 3),
                w.get(5) >> 4 & 0xFF, -1, tamer(w.get(0), w.get(1)), "");
    }

    /** English V-Pets only; Japanese V-Pets use another alphabet, so their names come out as other letters or '?'. */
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
