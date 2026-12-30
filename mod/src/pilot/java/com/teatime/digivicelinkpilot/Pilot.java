package com.teatime.digivicelinkpilot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

/** Runs pilot.txt from the game folder once the player is in a world: "wait N", "shot NAME", "quit" or a command. */
@Mod("digivicelinkpilot")
public final class Pilot {
    private final Deque<String> steps = new ArrayDeque<>();
    private int wait = 100;

    public Pilot() throws IOException {
        Path script = Path.of("pilot.txt");
        if (!Files.exists(script)) return;
        steps.addAll(Files.readAllLines(script));
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        Minecraft game = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || game.player == null || game.level == null || --wait > 0 || steps.isEmpty()) return;
        String step = steps.poll().strip();
        wait = 10;
        if (step.isEmpty()) return;
        if (step.startsWith("wait ")) wait = Integer.parseInt(step.substring(5));
        else if (step.startsWith("shot ")) Screenshot.grab(game.gameDirectory, step.substring(5) + ".png", game.getMainRenderTarget(), m -> { });
        else if (step.equals("quit")) game.stop();
        else if (!ClientCommandHandler.runCommand(step)) game.player.connection.sendCommand(step);
    }
}
