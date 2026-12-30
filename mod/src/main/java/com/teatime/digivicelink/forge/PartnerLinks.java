package com.teatime.digivicelink.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Remembers which toys already have a partner in this world, and the last toy each player scanned. */
final class PartnerLinks extends SavedData {
    private final Map<String, String> partners = new HashMap<>();
    private final Map<String, String> lastToy = new HashMap<>();

    static PartnerLinks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(PartnerLinks::load, PartnerLinks::new, "digivicelink");
    }

    private static PartnerLinks load(CompoundTag tag) {
        PartnerLinks links = new PartnerLinks();
        read(tag.getCompound("partners"), links.partners);
        read(tag.getCompound("lastToy"), links.lastToy);
        return links;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.put("partners", write(partners));
        tag.put("lastToy", write(lastToy));
        return tag;
    }

    boolean has(UUID player, String toy) {
        return partners.containsKey(player + "/" + toy);
    }

    void put(UUID player, String toy, UUID partner) {
        partners.put(player + "/" + toy, partner.toString());
        setDirty();
    }

    void remove(UUID player, String toy) {
        partners.remove(player + "/" + toy);
        setDirty();
    }

    /** Null when the player has not scanned anything. */
    String lastToy(UUID player) {
        return lastToy.get(player.toString());
    }

    void setLastToy(UUID player, String toy) {
        lastToy.put(player.toString(), toy);
        setDirty();
    }

    private static void read(CompoundTag tag, Map<String, String> into) {
        for (String key : tag.getAllKeys()) into.put(key, tag.getString(key));
    }

    private static CompoundTag write(Map<String, String> map) {
        CompoundTag tag = new CompoundTag();
        map.forEach(tag::putString);
        return tag;
    }
}
