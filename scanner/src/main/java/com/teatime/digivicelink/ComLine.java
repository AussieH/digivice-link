package com.teatime.digivicelink;

import java.util.ArrayList;
import java.util.List;

/** One exchange as printed by DMComm, for example {@code r:FC03 s:FC03 r:FE01 s:FD02}. */
public record ComLine(List<Integer> received, List<Integer> sent, boolean brokenOff, String text) {
    /** Returns null when the line is not an exchange (an echo, a status message or noise). */
    public static ComLine parse(String line) {
        String text = line.strip();
        if (!text.matches("(r:|s:|t(:|\\s|$)).*")) return null;
        List<Integer> received = new ArrayList<>();
        List<Integer> sent = new ArrayList<>();
        boolean broken = false;
        for (String token : text.split("\\s+")) {
            if (token.matches("r:[0-9A-Fa-f]{4}")) received.add(Integer.parseInt(token.substring(2), 16));
            else if (token.matches("s:[0-9A-Fa-f]{4}")) sent.add(Integer.parseInt(token.substring(2), 16));
            // A bare "t" is the normal end of an exchange. "t:-1" and similar mean a word was cut off.
            else if (!token.equals("t")) broken = true;
        }
        return new ComLine(List.copyOf(received), List.copyOf(sent), broken, text);
    }
}
