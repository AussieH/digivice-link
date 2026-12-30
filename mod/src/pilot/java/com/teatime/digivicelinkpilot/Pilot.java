package com.teatime.digivicelinkpilot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Runs pilot.txt from the game folder once the player is in a world. Steps: "wait N", "shot NAME", "quit",
 * "use item" (right-click with the held item), "use digimon" (right-click the nearest one), "sneak on|off",
 * "evolve FORM" (what Digimobs' evolution screen sends for the nearest Digimon), or any command.
 */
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
        else if (step.equals("use item")) game.gameMode.useItem(game.player, InteractionHand.MAIN_HAND);
        else if (step.equals("use digimon")) click(game, nearest(game));
        else if (step.startsWith("sneak ")) game.options.keyShift.setDown(step.endsWith("on"));
        else if (step.startsWith("evolve ")) evolve(nearest(game), step.substring(7));
        else if (!ClientCommandHandler.runCommand(step)) game.player.connection.sendCommand(step);
    }

    private static Entity nearest(Minecraft game) {
        return game.level.getEntitiesOfClass(TamableAnimal.class, game.player.getBoundingBox().inflate(16),
                        e -> EntityType.getKey(e.getType()).toString().equals("digimobs:digimon"))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(game.player))).orElseThrow();
    }

    /** Sends both parts of a right-click, as the game does. Digimobs acts on the first. */
    private static void click(Minecraft game, Entity target) {
        game.gameMode.interactAt(game.player, target, new EntityHitResult(target), InteractionHand.MAIN_HAND);
        game.gameMode.interact(game.player, target, InteractionHand.MAIN_HAND);
    }

    private static void evolve(Entity digimon, String form) {
        try {
            Class.forName("mod.cyan.digimobs.network.PacketEvolution")
                    .getMethod("sendPacket", int.class, int.class, int.class, String.class, String.class)
                    .invoke(null, digimon.getId(), 1, 0, form, "");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
