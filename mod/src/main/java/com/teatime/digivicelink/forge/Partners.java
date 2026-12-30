package com.teatime.digivicelink.forge;

import com.mojang.logging.LogUtils;
import com.teatime.digivicelink.DigimobsSpecies;
import com.teatime.digivicelink.PartnerLevel;
import com.teatime.digivicelink.ScanResult;
import com.teatime.digivicelink.VPetDecoder;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/** Server side: turns a scan into a Digimobs partner. Uses only Digimobs' own command and saved entity data. */
@Mod.EventBusSubscriber(modid = DigiviceLinkMod.ID)
final class Partners {
    /**
     * Which V-Pet the partner belongs to. Kept inside Digimobs' own "Stats" data, because a Digimobs V-Pet item stores only
     * Digimobs' data: the entity's Forge data and its UUID are lost when a partner is stored.
     */
    private static final String VPET_TAG = "digivicelink:vpet";
    /** Parts of Digimobs' "Digimon" data that say what species it is. The rest is personal to the partner. */
    private static final String[] SPECIES_KEYS = {"Digimon", "Name", "Texture", "Model", "Signature"};
    private static final String[] BODY_KEYS = {"Evolutions", "Width", "Height"};

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, Long> LAST_SCAN = new HashMap<>();
    /** Collects entities that appear while one of our commands runs; null at all other times. Server thread only. */
    private static List<Entity> spawned;

    private Partners() {}

    static void receive(ServerPlayer player, Network.Scan scan) {
        if (player == null) return;
        if (scan.emulated() && !DigiviceLinkMod.ALLOW_EMULATED.get()) {
            say(player, "This server does not accept emulated scans.");
            return;
        }
        long now = System.nanoTime();
        Long last = LAST_SCAN.get(player.getUUID());
        long wait = last == null ? 0 : DigiviceLinkMod.COOLDOWN_SECONDS.get() - (now - last) / 1_000_000_000L;
        if (wait > 0) {
            say(player, "Wait " + wait + " more seconds before scanning again.");
            return;
        }
        LAST_SCAN.put(player.getUUID(), now);

        ScanResult result = VPetDecoder.decode(scan.vpet(), scan.words());
        if (!result.ok()) {
            say(player, result.message());
            return;
        }
        String species = DigimobsSpecies.idFor(result.digimon());
        if (species == null) {
            say(player, "Digimobs does not have " + result.digimon().name() + ", so nothing changed.");
            return;
        }
        String vpet = result.vpet().name() + (result.tamer() == null ? "" : ":" + result.tamer());
        PartnerLinks links = PartnerLinks.get(player.server);
        links.setLastVPet(player.getUUID(), vpet);
        if (!links.has(player.getUUID(), vpet)) {
            create(player, links, vpet, species, result);
            return;
        }
        TamableAnimal partner = find(player, vpet);
        if (partner == null && inCarriedVPet(player, vpet)) {
            say(player, "Your partner is stored in a Digimobs V-Pet item you are carrying. Let it out, then scan again.");
            return;
        }
        if (partner == null) {
            say(player, "Your partner from this V-Pet is not nearby. Go to it or let it out of its Digimobs V-Pet item, then scan again. "
                    + "If it changed in game, stand next to it and use /digivicelink link. "
                    + "If it is gone, use /digivicelink forget to start over.");
            return;
        }
        update(player, partner, species, result);
    }

    private static void create(ServerPlayer player, PartnerLinks links, String vpet, String species, ScanResult result) {
        Entity made = realize(player.serverLevel(), "tamed " + player.getGameProfile().getName() + " " + species, inFrontOf(player));
        if (!(made instanceof TamableAnimal partner) || !player.getUUID().equals(partner.getOwnerUUID())) {
            if (made != null) made.discard();
            say(player, "Digimobs could not create " + result.digimon().name() + ".");
            return;
        }
        if (result.tamer() != null && !result.tamer().isEmpty()) {
            CompoundTag tag = partner.saveWithoutId(new CompoundTag());
            tag.getCompound("Digimon").putString("Nickname", result.tamer());
            partner.load(tag);
        }
        setVPet(partner, vpet);
        links.put(player.getUUID(), vpet, partner.getUUID());
        say(player, result.digimon().name() + " came out of your V-Pet!" + raiseLevel(partner, result));
    }

