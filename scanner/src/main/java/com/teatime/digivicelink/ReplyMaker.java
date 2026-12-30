package com.teatime.digivicelink;

/** Works out the words a com unit sends for a code, the way makePacket in dmcomm.ino does. Used only for emulation. */
final class ReplyMaker {
    private final String[] parts;
    private int next, checksum;

    ReplyMaker(String code) {
        parts = code.substring(3).split("-");
    }

    /** Returns null when the code has no more words. */
    Integer reply(int received) {
        if (next == parts.length) return null;
        String p = parts[next++];
        int[] d = {received >> 12 & 15, received >> 8 & 15, received >> 4 & 15, received & 15};
        int check = -1, target = 0, i = 0;
        for (int n = 0; n < 4; n++) {
            char c = p.charAt(i++);
            if (c == '@') {
                check = n;
                target = Character.digit(p.charAt(i++), 16);
                continue;
            }
            if (c == '^') d[n] ^= Character.digit(p.charAt(i++), 16);
            else d[n] = Character.digit(c, 16);
            checksum = checksum + d[n] & 15;
        }
        if (check >= 0) {
            d[check] = target - checksum & 15;
            checksum = target;
        }
        return d[0] << 12 | d[1] << 8 | d[2] << 4 | d[3];
    }
}
