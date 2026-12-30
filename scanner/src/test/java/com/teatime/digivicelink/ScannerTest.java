package com.teatime.digivicelink;

import static org.junit.jupiter.api.Assertions.*;

import com.teatime.digivicelink.ScanResult.Status;
import java.util.*;
import org.junit.jupiter.api.Test;

class ScannerTest {
    /** A DMComm unit with a V-Pet that starts battles. It fails the first {@code cutOff} tries part-way. */
    static class FakeCom implements ComLink {
        final Deque<String> out = new ArrayDeque<>();
        final List<String> sent = new ArrayList<>();
        final int[] vpetWords;
        final List<Integer> replies = new ArrayList<>();
        int cutOff;
        List<String> voltage = List.of();
        FakeCom(int... vpetWords) { this.vpetWords = vpetWords; }
        @Override public void send(String line) {
            sent.add(line);
            out.add("got " + line.length() + " bytes: " + line + " -> ...");
            if (line.equals("t")) { out.addAll(voltage); return; }
            if (!line.startsWith("V2")) { out.add("(paused)"); return; }
            out.add("t");
            for (; cutOff > 0; cutOff--) out.add(run(line, 1) + "t:-1 ");
            out.add(run(line, vpetWords.length) + (vpetWords.length > 0 ? "t " : ""));
        }
        String run(String code, int count) {
            ReplyMaker side = new ReplyMaker(code);
            StringBuilder b = new StringBuilder();
            replies.clear();
            for (int i = 0; i < count; i++) {
                b.append(String.format("r:%04X ", vpetWords[i]));
                Integer reply = side.reply(vpetWords[i]);
                if (reply != null) { replies.add(reply); b.append(String.format("s:%04X ", reply)); }
            }
            return b.toString();
        }
        @Override public String readLine(long timeout) { return out.poll(); }
        @Override public void close() {}
    }

    static ScanResult scan(FakeCom com, VPet vpet) throws Exception {
        return new ComUnit(com, s -> {}).scan(vpet, 1000);
    }

    static int[] original(int slot, int effort, int version, int outcome) {
        int a = effort << 4 | slot, b = version << 4 | outcome;
        return new int[] {(a ^ 0xFF) << 8 | a, (b ^ 0xFF) << 8 | b};
    }

    /** Builds a V-Pet-side DM20 message with a correct checksum. */
    static int[] dm20(int version, int mode, int index, int attribute, int power) {
        int[] w = {0x0F08, 0x0E05, 0x8000 | mode << 8 | version << 4 | 0xE, index << 6 | attribute << 4 | 0xE,
                0x11FE, power << 4 | 0xE, 0xE, 0xE, 0xE, 0x05AE};
        int sum = 0;
        for (int v : w) for (int x = v; x != 0; x >>= 4) sum += x & 15;
        w[9] |= (-sum & 15) << 12;
        return w;
    }

    @Test void tableHasKnownEntries() {
        assertEquals(154, Digimon.count());
        assertEquals("Agumon", Digimon.byIndex(2).name());
        assertEquals("Devidramon", Digimon.byIndex(70).name());
        assertEquals("Omegamon", Digimon.byIndex(133).name());
        assertNull(Digimon.byIndex(154));
    }

    @Test void originalSlotsMatchKnownDigimon() throws Exception {
        Object[][] known = {{3, 0, "Agumon"}, {5, 0, "Greymon"}, {11, 0, "Numemon"}, {14, 0, "Monzaemon"},
                {5, 1, "Kabuterimon"}, {3, 4, "Gazimon"}, {14, 4, "Ex-Tyranomon"}};
        for (Object[] k : known) {
            ScanResult r = scan(new FakeCom(original((int) k[0], 2, (int) k[1], 1)), VPet.ORIGINAL);
            assertTrue(r.ok(), r.message());
            assertEquals(k[2], r.digimon().name());
            assertEquals(2, r.effort());
            assertEquals((int) k[1] + 1, r.version());
        }
    }

