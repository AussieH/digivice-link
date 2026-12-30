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
        assertEquals(154, Roster.DM20.all().size());
        assertEquals("Agumon", Roster.DM20.byIndex(2).name());
        assertEquals("Devidramon", Roster.DM20.byIndex(70).name());
        assertEquals("Omegamon", Roster.DM20.byIndex(133).name());
        assertNull(Roster.DM20.byIndex(154));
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
            Digimon d = Roster.DM20.byIndex(word >> 6);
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
        assertTrue(VPet.openingCode(9).length() < 64);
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
        return new ComUnit(new EmulatedComLink(vpet, words, fault, 20), s -> {}).scan(vpet, 400);
    }

    @Test void emulatedVPetsMatchTheIndependentBuilders() {
        assertArrayEquals(dm20(0, 0, 4, 0, 91), EmulatedVPet.dm20(Roster.DM20.find("greymon"), "HOEN", 91));
        assertArrayEquals(original(5, 2, 1, 1), EmulatedVPet.original(Roster.DM20.find("Kabuterimon"), 2));
    }

    @Test void everyDigimonThatCanBattleSurvivesAnEmulatedScan() {
        int dm20 = 0, original = 0;
        for (int i = 0; i < Roster.DM20.all().size(); i++) {
            Digimon d = Roster.DM20.byIndex(i);
            assertEquals(d, Roster.DM20.find(d.name()), "names must be unique");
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
        int[] w = EmulatedVPet.dm20(Roster.DM20.find("Greymon"), "LINK", 91);
        assertTrue(emulate(w, EmulatedComLink.Fault.NONE, VPet.DM20).ok());
        assertTrue(emulate(w, EmulatedComLink.Fault.LOOSE, VPet.DM20).ok());
        assertEquals(Status.BAD_DATA, emulate(w, EmulatedComLink.Fault.GARBLED, VPet.DM20).status());
        assertEquals(Status.INCOMPLETE, emulate(w, EmulatedComLink.Fault.SILENT, VPet.DM20).status());
        assertTrue(new ComUnit(new EmulatedComLink(VPet.DM20, w, EmulatedComLink.Fault.NONE, 0), s -> {}).checkVoltage().safe());
        assertFalse(new ComUnit(new EmulatedComLink(VPet.DM20, w, EmulatedComLink.Fault.VOLTAGE, 0), s -> {}).checkVoltage().safe());
        assertTrue(new ComUnit(new EmulatedComLink(VPet.DM20, w, EmulatedComLink.Fault.NONE, 0), s -> {}).identify());
        assertFalse(new ComUnit(new EmulatedComLink(VPet.DM20, w, EmulatedComLink.Fault.STRANGER, 0), s -> {}).identify());
    }

    @Test void publishedPendulumCodesDecode() {
        // Humulos: each code is for the named Digimon (or, for the Z, its version's own Child).
        assertEquals("Alphamon", decode(VPet.PEN20, "006E-388E-000E-000E-000E-000E-000E-000E-000E", 0xCF0E, 12).digimon().name());
        assertEquals("Terriermon", decode(VPet.PEN20, "006E-2D4E-000E-000E-000E-000E-000E-000E-000E", 0xCF0E, 12).digimon().name());
        assertEquals("Agumon Hakase", decode(VPet.PEN20, "008E-2A8E-000E-000E-000E-000E-000E-000E-000E", 0xCF0E, 12).digimon().name());
        assertEquals("Sunarizamon", decode(VPet.PENZ, "836E-212E-288E-182E-018E", 0x800E, 8).digimon().name());
        assertEquals("Sangomon", decode(VPet.PENZ, "837E-279E-BCEE-14BE-00EE", 0x800E, 8).digimon().name());
        assertEquals("Ghostmon", decode(VPet.PENZ, "838E-2D9E-45BE-156E-00EE", 0x800E, 8).digimon().name());
    }

    static ScanResult decode(VPet vpet, String start, int last, int target) {
        List<Integer> w = new ArrayList<>();
        for (String s : start.split("-")) w.add(Integer.parseInt(s, 16));
        w.add(last & 0xFFF);
        int sum = 0;
        for (int v : w) for (int x = v; x != 0; x >>= 4) sum += x & 15;
        w.set(w.size() - 1, last & 0xFFF | (target - sum & 15) << 12);
        ScanResult r = VPetDecoder.decode(vpet, w);
        assertTrue(r.ok(), r.message());
        return r;
    }

    @Test void everyPendulumDigimonSurvivesAScan() {
        int[] count = new int[2];
        for (VPet vpet : List.of(VPet.PEN20, VPet.PENZ)) {
            for (int version = 6; vpet.versionName(version) != null; version++) {
                for (Digimon d : vpet.roster(version).all()) {
                    if (d.stage().equals("I") || vpet == VPet.PEN20 && d.isBaby()) continue;
                    for (int power : new int[] {0, 90, 255}) {
                        int[] w = vpet == VPet.PEN20 ? EmulatedVPet.pen20(d, version, power) : EmulatedVPet.penz(d, version, power);
                        ScanResult r = VPetDecoder.decode(vpet, boxed(w));
                        assertEquals(d, r.digimon(), r.message());
                        assertEquals(power, r.power());
                        assertEquals(version, r.version());
                        assertEquals(d.attribute(), r.attribute());
                        assertTrue(PartnerLevel.of(r) >= 6 && PartnerLevel.of(r) <= 100);
                    }
                    count[vpet == VPet.PEN20 ? 0 : 1]++;
                }
            }
        }
        assertArrayEquals(new int[] {224 * 4, 97 * 6}, count);
    }

    /** Runs a scan of a pretend Pendulum and returns every code that was sent to the com unit. */
    static ScanResult pendulum(VPet vpet, int[] words, boolean opens, EmulatedComLink.Fault fault, List<String> sent) throws Exception {
        EmulatedComLink unit = new EmulatedComLink(vpet, words, fault, 20);
        unit.pen20Opens = opens;
        return new ComUnit(recording(unit, sent), s -> {}).scan(vpet, 900);
    }

    static ComLink recording(ComLink unit, List<String> sent) {
        return new ComLink() {
            @Override public void send(String line) throws java.io.IOException { sent.add(line); unit.send(line); }
            @Override public String readLine(long timeout) throws java.io.IOException { return unit.readLine(timeout); }
            @Override public void close() {}
        };
    }

    @Test void ver20thIsReadWhoeverSpeaksFirst() throws Exception {
        int[] w = EmulatedVPet.pen20(Roster.PEN20.find("Greymon"), 8, 60);
        List<String> sent = new ArrayList<>();
        ScanResult r = pendulum(VPet.PEN20, w, false, EmulatedComLink.Fault.NONE, sent);
        assertEquals("Greymon", r.digimon().name(), r.message());
        assertEquals("PEN20:8", r.vpetKey());
        assertEquals(List.of(VPet.openingCode(6), VPet.openingCode(8), "p"), sent, "it asks again as the V-Pet's own version");
        sent.clear();
        r = pendulum(VPet.PEN20, w, true, EmulatedComLink.Fault.NONE, sent);
        assertEquals("Greymon", r.digimon().name(), r.message());
        assertEquals(List.of(VPet.openingCode(6), VPet.PEN20.code, "p"), sent, "then it waits for the V-Pet instead");
    }

    @Test void pendulumFaultsAreRefused() throws Exception {
        int[] p = EmulatedVPet.pen20(Roster.PEN20.find("Greymon"), 6, 60), z = EmulatedVPet.penz(Roster.PENZ2.find("Guilmon"), 11, 10);
        for (EmulatedComLink.Fault f : List.of(EmulatedComLink.Fault.NONE, EmulatedComLink.Fault.LOOSE)) {
            assertTrue(pendulum(VPet.PEN20, p, false, f, new ArrayList<>()).ok());
            assertEquals("Guilmon", pendulum(VPet.PENZ, z, false, f, new ArrayList<>()).digimon().name());
        }
        assertEquals(Status.BAD_DATA, pendulum(VPet.PEN20, p, false, EmulatedComLink.Fault.GARBLED, new ArrayList<>()).status());
        assertEquals(Status.BAD_DATA, pendulum(VPet.PENZ, z, false, EmulatedComLink.Fault.GARBLED, new ArrayList<>()).status());
        List<String> sent = new ArrayList<>();
        assertEquals(Status.INCOMPLETE, pendulum(VPet.PEN20, p, false, EmulatedComLink.Fault.SILENT, sent).status());
        assertEquals("p", sent.get(sent.size() - 1));
    }

    /** Checksums as the firmware works them out: our own answers must be valid messages too. */
    @Test void ourAnswersToPendulumsAreValid() {
        int[] p = EmulatedVPet.pen20(Roster.PEN20.find("Greymon"), 9, 60), z = EmulatedVPet.penz(Roster.PENZ2.find("Guilmon"), 11, 10);
        int[] mine = answers(VPet.PEN20.code, p);
        assertEquals(12, VPetDecoder.digitSum(mine));
        assertEquals(0x009E, mine[0], "same version as the V-Pet");
        assertEquals(0xA5E, mine[9] & 0xFFF, "hits are the inverse of the V-Pet's");
        mine = answers(VPet.PENZ.code, z);
        assertEquals(8, VPetDecoder.digitSum(mine));
        assertEquals(0x03BE, mine[0], "same version as the V-Pet");
        assertEquals(0x15E, mine[5] & 0xFFF, "hits are the inverse of the V-Pet's");
        assertEquals(12, VPetDecoder.digitSum(answers(VPet.openingCode(7), p)));
        // The three Digimon whose published battles unlock something, so we must never answer as one of them.
        for (int unlocks : new int[] {0x388E, 0x2D4E, 0x2A8E}) assertNotEquals(unlocks, answers(VPet.PEN20.code, p)[1]);
    }

    static int[] answers(String code, int[] received) {
        ReplyMaker r = new ReplyMaker(code);
        return Arrays.stream(received).map(r::reply).toArray();
    }

    @Test void pendulumDataMustAgreeWithTheList() {
        int[] p = EmulatedVPet.pen20(Roster.PEN20.find("Greymon"), 6, 60);
        p[1] ^= 0x10; // another attribute
        p[9] = p[9] & 0xFFF | (12 - VPetDecoder.digitSum(p) + (p[9] >> 12) & 15) << 12;
        assertEquals(Status.UNSUPPORTED, VPetDecoder.decode(VPet.PEN20, boxed(p)).status());
        int[] z = EmulatedVPet.penz(Roster.PENZ1.find("Gaomon"), 6, 8);
        assertEquals(Status.BAD_DATA, VPetDecoder.decode(VPet.PEN20, boxed(z)).status());
        assertTrue(VPetDecoder.decode(VPet.PEN20, boxed(z)).message().contains("penz"), "it names the right kind");
        assertEquals(Status.BAD_DATA, VPetDecoder.decode(VPet.PENZ, boxed(EmulatedVPet.dm20(Roster.DM20.byIndex(4), "LINK", 91))).status());
        assertEquals(Status.UNSUPPORTED, scanDm20Version(7).status(), "a Ver.20th in the DM20's format uses other numbers");
    }

    static ScanResult scanDm20Version(int version) {
        return VPetDecoder.decode(VPet.DM20, boxed(dm20(version, 0, 4, 0, 91)));
    }

    static List<ComLine> listen(EmulatedComLink.Fault fault, List<String> sent) throws Exception {
        EmulatedComLink unit = new EmulatedComLink(VPet.PEN20, new int[] {0x006E, 0x388E}, fault, 20);
        unit.pen20Opens = true;
        return new ComUnit(recording(unit, sent), s -> {}).listen(3, 400);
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
        assertEquals("Silver Black", VPet.PEN20.versionName(VPet.PEN20.versionIn(0x006E)));
        assertEquals("Dukemon Color", VPet.PEN20.versionName(VPet.PEN20.versionIn(0x008E)));
        assertEquals("Nature Spirits", VPet.PENZ.versionName(VPet.PENZ.versionIn(0x836E)));
        assertEquals("Virus Busters", VPet.PENZ.versionName(VPet.PENZ.versionIn(0x83BE)));
        assertEquals(-1, VPet.PEN20.versionIn(0x00AE), "version 10 is only a Pendulum Z");
        assertEquals(-1, VPet.PENZ.versionIn(0x0F08), "a DM20 starts with its tamer name");
        assertEquals(-1, VPet.PENZ.versionIn(0x835E));
    }

    @Test void digimobsMapCoversTheVPets() {
        assertEquals("greymon", Roster.DM20.find("Greymon").digimobsId());
        assertEquals("metalgreymonvirus", Roster.DM20.byIndex(11).digimobsId(), "the Ver.1 one is the Virus kind");
        assertEquals("metalgreymon", Roster.DM20.byIndex(111).digimobsId(), "Taichi's is the Vaccine kind");
        assertEquals("omnimon", Roster.DM20.find("Omegamon").digimobsId());
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < Roster.DM20.all().size(); i++) {
            Digimon d = Roster.DM20.byIndex(i);
            if (!d.stage().equals("I") && !d.stage().equals("II") && d.digimobsId() == null) missing.add(d.name());
        }
        assertEquals(12, missing.size(), missing.toString());
    }

    static int level(String name, int power) {
        return PartnerLevel.of(VPetDecoder.decode(VPet.DM20, boxed(EmulatedVPet.dm20(Roster.DM20.find(name), "LINK", power))));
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

    @Test void aPendulumZHasItsOwnPowerScale() {
        assertEquals(6, pendulumLevel(VPet.PENZ, "Wanyamon", 2));
        assertEquals(22, pendulumLevel(VPet.PENZ, "Unimon", 26));
        assertEquals(35, pendulumLevel(VPet.PENZ, "Unimon", 63));
        assertEquals(46, pendulumLevel(VPet.PENZ, "Ofanimon", 116));
        assertEquals(22, pendulumLevel(VPet.PEN20, "Greymon", 40));
        assertEquals(36, pendulumLevel(VPet.PEN20, "Andromon", 100));
        assertEquals(100, pendulumLevel(VPet.PEN20, "Alphamon", 255));
    }

    static int pendulumLevel(VPet vpet, String name, int power) {
        return PartnerLevel.of(VPetDecoder.decode(vpet, boxed(EmulatedVPet.words(vpet, name, "", power))));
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