    /** Four blocks ahead at the player's height, or the player's own spot when something is in the way there. */
    private static BlockPos inFrontOf(ServerPlayer player) {
        BlockPos ahead = BlockPos.containing(player.position().add(Vec3.directionFromRotation(0, player.getYRot()).scale(4)));
        ServerLevel level = player.serverLevel();
        boolean free = level.getBlockState(ahead).getCollisionShape(level, ahead).isEmpty()
                && level.getBlockState(ahead.above()).getCollisionShape(level, ahead.above()).isEmpty();
        return free ? ahead : player.blockPosition();
    }

    /** Changes the species and leaves everything else (level, stats, bond, nickname, items) as it was. */
    private static void update(ServerPlayer player, TamableAnimal partner, String species, ScanResult result) {
        String before = species(partner);
        if (before.equals(species)) {
            String raised = raiseLevel(partner, result);
            say(player, raised.isEmpty() ? "Your partner already matches your V-Pet: " + result.digimon().name() + "."
                    : "Your " + result.digimon().name() + " grew stronger with your V-Pet." + raised);
            return;
        }
        // A fresh Digimon of the new species shows which values Digimobs uses for it. It is removed straight away.
        Entity sample = realize((ServerLevel) partner.level(), species, partner.blockPosition());
        if (sample == null || !species(sample).equals(species)) {
            if (sample != null) sample.discard();
            say(player, "Digimobs could not change your partner to " + result.digimon().name() + ".");
            return;
        }
        CompoundTag from = sample.saveWithoutId(new CompoundTag());
        sample.discard();
        CompoundTag to = partner.saveWithoutId(new CompoundTag());
        copy(from.getCompound("Digimon"), to.getCompound("Digimon"), SPECIES_KEYS);
        copy(from, to, BODY_KEYS);
        partner.load(to);
        partner.refreshDimensions();
        say(player, "Your partner changed to match your V-Pet: " + result.digimon().name() + "!" + raiseLevel(partner, result));
    }

    /**
     * Raises the partner to the level the scan is worth and returns a note for the player, or "" when nothing changed.
     * Digimobs works out every stat from the level when a Digimon levels up, so the level is set one short and
     * Digimobs does the last step. That method is not a published API: if it ever changes, partners keep their level.
     */
    private static String raiseLevel(TamableAnimal partner, ScanResult result) {
        if (!DigiviceLinkMod.POWER_SETS_LEVEL.get()) return "";
        int target = PartnerLevel.of(result);
        if (level(partner) >= target) return "";
        try {
            Object stats = partner.getClass().getField("stats").get(partner);
            Method setLevel = stats.getClass().getMethod("setLevel", int.class);
            Method levelUp = stats.getClass().getMethod("levelUp");
            setLevel.invoke(stats, target - 1);
            levelUp.invoke(stats);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("Could not raise a partner to level {}", target, e);
            return "";
        }
        return " Level " + level(partner) + ".";
    }

    private static int level(Entity e) {
        return e.saveWithoutId(new CompoundTag()).getCompound("Stats").getInt("Level");
    }

    private static void copy(CompoundTag from, CompoundTag to, String... keys) {
        for (String key : keys) if (from.contains(key)) to.put(key, from.get(key).copy());
    }

