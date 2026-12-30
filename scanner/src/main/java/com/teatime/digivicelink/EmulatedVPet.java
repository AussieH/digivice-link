package com.teatime.digivicelink;

/**
 * A pretend V-Pet: the words a real one should send when it starts a battle. They follow the same published layouts as
 * {@link VPetDecoder}, so a good emulated scan does not prove that a real V-Pet agrees with those layouts.
 */
public final class EmulatedVPet {
    private static final int EMPTY = 0xE;

    private EmulatedVPet() {}

    /**
     * The message for a Digimon given by name or number.
     *
     * @param strength effort for the original V-Pet, power for the others, or -1 for the Digimon's usual strength
     */
    public static int[] words(VPet vpet, String digimon, String tamer, int strength) {
        int version = VPet.FIRST_PENDULUM_VERSION;
        Digimon d = vpet.roster(version).find(digimon);
        if (d == null && vpet == VPet.PENZ) d = vpet.roster(version += 3).find(digimon);
        if (d == null) throw new IllegalArgumentException("A " + vpet.label + " has no Digimon called '" + digimon + "'.");
        int power = strength >= 0 ? strength : Math.max(0, d.minPower());
        return switch (vpet) {
            case ORIGINAL -> original(d, Math.max(0, strength));
            case DM20 -> dm20(d, tamer, power);
            case PEN20 -> pen20(d, version, power);
            case PENZ -> penz(d, version, power);
        };
    }

    /** A single-battle DM20 message. Hit pattern and slot values are fixed samples. */
    public static int[] dm20(Digimon d, String tamer, int power) {
        requireBattler(d);
        requirePower(power);
        if (tamer.length() > 4) throw new IllegalArgumentException("A DM20 tamer name has at most 4 letters.");
        int[] c = new int[4];
        for (int i = 0; i < tamer.length(); i++) {
            c[i] = VPetDecoder.ENGLISH.indexOf(Character.toUpperCase(tamer.charAt(i)));
            if (c[i] < 0) throw new IllegalArgumentException("A DM20 tamer name cannot contain '" + tamer.charAt(i) + "'.");
        }
        int version = d.index() < 80 ? d.index() / 16 : 0;
        return withChecksum(0, c[1] << 8 | c[0], c[3] << 8 | c[2], 0x8000 | version << 4 | EMPTY, number(d), 0x11FE,
                power << 4 | EMPTY, EMPTY, EMPTY, EMPTY, 0x05AE);
    }

    /** A single-battle Pendulum Ver.20th message. The hits and dodges are samples. */
    public static int[] pen20(Digimon d, int version, int power) {
        requireBattler(d);
        requirePower(power);
        if (d.index() > 255) throw new IllegalArgumentException(d.name() + " cannot battle over the prongs.");
        return withChecksum(12, version << 4 | EMPTY, number(d), EMPTY, EMPTY, power << 4 | EMPTY,
                EMPTY, EMPTY, EMPTY, EMPTY, 0x05AE);
    }

    /** A Pendulum Z message. Attack, slots, HP and hits are samples. */
    public static int[] penz(Digimon d, int version, int power) {
        int stage = VPetDecoder.PENZ_STAGES.indexOf(d.stage());
        if (stage < 0) throw new IllegalArgumentException(d.name() + " is a baby and cannot battle, so a V-Pet cannot send it.");
        requirePower(power);
        return withChecksum(8, 0x830E | version << 4, stage << 13 | number(d), 0x288E, 0x182E, power << 4 | EMPTY, 0x00AE);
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

    private static int number(Digimon d) {
        return d.index() << 6 | VPetDecoder.ATTRIBUTES.indexOf(d.attribute()) << 4 | EMPTY;
    }

    /** Sets the first digit of the last word so that all digits add up to the target. */
    private static int[] withChecksum(int target, int... w) {
        w[w.length - 1] |= (target - VPetDecoder.digitSum(w) & 0xF) << 12;
        return w;
    }

    private static void requireBattler(Digimon d) {
        if (d.isBaby()) {
            throw new IllegalArgumentException(d.name() + " is a baby and cannot battle, so a V-Pet cannot send it.");
        }
    }

    private static void requirePower(int power) {
        if (power < 0 || power > 255) throw new IllegalArgumentException("Power must be 0 to 255.");
    }

    private static int withInverse(int low) {
        return (low ^ 0xFF) << 8 | low;
    }
}
