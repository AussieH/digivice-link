package com.teatime.digivicelink;

import java.util.Set;

/**
 * A pretend V-Pet: the words a real one should send when it starts a battle. They follow the same published layouts as
 * {@link VPetDecoder}, so a good emulated scan does not prove that a real V-Pet agrees with those layouts.
 */
public final class EmulatedVPet {
    private static final int EMPTY = 0xE;

    private EmulatedVPet() {}

    /** A single-battle DM20 message. Hit pattern and slot values are fixed samples. */
    public static int[] dm20(Digimon d, String tamer, int power) {
        requireBattler(d);
        if (power < 0 || power > 255) throw new IllegalArgumentException("Power must be 0 to 255.");
        if (tamer.length() > 4) throw new IllegalArgumentException("A DM20 tamer name has at most 4 letters.");
        int[] c = new int[4];
        for (int i = 0; i < tamer.length(); i++) {
            c[i] = VPetDecoder.ENGLISH.indexOf(Character.toUpperCase(tamer.charAt(i)));
            if (c[i] < 0) throw new IllegalArgumentException("A DM20 tamer name cannot contain '" + tamer.charAt(i) + "'.");
        }
        int version = d.index() < 80 ? d.index() / 16 : 0;
        int attribute = VPetDecoder.ATTRIBUTES.indexOf(d.attribute());
        int[] w = {c[1] << 8 | c[0], c[3] << 8 | c[2], 0x8000 | version << 4 | EMPTY,
                d.index() << 6 | attribute << 4 | EMPTY, 0x11FE, power << 4 | EMPTY, EMPTY, EMPTY, EMPTY, 0x05AE};
        int sum = 0;
        for (int v : w) for (int x = v; x != 0; x >>= 4) sum += x & 0xF;
        w[9] |= (-sum & 0xF) << 12;
        return w;
    }

    /** An original V-Pet message in which the V-Pet says it won. */
    public static int[] original(Digimon d, int effort) {
        requireBattler(d);
        int slot = d.index() % 16 + 1;
        if (d.index() >= 80 || slot > 14) {
            throw new IllegalArgumentException(d.name() + " is not on an original V-Pet. Use dm20.");
        }
        if (effort < 0 || effort > 4) throw new IllegalArgumentException("Effort must be 0 to 4.");
        return new int[] {withInverse(effort << 4 | slot), withInverse(d.index() / 16 << 4 | 1)};
    }

    private static void requireBattler(Digimon d) {
        if (Set.of("I", "II").contains(d.stage())) {
            throw new IllegalArgumentException(d.name() + " is a baby and cannot battle, so a V-Pet cannot send it.");
        }
    }

    private static int withInverse(int low) {
        return (low ^ 0xFF) << 8 | low;
    }
}