    @Test void originalReplyIsValidAndMirrorsTheOutcome() throws Exception {
        FakeCom com = new FakeCom(original(5, 1, 0, 1));
        scan(com, VPet.ORIGINAL);
        assertEquals(List.of(0xFC03, 0xFD02), com.replies);
        com = new FakeCom(original(5, 1, 0, 2));
        scan(com, VPet.ORIGINAL);
        assertEquals(List.of(0xFC03, 0xFE01), com.replies);
    }

    @Test void dm20ScanReadsEverything() throws Exception {
        FakeCom com = new FakeCom(dm20(0, 0, 4, 0, 91));
        ScanResult r = scan(com, VPet.DM20);
        assertTrue(r.ok(), r.message());
        assertEquals("Greymon", r.digimon().name());
        assertEquals("Vaccine", r.attribute());
        assertEquals(91, r.power());
        assertEquals("HOEN", r.tamer());
        int sum = 0;
        for (int v : com.replies) for (int x = v; x != 0; x >>= 4) sum += x & 15;
        assertEquals(10, com.replies.size());
        assertEquals(0, sum & 15, "our reply needs a good checksum too");
        assertEquals(0xA5E, com.replies.get(9) & 0xFFF, "hits are the inverse of the V-Pet's");
        assertEquals("p", com.sent.get(com.sent.size() - 1), "the com is paused afterwards");
    }

    /** Real published DM20 codes (ACom Wiki / Humulos): these are copies, so only their indexes can be checked. */
    @Test void publishedDm20IndexesMatchTheTable() {
        Map<Integer, String> known = Map.of(0x03AE, "Blitz Greymon", 0x07DE, "Cres Garurumon", 0x0F8E, "Aegisdramon",
                0x13AE, "Mugendramon", 0x17CE, "Slayerdramon", 0x18AE, "Breakdramon", 0x1A0E, "Apollomon",
                0x1B1E, "Dianamon", 0x1C0E, "Taichi's War Greymon", 0x1D1E, "Yamato's Metal Garurumon");
        known.forEach((word, name) -> {
            Digimon d = Digimon.byIndex(word >> 6);
            assertEquals(name, d.name());
            assertEquals(List.of("Vaccine", "Data", "Virus", "Free").indexOf(d.attribute()), word >> 4 & 3);
        });
    }

    @Test void retriesAfterABrokenContact() throws Exception {
        FakeCom com = new FakeCom(dm20(1, 0, 18, 1, 18));
        com.cutOff = 2;
        assertEquals("Gabumon", scan(com, VPet.DM20).digimon().name());
    }

    @Test void refusesBadOrUnsupportedData() throws Exception {
        int[] flipped = dm20(0, 0, 4, 0, 91);
        flipped[3] ^= 0x40;
        assertEquals(Status.BAD_DATA, scan(new FakeCom(flipped), VPet.DM20).status());
        assertEquals(Status.UNSUPPORTED, scan(new FakeCom(dm20(0, 2, 4, 0, 91)), VPet.DM20).status());
        assertEquals(Status.UNSUPPORTED, scan(new FakeCom(original(14, 7, 15, 1)), VPet.ORIGINAL).status());
        assertEquals(Status.BAD_DATA, scan(new FakeCom(original(5, 1, 0, 1)), VPet.DM20).status());
        assertEquals(Status.BAD_DATA, scan(new FakeCom(dm20(0, 0, 4, 0, 91)), VPet.ORIGINAL).status());
        assertEquals(Status.INCOMPLETE, scan(new FakeCom(), VPet.DM20).status());
    }

    @Test void ignoresEchoAndStatusLines() {
        assertNull(ComLine.parse("got 14 bytes: V2-FC03-F^30^3 -> V2-[2 packets]"));
        assertNull(ComLine.parse("too late"));
        assertTrue(ComLine.parse("r:FC03 s:FC03 t:-1 ").brokenOff());
    }

    @Test void codesFitTheFirmwareBuffer() {
        for (VPet t : VPet.values()) assertTrue(t.code.length() < 64);
    }

