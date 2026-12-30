package com.teatime.digivicelink.forge;

import com.fazecast.jSerialComm.SerialPort;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.teatime.digivicelink.ComLine;
import com.teatime.digivicelink.ComLink;
import com.teatime.digivicelink.ComUnit;
import com.teatime.digivicelink.Digimon;
import com.teatime.digivicelink.EmulatedComLink;
import com.teatime.digivicelink.EmulatedVPet;
import com.teatime.digivicelink.ScanResult;
import com.teatime.digivicelink.SerialComLink;
import com.teatime.digivicelink.VPet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

/** Client side: talks to the com unit on a background thread and sends the V-Pet's words to the server. */
final class ClientScans {
    private interface Job {
        void run() throws Exception;
    }

    private static final AtomicBoolean BUSY = new AtomicBoolean();
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> CHECKED_PORTS;
    private static final ForgeConfigSpec SPEC;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        CHECKED_PORTS = b.comment("Ports whose com unit passed the voltage test. Filled in by /digivicescan check.")
                .defineListAllowEmpty(List.of("checkedPorts"), List::of, o -> o instanceof String);
        SPEC = b.build();
    }

    private ClientScans() {}

    static void register() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, SPEC);
        MinecraftForge.EVENT_BUS.addListener(ClientScans::commands);
    }

    private static void commands(RegisterClientCommandsEvent event) {
        var vpets = Arrays.stream(VPet.values()).map(t -> t.name().toLowerCase()).toList();
        event.getDispatcher().register(Commands.literal("digivicescan")
                .then(Commands.literal("check").then(Commands.argument("port", StringArgumentType.word())
                        .suggests((c, s) -> SharedSuggestionProvider.suggest(ports(), s))
                        .executes(c -> check(StringArgumentType.getString(c, "port")))))
                .then(Commands.literal("vpet").then(Commands.argument("port", StringArgumentType.word())
                        .suggests((c, s) -> SharedSuggestionProvider.suggest(ports(), s))
                        .then(Commands.argument("vpet", StringArgumentType.word())
                                .suggests((c, s) -> SharedSuggestionProvider.suggest(vpets, s))
                                .executes(c -> scan(StringArgumentType.getString(c, "port"),
                                        StringArgumentType.getString(c, "vpet"))))))
                .then(Commands.literal("emulate").then(Commands.argument("vpet", StringArgumentType.word())
                        .suggests((c, s) -> SharedSuggestionProvider.suggest(vpets, s))
                        .then(Commands.argument("digimon", StringArgumentType.greedyString())
                                .executes(c -> emulate(StringArgumentType.getString(c, "vpet"),
                                        StringArgumentType.getString(c, "digimon")))))));
    }

    /** Lists the ports without opening any. */
    private static List<String> ports() {
        return Arrays.stream(SerialPort.getCommPorts()).filter(p -> !SerialComLink.isEsp32(p))
                .map(SerialPort::getSystemPortName).toList();
    }

    private static int check(String port) {
        return start(() -> {
            say("Testing the voltage. There must be NO V-Pet attached.");
            try (ComLink link = SerialComLink.open(port, false)) {
                ComUnit unit = new ComUnit(link, line -> { });
                unit.requireDmComm();
                ComUnit.VoltageCheck result = unit.checkVoltage();
                List<String> checked = new ArrayList<>(CHECKED_PORTS.get());
                checked.remove(port);
                if (result.safe()) checked.add(port);
                CHECKED_PORTS.set(checked);
                CHECKED_PORTS.save();
                say(result.safe() ? "Safe: " + result.summary() + ". You can connect your V-Pet." : "NOT SAFE: " + result.summary());
            }
        });
    }

    private static int scan(String port, String vpetName) {
        return start(() -> {
            VPet vpet = vpet(vpetName);
            if (!CHECKED_PORTS.get().contains(port)) {
                say("Test the voltage first: detach the V-Pet and use /digivicescan check " + port);
                return;
            }
            try (ComLink link = SerialComLink.open(port, false)) {
                new ComUnit(link, line -> { }).requireDmComm();
                read(link, vpet, false);
            }
        });
    }

    /** The text is a Digimon's name, with an optional power (DM20) or effort (original) after it: "Greymon 90". */
    private static int emulate(String vpetName, String text) {
        return start(() -> {
            VPet vpet = vpet(vpetName);
            int split = text.lastIndexOf(' ');
            boolean strength = split > 0 && text.substring(split + 1).matches("\\d{1,3}");
            String name = strength ? text.substring(0, split) : text;
            int value = strength ? Integer.parseInt(text.substring(split + 1)) : -1;
            Digimon digimon = Digimon.find(name);
            if (digimon == null) throw new IllegalArgumentException("Unknown Digimon: " + name);
            int[] words = vpet == VPet.DM20 ? EmulatedVPet.dm20(digimon, "LINK", value >= 0 ? value : Math.max(0, digimon.minPower()))
                    : EmulatedVPet.original(digimon, Math.max(0, value));
            read(new EmulatedComLink(words, EmulatedComLink.Fault.NONE, 1000), vpet, true);
        });
    }

    private static void read(ComLink link, VPet vpet, boolean emulated) throws Exception {
        say(emulated ? "Scanning a pretend V-Pet..." : "Touch the prongs together and start a battle on the V-Pet (60 seconds).");
        ComLine[] last = new ComLine[1];
        ScanResult result = new ComUnit(link, line -> {
            ComLine exchange = ComLine.parse(line);
            if (exchange != null) last[0] = exchange;
        }).scan(vpet, 60_000);
        if (!result.ok()) {
            say(result.message());
            return;
        }
        List<Integer> words = last[0].received();
        Minecraft.getInstance().execute(() -> {
            if (Minecraft.getInstance().getConnection() != null) {
                Network.send(new Network.Scan(vpet, words.subList(0, vpet.words), emulated));
            }
        });
    }

    private static VPet vpet(String name) {
        for (VPet t : VPet.values()) if (t.name().equalsIgnoreCase(name)) return t;
        throw new IllegalArgumentException("Unknown V-Pet '" + name + "'. Use dm20 or original.");
    }

    private static int start(Job job) {
        if (!BUSY.compareAndSet(false, true)) {
            say("The com unit is already busy.");
            return 0;
        }
        Thread thread = new Thread(() -> {
            try {
                job.run();
            } catch (Exception e) {
                say(e.getMessage() == null ? e.toString() : e.getMessage());
            } finally {
                BUSY.set(false);
            }
        }, "Digivice Link scan");
        thread.setDaemon(true);
        thread.start();
        return 1;
    }

    private static void say(String text) {
        Minecraft game = Minecraft.getInstance();
        game.execute(() -> game.gui.getChat().addMessage(Component.literal("[Digivice Link] " + text)));
    }
}
