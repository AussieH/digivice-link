package com.teatime.digivicelink;

/**
 * One Digimon as a V-Pet numbers it. {@code minPower} is -1 when unknown, and {@code digimobsId} is null when Digimobs
 * does not have it (checked against Digimobs 2.5.6).
 */
public record Digimon(int index, String name, String stage, String attribute, int minPower, String digimobsId) {
    /** Baby I never battles. Only a Pendulum Z lets a Baby II battle. */
    public boolean isBaby() {
        return stage.equals("I") || stage.equals("II");
    }
}