    @Test void voltageCheckOnlyPassesACleanResult() throws Exception {
        assertTrue(voltage("Enabled high (40ms): 560 units = 2.6-2.9V", "D-Com detected").safe());
        assertFalse(voltage("Enabled high (40ms): 700 units = 3.2-3.6V WARNING", "D-Com detected").safe());
        assertFalse(voltage("Circuit not recognised").safe());
        assertFalse(voltage().safe());
    }

    @Test void identifiesOnlyDmCommUnits() throws Exception {
        assertTrue(new ComUnit(new FakeCom(), s -> {}).identify());
        FakeCom pet = new FakeCom() {
            @Override public void send(String line) { out.add("Commands: backup, restore CODE"); }
        };
        assertFalse(new ComUnit(pet, s -> {}).identify());
    }

    static ScanResult emulate(int[] words, EmulatedComLink.Fault fault, VPet vpet) throws Exception {
        return new ComUnit(new EmulatedComLink(words, fault, 20), s -> {}).scan(vpet, 400);
    }

    @Test void emulatedVPetsMatchTheIndependentBuilders() {
        assertArrayEquals(dm20(0, 0, 4, 0, 91), EmulatedVPet.dm20(Digimon.find("greymon"), "HOEN", 91));
        assertArrayEquals(original(5, 2, 1, 1), EmulatedVPet.original(Digimon.find("Kabuterimon"), 2));
    }

    @Test void everyDigimonThatCanBattleSurvivesAnEmulatedScan() {
        int dm20 = 0, original = 0;
        for (int i = 0; i < Digimon.count(); i++) {
            Digimon d = Digimon.byIndex(i);
            assertEquals(d, Digimon.find(d.name()), "names must be unique");
            if (d.stage().equals("I") || d.stage().equals("II")) {
                assertThrows(IllegalArgumentException.class, () -> EmulatedVPet.dm20(d, "LINK", 0));
                continue;
            }
            ScanResult r = VPetDecoder.decode(VPet.DM20, boxed(EmulatedVPet.dm20(d, "LINK", 200)));
            assertEquals(d, r.digimon(), r.message());
            assertEquals(d.attribute(), r.attribute());
            assertEquals("LINK", r.tamer());
            dm20++;
            if (i < 80 && i % 16 < 14) {
                assertEquals(d, VPetDecoder.decode(VPet.ORIGINAL, boxed(EmulatedVPet.original(d, 4))).digimon());
                original++;
            }
        }
        assertTrue(dm20 > 100);
        assertEquals(60, original);
    }

    @Test void emulatedFaultsBehaveLikeTheRealOnes() throws Exception {
        int[] w = EmulatedVPet.dm20(Digimon.find("Greymon"), "LINK", 91);
        assertTrue(emulate(w, EmulatedComLink.Fault.NONE, VPet.DM20).ok());
        assertTrue(emulate(w, EmulatedComLink.Fault.LOOSE, VPet.DM20).ok());
        assertEquals(Status.BAD_DATA, emulate(w, EmulatedComLink.Fault.GARBLED, VPet.DM20).status());
        assertEquals(Status.INCOMPLETE, emulate(w, EmulatedComLink.Fault.SILENT, VPet.DM20).status());
        assertTrue(new ComUnit(new EmulatedComLink(w, EmulatedComLink.Fault.NONE, 0), s -> {}).checkVoltage().safe());
        assertFalse(new ComUnit(new EmulatedComLink(w, EmulatedComLink.Fault.VOLTAGE, 0), s -> {}).checkVoltage().safe());
        assertTrue(new ComUnit(new EmulatedComLink(w, EmulatedComLink.Fault.NONE, 0), s -> {}).identify());
        assertFalse(new ComUnit(new EmulatedComLink(w, EmulatedComLink.Fault.STRANGER, 0), s -> {}).identify());
    }

    static List<ComLine> listen(EmulatedComLink.Fault fault, List<String> sent) throws Exception {
        ComLink unit = new EmulatedComLink(new int[] {0x006E, 0x388E}, fault, 20);
        ComLink com = new ComLink() {
            @Override public void send(String line) throws java.io.IOException { sent.add(line); unit.send(line); }
            @Override public String readLine(long timeout) throws java.io.IOException { return unit.readLine(timeout); }
            @Override public void close() {}
        };
        return new ComUnit(com, s -> {}).listen(3, 400);
    }

