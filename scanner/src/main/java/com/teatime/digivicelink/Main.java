package com.teatime.digivicelink;

import com.fazecast.jSerialComm.SerialPort;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;

public final class Main {
    private static final String USAGE = """
            Digivice Link scanner

              ports                             list serial ports (opens none of them)
              info COM5                         ask the unit what it is (sends nothing to a V-Pet)
              check COM5                        voltage test: run this first, with NO V-Pet attached
              scan COM5 dm20|original|pen20|penz  scan a V-Pet, then start a battle on the V-Pet
              listen COM5 pen20|penz            record what a Pendulum sends, without answering it
              decode dm20 "r:.... ..."          decode a saved exchange (or original, pen20, penz)

            scan, check and listen refuse ESP32 boards; add --allow-esp32 to override.
            listen takes --note="Greymon, power 91" to save beside the recording.

            No D-Com? Use sim:<Digimon> in place of the port, for example: scan sim:Greymon dm20
              --tamer=LINK                   DM20 only
              --power=91                     not for the original
              --effort=2                     original only
              --fault=loose|garbled|silent|voltage|stranger""";

    public static void main(String[] args) throws IOException {
        List<String> a = Arrays.stream(args).filter(s -> !s.startsWith("--")).toList();
        List<String> options = Arrays.stream(args).filter(s -> s.startsWith("--")).toList();
        boolean esp = Arrays.asList(args).contains("--allow-esp32");
        try {
            System.exit(run(a, options, esp));
        } catch (IOException | IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    private static int run(List<String> a, List<String> options, boolean esp) throws IOException {
        String command = a.isEmpty() ? "" : a.get(0);
        boolean emulated = a.size() > 1 && isEmulated(a.get(1));
        for (String o : options) {
            if (!o.equals("--allow-esp32") && !(command.equals("listen") && o.startsWith("--note=")) && !(emulated && o.matches("--(tamer|power|effort|fault)=.*"))) {
                throw new IllegalArgumentException("Unknown option, or one that only works with sim: " + o);
            }
        }
        if (emulated) System.out.println("EMULATED: no real D-Com or V-Pet is being used.");
        if (command.equals("ports")) return ports();
        if (command.equals("info") && a.size() == 2) {
            try (ComLink link = open(a.get(1), VPet.DM20, options, esp)) {
                boolean dmcomm = new ComUnit(link, System.out::println).identify();
                System.out.println(dmcomm ? "This is a DMComm unit." : "No DMComm answer from this device.");
                return dmcomm ? 0 : 2;
            }
        }
        if (command.equals("check") && a.size() == 2) {
            try (ComLink link = open(a.get(1), VPet.DM20, options, esp)) {
                new ComUnit(link, line -> { }).requireDmComm();
                ComUnit.VoltageCheck v = new ComUnit(link, System.out::println).checkVoltage();
                System.out.println(v.safe() ? "SAFE: " + v.summary() : "NOT SAFE: " + v.summary());
                return v.safe() ? 0 : 2;
            }
        }
        if (command.equals("scan") && a.size() == 3) {
            VPet vpet = VPet.named(a.get(2));
            try (ComLink link = open(a.get(1), vpet, options, esp)) {
                new ComUnit(link, line -> { }).requireDmComm();
                System.out.println("Touch the prongs together and start a battle on the V-Pet (60 seconds).");
                return show(new ComUnit(link, line -> {
                    System.out.println(line);
                    if (!emulated && ComLine.parse(line) != null) save(vpet.name(), line); // captures/ holds real scans only
                }).scan(vpet, 60_000));
            }
        }
        if (command.equals("listen") && a.size() == 3) return listen(a.get(1), VPet.named(a.get(2)), options, esp, emulated);
        if (command.equals("decode") && a.size() == 3) {
            ComLine line = ComLine.parse(a.get(2));
            if (line == null) throw new IllegalArgumentException("That is not an exchange. Expected r:XXXX s:XXXX ...");
            return show(VPetDecoder.decode(VPet.named(a.get(1)), line.received()));
        }
        System.out.println(USAGE);
        return 1;
    }

    private static int listen(String port, VPet p, List<String> options, boolean esp, boolean emulated)
            throws IOException {
        if (!p.isPendulum()) throw new IllegalArgumentException("listen is for pen20 and penz. Use scan for the others.");
        String note = option(options, "note", "").replaceAll("\\s+", " ");
        try (ComLink link = open(port, p, options, esp)) {
            new ComUnit(link, line -> { }).requireDmComm();
            System.out.println("Only connect a V-Pet if this D-Com has passed `check`.");
            System.out.println("Touch the prongs together and start a battle on the Pendulum (60 seconds).");
            System.out.println("The D-Com only listens, so expect the Pendulum to give up with an error.");
            List<ComLine> heard = new ComUnit(link, line -> {
                System.out.println(line);
                if (!emulated) save("LISTEN " + p, line + (note.isEmpty() ? "" : "\t" + note));
            }).listen(3, 60_000);
            List<Integer> words = heard.stream().flatMap(c -> c.received().stream()).distinct().toList();
            if (words.isEmpty()) {
                System.out.println(heard.isEmpty()
                        ? "Heard nothing. Check the contact; some Pendulums may also wait for the D-Com to speak first."
                        : "Heard only broken words. Clean the prongs and hold them steady.");
                return 2;
            }
            for (int w : words) {
                String version = p.versionName(p.versionIn(w));
                System.out.printf("%04X: %s%n", w, version == null
                        ? "does not look like a " + p.label + "'s first word" : p.label + ", probably " + version);
            }
            System.out.println("This does not say which Digimon it is: that comes after the first word.");
            return 0;
        }
    }

    private static EmulatedComLink.Fault fault(List<String> options) {
        String fault = option(options, "fault", "none");
        for (EmulatedComLink.Fault f : EmulatedComLink.Fault.values()) if (f.name().equalsIgnoreCase(fault)) return f;
        throw new IllegalArgumentException("Unknown fault '" + fault + "'.");
    }

    private static boolean isEmulated(String port) {
        return port.toLowerCase().startsWith("sim:");
    }

    private static ComLink open(String port, VPet vpet, List<String> options, boolean esp) throws IOException {
        if (!isEmulated(port)) return SerialComLink.open(port, esp);
        for (String o : options) {
            if (o.startsWith("--effort=") && vpet != VPet.ORIGINAL || o.startsWith("--power=") && vpet == VPet.ORIGINAL
                    || o.startsWith("--tamer=") && vpet != VPet.DM20) {
                throw new IllegalArgumentException(o + " does not apply to this V-Pet.");
            }
        }
        int strength = Integer.parseInt(option(options, vpet == VPet.ORIGINAL ? "effort" : "power", "-1"));
        int[] words = EmulatedVPet.words(vpet, port.substring(4), option(options, "tamer", "LINK"), strength);
        return new EmulatedComLink(vpet, words, fault(options), 2000);
    }

    private static String option(List<String> options, String name, String otherwise) {
        String start = "--" + name + "=";
        for (String o : options) if (o.startsWith(start)) return o.substring(start.length());
        return otherwise;
    }

    private static int ports() {
        SerialPort[] ports = SerialPort.getCommPorts();
        if (ports.length == 0) System.out.println("No serial ports found.");
        for (SerialPort p : ports) {
            System.out.printf("%s  %s  [%04X:%04X]%s%n", p.getSystemPortName(), p.getDescriptivePortName(),
                    p.getVendorID() & 0xFFFF, p.getProductID() & 0xFFFF,
                    SerialComLink.isEsp32(p) ? "  ESP32 board, not a D-Com" : "");
        }
        return 0;
    }

    private static int show(ScanResult r) {
        if (!r.ok()) {
            System.out.println(r.status() + ": " + r.message());
            return 2;
        }
        System.out.println(r.digimon().name() + "  (stage " + r.digimon().stage() + ", " + r.attribute() + ")");
        System.out.println("  V-Pet: " + r.vpet().label + ", version "
                + (r.vpet().isPendulum() ? r.vpet().versionName(r.version()) : "code " + r.version()));
        if (r.power() >= 0) System.out.println("  Power: " + r.power());
        if (r.effort() >= 0) System.out.println("  Effort: " + r.effort());
        if (r.tamer() != null) System.out.println("  Tamer: " + r.tamer());
        System.out.println("  Partner level: " + PartnerLevel.of(r));
        String id = r.digimon().digimobsId();
        System.out.println("  Digimobs: " + (id == null ? "not in the mod" : id));
        return 0;
    }

    private static void save(String source, String line) {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        try {
            Path dir = Files.createDirectories(Path.of("captures"));
            Files.writeString(dir.resolve(now.toLocalDate() + ".txt"), now + "\t" + source + "\t" + line + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("Could not save the capture: " + e.getMessage());
        }
    }
}