    /** Runs Digimobs' own creation command and returns what appeared, or null. */
    private static Entity realize(ServerLevel level, String arguments, BlockPos at) {
        List<Entity> found = new ArrayList<>();
        List<String> output = new ArrayList<>();
        spawned = found;
        try {
            var source = level.getServer().createCommandSourceStack().withLevel(level).withSource(new CommandSource() {
                @Override
                public void sendSystemMessage(Component message) {
                    output.add(message.getString());
                }

                @Override
                public boolean acceptsSuccess() {
                    return false;
                }

                @Override
                public boolean acceptsFailure() {
                    return true;
                }

                @Override
                public boolean shouldInformAdmins() {
                    return false;
                }
            });
            level.getServer().getCommands().performPrefixedCommand(source,
                    "realize " + arguments + " " + at.getX() + " " + at.getY() + " " + at.getZ());
        } finally {
            spawned = null;
        }
        if (found.isEmpty()) LOGGER.warn("Digimobs created nothing for 'realize {}': {}", arguments, output);
        return found.isEmpty() ? null : found.get(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onJoin(EntityJoinLevelEvent event) {
        if (spawned != null && !event.getLevel().isClientSide() && isDigimon(event.getEntity())) spawned.add(event.getEntity());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        LAST_SCAN.clear();
    }

    private static TamableAnimal find(ServerPlayer player, String vpet) {
        for (ServerLevel level : player.server.getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (ownedDigimon(player, e) && vpet.equals(vpetOf(e.saveWithoutId(new CompoundTag())))) return (TamableAnimal) e;
            }
        }
        return null;
    }

    /** Whether the partner sits in a Digimobs V-Pet item the player is carrying. */
    private static boolean inCarriedVPet(ServerPlayer player, String vpet) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            CompoundTag tag = player.getInventory().getItem(i).getTag();
            if (tag != null && vpet.equals(vpetOf(tag.getCompound("digimon")))) return true;
        }
        return false;
    }

    /** Reads the link from a Digimon's saved data; "" when it has none. */
    private static String vpetOf(CompoundTag digimon) {
        return digimon.getCompound("Stats").getString(VPET_TAG);
    }

    /** Links the Digimon to a V-Pet, or unlinks it when {@code vpet} is null. */
    private static void setVPet(Entity digimon, String vpet) {
        CompoundTag tag = digimon.saveWithoutId(new CompoundTag());
        CompoundTag stats = tag.getCompound("Stats");
        if (vpet == null) stats.remove(VPET_TAG);
        else stats.putString(VPET_TAG, vpet);
        digimon.load(tag);
    }

    private static boolean ownedDigimon(ServerPlayer player, Entity e) {
        return e instanceof TamableAnimal t && t.isAlive() && isDigimon(e) && player.getUUID().equals(t.getOwnerUUID());
    }

    /** Digimobs uses one entity type for every species. Its eggs, NPCs and butterflies are other types. */
    private static boolean isDigimon(Entity e) {
        return e instanceof TamableAnimal && "digimobs:digimon".equals(String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(e.getType())));
    }

    private static String species(Entity e) {
        return e.saveWithoutId(new CompoundTag()).getCompound("Digimon").getString("Digimon");
    }

    @SubscribeEvent
    static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("digivicelink")
                .then(Commands.literal("link").executes(c -> link(c.getSource().getPlayerOrException())))
                .then(Commands.literal("forget").executes(c -> forget(c.getSource().getPlayerOrException()))));
    }

    /** Ties the last scanned V-Pet to the player's nearest own Digimon, for example after it evolved in game. */
    private static int link(ServerPlayer player) {
        PartnerLinks links = PartnerLinks.get(player.server);
        String vpet = links.lastVPet(player.getUUID());
        if (vpet == null) return say(player, "Scan your V-Pet first.");
        TamableAnimal nearest = player.serverLevel()
                .getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(8), e -> ownedDigimon(player, e))
                .stream().min((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player))).orElse(null);
        if (nearest == null) return say(player, "None of your Digimon is within 8 blocks.");
        TamableAnimal old = find(player, vpet);
        if (old != null) setVPet(old, null);
        setVPet(nearest, vpet);
        links.put(player.getUUID(), vpet, nearest.getUUID());
        say(player, nearest.getName().getString() + " is now linked to your V-Pet.");
        return 1;
    }

    private static int forget(ServerPlayer player) {
        PartnerLinks links = PartnerLinks.get(player.server);
        String vpet = links.lastVPet(player.getUUID());
        if (vpet == null || !links.has(player.getUUID(), vpet)) return say(player, "Your last scanned V-Pet has no partner here.");
        TamableAnimal old = find(player, vpet);
        if (old != null) setVPet(old, null);
        links.remove(player.getUUID(), vpet);
        say(player, "Your V-Pet is unlinked. The Digimon stays yours, and the next scan makes a new partner.");
        return 1;
    }

    private static int say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Digivice Link] " + text));
        return 0;
    }
}
