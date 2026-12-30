package com.teatime.digivicelink;

import com.teatime.digivicelink.ScanResult.Status;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Runs the voltage test and scans on a DMComm unit (D-Com or A-Com). */
public final class ComUnit {
    public record VoltageCheck(boolean safe, String summary, List<String> lines) {}

    private final ComLink link;
    private final Consumer<String> log;

    public ComUnit(ComLink link, Consumer<String> log) {
        this.link = link;
        this.log = log;
    }

    /** Asks for the firmware's build details. Old firmware has none, but still echoes the command as "got 1 bytes: i". */
    public boolean identify() throws IOException {
        for (String line; (line = link.readLine(200)) != null; ) log.accept(line);
        link.send("i");
        boolean found = false;
        for (String line; (line = link.readLine(1500)) != null; ) {
            log.accept(line);
            found |= line.toLowerCase().contains("dmcomm") || line.startsWith("got 1 bytes: i");
        }
        return found;
    }

    /** Call before anything else: only the harmless "i" query is ever sent to a device that is not a com unit. */
    public void requireDmComm() throws IOException {
        if (!identify()) {
            throw new IOException("This device did not answer like a D-Com or A-Com, so nothing else was sent to it.");
        }
    }

    /** Run with no V-Pet attached. Anything other than a clean, recognised circuit counts as unsafe. */
    public VoltageCheck checkVoltage() throws IOException {
        drain();
        link.send("t");
        List<String> lines = new ArrayList<>();
        boolean warning = false;
        long end = System.nanoTime() + 5_000_000_000L;
        for (long left; (left = millisLeft(end)) > 0; ) {
            String line = link.readLine(left);
            if (line == null) break;
            log.accept(line);
            lines.add(line);
            warning |= line.contains("WARNING");
            if (line.contains("detected")) {
                return new VoltageCheck(!warning,
                        warning ? "Output voltage is too high. Do not connect a V-Pet." : line.strip(), lines);
            }
            if (line.contains("not recognised")) {
                return new VoltageCheck(false, "Circuit not recognised. Do not connect a V-Pet.", lines);
            }
        }
        return new VoltageCheck(false, "No answer to the voltage test. Is this a D-Com or A-Com?", lines);
    }

    /**
     * Waits for the V-Pet to start a battle. Keeps trying after a bad read until the time is up. Sources disagree on
     * whether a Pendulum Ver.20th starts by itself, so for that one we take turns: speak first, then wait for it.
     */
    public ScanResult scan(VPet vpet, long timeoutMillis) throws IOException {
        drain();
        boolean takeTurns = vpet == VPet.PEN20;
        boolean weOpen = takeTurns;
        int version = VPet.FIRST_PENDULUM_VERSION;
        link.send(weOpen ? VPet.openingCode(version) : vpet.code);
        ScanResult last = ScanResult.failed(Status.INCOMPLETE, vpet, "The V-Pet sent nothing.");
        long end = System.nanoTime() + timeoutMillis * 1_000_000L;
        long turn = timeoutMillis / 3 * 1_000_000L; // 20 of 60 seconds: DMComm speaks once every 5
        long turnEnd = System.nanoTime() + turn;
        try {
            for (long left; (left = millisLeft(end)) > 0; ) {
                String line = link.readLine(takeTurns ? Math.max(1, Math.min(left, millisLeft(turnEnd))) : left);
                if (takeTurns && millisLeft(turnEnd) <= 0) {
                    weOpen = !weOpen;
                    turnEnd = System.nanoTime() + turn;
                    link.send(weOpen ? VPet.openingCode(version) : vpet.code);
                }
                if (line == null && takeTurns) continue;
                if (line == null) break;
                ComLine exchange = ComLine.parse(line);
                if (exchange == null || exchange.received().isEmpty()) continue;
                log.accept(exchange.text());
                int actual = weOpen ? vpet.versionIn(exchange.received().get(0)) : -1;
                if (actual >= 0 && actual != version) {
                    // It is said to hold back its Digimon until we claim its own version.
                    version = actual;
                    turnEnd = System.nanoTime() + turn;
                    link.send(VPet.openingCode(version));
                    continue;
                }
                last = VPetDecoder.decode(vpet, exchange.received());
                if (last.ok() || last.status() == Status.UNSUPPORTED) return last;
                log.accept("  " + last.message());
            }
            return last;
        } finally {
            link.send("p"); // any other letter pauses DMComm, so it stops answering the V-Pet
        }
    }

    /**
     * Records what a V-Pet sends, without ever answering it. The V-Pet waits for an answer after its first word, so one
     * word is normally all there is. Stops after {@code enough} words or when the time is up.
     */
    public List<ComLine> listen(int enough, long timeoutMillis) throws IOException {
        drain();
        link.send("V0"); // "0" is DMComm's listen-only mode
        List<ComLine> heard = new ArrayList<>();
        int words = 0;
        long end = System.nanoTime() + timeoutMillis * 1_000_000L;
        try {
            for (long left; words < enough && (left = millisLeft(end)) > 0; ) {
                String line = link.readLine(left);
                if (line == null) break;
                ComLine c = ComLine.parse(line);
                if (c == null || c.received().isEmpty() && !c.brokenOff()) continue; // a bare "t" is silence
                log.accept(c.text());
                heard.add(c);
                words += c.received().size();
            }
            return heard;
        } finally {
            link.send("p");
        }
    }

    private void drain() throws IOException {
        for (int i = 0; i < 200 && link.readLine(20) != null; i++) { }
    }

    private static long millisLeft(long end) {
        return (end - System.nanoTime()) / 1_000_000L;
    }
}
