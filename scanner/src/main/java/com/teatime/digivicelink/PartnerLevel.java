package com.teatime.digivicelink;

/**
 * Turns what a V-Pet says about strength into a Digimobs level. Each stage uses the levels at which Digimobs' wild Digimon
 * of that stage appear, so a scanned partner is as strong as one met in the wild.
 */
public final class PartnerLevel {
    /** Power bounds follow the DM20's own table: every stage starts at its weakest Digimon and ends where the next begins. */
    private enum Stage {
        ROOKIE(10, 39, 11, 21), CHAMPION(40, 106, 22, 35), ULTIMATE(107, 168, 36, 45), MEGA(169, 255, 46, 100);

        final int minPower, maxPower, minLevel, maxLevel;

        Stage(int minPower, int maxPower, int minLevel, int maxLevel) {
            this.minPower = minPower;
            this.maxPower = maxPower;
            this.minLevel = minLevel;
            this.maxLevel = maxLevel;
        }

        int level(double share) {
            return minLevel + (int) Math.round(Math.max(0, Math.min(1, share)) * (maxLevel - minLevel));
        }
    }

    private static final int MAX_EFFORT = 4;

    private PartnerLevel() {}

    /** DM20: from power. Original V-Pet: it has no power, so its effort hearts are used instead. */
    public static int of(ScanResult scan) {
        Stage stage = switch (scan.digimon().stage()) {
            case "III" -> Stage.ROOKIE;
            case "IV" -> Stage.CHAMPION;
            case "V" -> Stage.ULTIMATE;
            case "VI", "VI+" -> Stage.MEGA;
            default -> throw new IllegalArgumentException("No level for stage " + scan.digimon().stage());
        };
        if (scan.power() >= 0) return stage.level((scan.power() - stage.minPower) / (double) (stage.maxPower - stage.minPower));
        return stage.level(scan.effort() / (double) MAX_EFFORT);
    }
}
