package com.teatime.digivicelink;

import java.util.ArrayDeque;
import java.util.Deque;

/** A pretend D-Com with a V-Pet on its prongs, for working without the hardware. Answers like the DMComm firmware. */
public final class EmulatedComLink implements ComLink {
    public enum Fault {
        NONE,
        /** The first two tries are cut off, then one works. */
        LOOSE,
        /** One bit arrives wrong every time. */
        GARBLED,
        /** The V-Pet never starts a battle. */
        SILENT,
        /** The voltage test fails. */
        VOLTAGE,
        /** The device is not a DMComm unit at all. */
        STRANGER
    }

    private record Line(long readyAt, String text) {}

    private static final long LISTEN_MILLIS = 3000;

    private final VPet vpet;
    private final int[] words;
    private final Fault fault;
    private final long battleDelayMillis;
    private final Deque<Line> out = new ArrayDeque<>();

    /** Whether a pretend Pendulum Ver.20th starts battles itself. Nobody is sure what a real one does. */
    boolean pen20Opens;

    /** @param battleDelayMillis how long the pretend owner takes to start each battle */
    public EmulatedComLink(VPet vpet, int[] words, Fault fault, long battleDelayMillis) {
        this.vpet = vpet;
        this.words = words.clone();
        this.fault = fault;
        this.battleDelayMillis = battleDelayMillis;
        if (fault == Fault.GARBLED) this.words[this.words.length - 1] ^= 0x10;
    }

    @Override
    public void send(String line) {
        out.clear(); // a new command replaces whatever the unit was doing
        if (fault == Fault.STRANGER) {
            say(0, "Unknown command");
            return;
        }
        say(0, "got " + line.length() + " bytes: " + line + " -> (emulated)");
        if (line.equals("i")) {
            say(0, "dmcomm emulator");
        } else if (line.equals("t")) {
            say(0, fault == Fault.VOLTAGE ? "Enabled high (40ms): 700 units = 3.2-3.6V WARNING"
                    : "Enabled high (40ms): 560 units = 2.6-2.9V");
            say(0, "D-Com detected");
        } else if (line.startsWith("V1-")) {
            opening(line);
        } else if (line.startsWith("V2-")) {
            battle(line);
        } else if (line.equals("V0")) {
            overhear();
        } else {
            say(0, "(paused)");
        }
    }

    private boolean waitsToBeSpokenTo() {
        return vpet == VPet.PEN20 && !pen20Opens;
    }

    /** We speak first, again and again. Only a V-Pet that waits for that answers, and only fully to its own version. */
    private void opening(String code) {
        boolean answers = waitsToBeSpokenTo() && fault != Fault.SILENT;
        boolean sameVersion = (Integer.parseInt(code.substring(3, 7), 16) >> 4 & 15) == (words[0] >> 4 & 15);
        for (int i = 1; i <= 25; i++) {
            ReplyMaker ours = new ReplyMaker(code);
            StringBuilder b = new StringBuilder();
            int heard = 0;
            int count = !answers ? 0 : !sameVersion || fault == Fault.LOOSE && i <= 2 ? 1 : words.length;
            for (int n = 0; n < Math.max(1, count); n++) {
                b.append(String.format("s:%04X ", ours.reply(heard)));
                if (n < count) b.append(String.format("r:%04X ", heard = words[n]));
            }
            say(battleDelayMillis * i, b + (count == words.length ? "" : "t"));
        }
    }

    /** Listen-only: nothing answers the V-Pet, so it never gets past its first word. */
    private void overhear() {
        for (int i = 1; i <= 25; i++) {
            say(battleDelayMillis * i, fault == Fault.SILENT || waitsToBeSpokenTo() ? "t"
                    : fault == Fault.LOOSE && i <= 2 ? "t:-1 " : String.format("r:%04X t", words[0]));
        }
    }

    private void battle(String code) {
        if (fault == Fault.SILENT || waitsToBeSpokenTo()) {
            for (int i = 1; i <= 100; i++) say(i * LISTEN_MILLIS, "t");
            return;
        }
        int tries = 1;
        if (fault == Fault.LOOSE) {
            say(battleDelayMillis * tries++, exchange(code, 1) + "t:-1 ");
            say(battleDelayMillis * tries++, exchange(code, words.length - 1) + "t:-1 ");
        }
        say(battleDelayMillis * tries, exchange(code, words.length) + "t ");
    }

    private String exchange(String code, int count) {
        ReplyMaker replies = new ReplyMaker(code);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < count; i++) {
            b.append(String.format("r:%04X ", words[i]));
            Integer reply = replies.reply(words[i]);
            if (reply != null) b.append(String.format("s:%04X ", reply));
        }
        return b.toString();
    }

    private void say(long afterMillis, String text) {
        out.add(new Line(System.nanoTime() + afterMillis * 1_000_000L, text));
    }

    @Override
    public String readLine(long timeoutMillis) {
        long wait = out.isEmpty() ? Long.MAX_VALUE : (out.peek().readyAt() - System.nanoTime() + 999_999L) / 1_000_000L;
        try {
            if (wait > 0) Thread.sleep(Math.min(wait, timeoutMillis));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        return wait <= timeoutMillis ? out.poll().text() : null;
    }

    @Override
    public void close() {}
}
