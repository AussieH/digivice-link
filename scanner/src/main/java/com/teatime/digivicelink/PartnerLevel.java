package com.teatime.digivicelink;

/**
 * Turns what a V-Pet says about strength into a Digimobs level. Each stage uses the levels at which Digimobs' wild Digimon
 * of that stage appear, so a scanned partner is as strong as one met in the wild.
 */
public final class PartnerLevel {
    private enum Stage {
        IN_TRAINING(6, 10), ROOKIE(11, 21), CHAMPION(22, 35), ULTIMATE(36, 45), MEGA(46, 100);

        final int minLevel, maxLevel;

        Stage(int minLevel, int maxLevel) {
            this.minLevel = minLevel;
            this.maxLevel = maxLevel;
        }

        int level(double share) {
            return minLevel + (int) Math.round(Math.max(0, Math.min(1, share)) * (maxLevel - minLevel));
        }
    }

    private static final int MAX_EFFORT = 4;
    /**
     * The power of the weakest Digimon of each stage in the V-Pet's own table. A stage ends where the next one begins, and
     * the last number is the most a V-Pet can send. V-Pets do not share one scale: a Pendulum Z's numbers are far lower.
     */
    private static final int[] DM20 = {0, 10, 40, 107, 169, 256}, PEN20 = {0, 4, 40, 100, 160, 256},
            PENZ = {2, 6, 26, 64, 116, 256};

    private PartnerLevel() {}

    /** From power. Original V-Pet: it has no power, so its effort hearts are used instead. */
    public static int of(ScanResult scan) {
        Stage stage = switch (scan.digimon().stage()) {
            case "II" -> Stage.IN_TRAINING;
            case "III" -> Stage.ROOKIE;
            case "IV" -> Stage.CHAMPION;
            case "V" -> Stage.ULTIMATE;
            case "VI", "VI+", "Armor", "???" -> Stage.MEGA; // the last two are the Ver.20th's Magnamon and N.E.O
            default -> throw new IllegalArgumentException("No level for stage " + scan.digimon().stage());
        };
        if (scan.power() >= 0) {
            int[] starts = scan.vpet() == VPet.PENZ ? PENZ : scan.vpet() == VPet.PEN20 ? PEN20 : DM20;
            int min = starts[stage.ordinal()], max = starts[stage.ordinal() + 1] - 1;
            return stage.level((scan.power() - min) / (double) (max - min));
        }
        return stage.level(scan.effort() / (double) MAX_EFFORT);
    }
}