    @Test void listeningNeverAnswersTheVPet() throws Exception {
        List<String> sent = new ArrayList<>();
        List<ComLine> heard = listen(EmulatedComLink.Fault.NONE, sent);
        assertEquals(List.of("V0", "p"), sent, "V0 is the only code that cannot answer");
        assertEquals(3, heard.size());
        for (ComLine c : heard) {
            assertEquals(List.of(0x006E), c.received());
            assertTrue(c.sent().isEmpty());
        }
    }

    @Test void listeningTellsSilenceFromBadContact() throws Exception {
        assertTrue(listen(EmulatedComLink.Fault.SILENT, new ArrayList<>()).isEmpty());
        List<ComLine> loose = listen(EmulatedComLink.Fault.LOOSE, new ArrayList<>());
        assertTrue(loose.get(0).brokenOff());
        assertTrue(loose.get(0).received().isEmpty());
        assertEquals(List.of(0x006E), loose.get(loose.size() - 1).received());
    }

    /** First words of published codes (Humulos). */
    @Test void firstWordGivesThePendulumVersion() {
        assertEquals("Silver Black", Pendulum.PEN20.version(0x006E));
        assertEquals("Dukemon Color", Pendulum.PEN20.version(0x008E));
        assertEquals("Nature Spirits", Pendulum.PENZ.version(0x836E));
        assertEquals("Virus Busters", Pendulum.PENZ.version(0x83BE));
        assertNull(Pendulum.PEN20.version(0x00AE), "version 10 is only a Pendulum Z");
        assertNull(Pendulum.PENZ.version(0x0F08), "a DM20 starts with its tamer name");
        assertNull(Pendulum.PENZ.version(0x835E));
    }

    @Test void digimobsMapCoversTheVPets() {
        assertEquals("greymon", DigimobsSpecies.idFor(Digimon.find("Greymon")));
        assertEquals("metalgreymonvirus", DigimobsSpecies.idFor(Digimon.byIndex(11)), "the Ver.1 one is the Virus kind");
        assertEquals("metalgreymon", DigimobsSpecies.idFor(Digimon.byIndex(111)), "Taichi's is the Vaccine kind");
        assertEquals("omnimon", DigimobsSpecies.idFor(Digimon.find("Omegamon")));
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < Digimon.count(); i++) {
            Digimon d = Digimon.byIndex(i);
            if (!d.stage().equals("I") && !d.stage().equals("II") && DigimobsSpecies.idFor(d) == null) missing.add(d.name());
        }
        assertEquals(12, missing.size(), missing.toString());
    }

    static int level(String name, int power) {
        return PartnerLevel.of(VPetDecoder.decode(VPet.DM20, boxed(EmulatedVPet.dm20(Digimon.find(name), "LINK", power))));
    }

    @Test void powerBecomesALevelWithinTheStage() {
        assertEquals(11, level("Betamon", 10));
        assertEquals(21, level("Agumon", 39));
        assertEquals(22, level("Greymon", 40));
        assertEquals(35, level("Greymon", 200), "a strong Champion is still a Champion");
        assertEquals(36, level("Mamemon", 0));
        assertEquals(100, level("Omegamon", 255));
        for (int p = 1; p < 256; p++) assertTrue(level("Greymon", p) >= level("Greymon", p - 1));
        assertEquals(22, PartnerLevel.of(VPetDecoder.decode(VPet.ORIGINAL, boxed(original(5, 0, 0, 1)))));
        assertEquals(35, PartnerLevel.of(VPetDecoder.decode(VPet.ORIGINAL, boxed(original(5, 4, 0, 1)))));
    }

    static List<Integer> boxed(int[] words) {
        return Arrays.stream(words).boxed().toList();
    }

    static ComUnit.VoltageCheck voltage(String... lines) throws Exception {
        FakeCom com = new FakeCom();
        com.voltage = List.of(lines);
        return new ComUnit(com, s -> {}).checkVoltage();
    }
}
