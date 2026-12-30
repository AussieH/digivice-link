package com.teatime.digivicelink;

/**
 * What a scan told us. {@code power}, {@code effort} are -1 and {@code tamer} is null when the V-Pet does not send them.
 * Only {@code OK} results have a Digimon that can be trusted.
 */
public record ScanResult(Status status, VPet vpet, Digimon digimon, int version, String attribute, int power,
                         int effort, String tamer, String message) {
    public enum Status { OK, INCOMPLETE, BAD_DATA, UNSUPPORTED }

    static ScanResult failed(Status status, VPet vpet, String message) {
        return new ScanResult(status, vpet, null, -1, null, -1, -1, null, message);
    }

    /**
     * What we know a V-Pet by. V-Pets send no serial number, so two of the same kind with the same tamer name, or two
     * Pendulums of the same version, count as one.
     */
    public String vpetKey() {
        if (vpet.isPendulum()) return vpet.name() + ":" + version;
        return vpet.name() + (tamer == null ? "" : ":" + tamer);
    }

    public boolean ok() {
        return status == Status.OK;
    }
}
