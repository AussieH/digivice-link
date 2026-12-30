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
              scan COM5 dm20|original           scan a V-Pet, then start a battle on the V-Pet
              decode dm20|original "r:.... ..." decode a saved exchange

            scan and check refuse ESP32 boards; add --allow-esp32 to override.

            No D-Com? Use sim:<Digimon> in place of the port, for example: scan sim:Greymon dm20
              --tamer=LINK  --power=91       DM20 only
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
            if (!o.equals("--allow-esp32") && !(emulated && o.matches("--(tamer|power|effort|fault)=.*"))) {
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
            VPet vpet = vpet(a.get(2));
            try (ComLink link = open(a.get(1), vpet, options, esp)) {
                new ComUnit(link, line -> { }).requireDmComm();
                System.out.println("Touch the prongs together and start a battle on the V-Pet (60 seconds).");
                return show(new ComUnit(link, line -> {
                    System.out.println(line);
                    if (!emulated) save(vpet, line); // captures/ holds real scans only
                }).scan(vpet, 60_000));
            }
        }
        if (command.equals("decode") && a.size() == 3) {
            ComLine line = ComLine.parse(a.get(2));
            if (line == null) throw new IllegalArgumentException("That is not an exchange. Expected r:XXXX s:XXXX ...");
            return show(VPetDecoder.decode(vpet(a.get(1)), line.received()));
        }
        System.out.println(USAGE);
        return 1;
    }

    private static boolean isEmulated(String port) {
        return port.toLowerCase().startsWith("sim:");
    }

    private static ComLink open(String port, VPet vpet, List<String> options, boolean esp) throws IOException {
        if (!isEmulated(port)) return SerialComLink.open(port, esp);
        String name = port.substring(4);
        Digimon d = Digimon.find(name);
        if (d == null) throw new IllegalArgumentException("Unknown Digimon '" + name + "'.");
        boolean dm20 = vpet == VPet.DM20;
        for (String o : options) {
            if (dm20 ? o.startsWith("--effort=") : o.matches("--(tamer|power)=.*")) {
                throw new IllegalArgumentException(o + " does not apply to this V-Pet.");
            }
        }
        int[] words = dm20
                ? EmulatedVPet.dm20(d, option(options, "tamer", "LINK"),
                        Integer.parseInt(option(options, "power", String.valueOf(Math.max(0, d.minPower())))))
                : EmulatedVPet.original(d, Integer.parseInt(option(options, "effort", "0")));
        String fault = option(options, "fault", "none");
        for (EmulatedComLink.Fault f : EmulatedComLink.Fault.values()) {
            if (f.name().equalsIgnoreCase(fault)) return new EmulatedComLink(words, f, 2000);
        }
        throw new IllegalArgumentException("Unknown fault '" + fault + "'.");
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
        System.out.println("  V-Pet: " + r.vpet().label + ", version code " + r.version());
        if (r.power() >= 0) System.out.println("  Power: " + r.power());
        if (r.effort() >= 0) System.out.println("  Effort: " + r.effort());
        if (r.tamer() != null) System.out.println("  Tamer: " + r.tamer());
        System.out.println("  Partner level: " + PartnerLevel.of(r));
        String id = DigimobsSpecies.idFor(r.digimon());
        System.out.println("  Digimobs: " + (id == null ? "not in the mod" : id));
        return 0;
    }

    private static VPet vpet(String name) {
        for (VPet t : VPet.values()) if (t.name().equalsIgnoreCase(name)) return t;
        throw new IllegalArgumentException("Unknown V-Pet '" + name + "'. Use dm20 or original.");
    }

    private static void save(VPet vpet, String line) {
        if (ComLine.parse(line) == null) return;
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        try {
            Path dir = Files.createDirectories(Path.of("captures"));
            Files.writeString(dir.resolve(now.toLocalDate() + ".txt"), now + "\t" + vpet + "\t" + line + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("Could not save the capture: " + e.getMessage());
        }
    }
}
