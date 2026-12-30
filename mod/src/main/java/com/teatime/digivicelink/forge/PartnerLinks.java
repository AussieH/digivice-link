package com.teatime.digivicelink.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Remembers which V-Pets already have a partner in this world, and the last V-Pet each player scanned. */
final class PartnerLinks extends SavedData {
    private final Map<String, String> partners = new HashMap<>();
    private final Map<String, String> lastVPet = new HashMap<>();

    static PartnerLinks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(PartnerLinks::load, PartnerLinks::new, "digivicelink");
    }

    private static PartnerLinks load(CompoundTag tag) {
        PartnerLinks links = new PartnerLinks();
        read(tag.getCompound("partners"), links.partners);
        read(tag.getCompound("lastVPet"), links.lastVPet);
        return links;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.put("partners", write(partners));
        tag.put("lastVPet", write(lastVPet));
        return tag;
    }

    boolean has(UUID player, String vpet) {
        return partners.containsKey(player + "/" + vpet);
    }

    void put(UUID player, String vpet, UUID partner) {
        partners.put(player + "/" + vpet, partner.toString());
        setDirty();
    }

    void remove(UUID player, String vpet) {
        partners.remove(player + "/" + vpet);
        setDirty();
    }

    /** Null when the player has not scanned anything. */
    String lastVPet(UUID player) {
        return lastVPet.get(player.toString());
    }

    void setLastVPet(UUID player, String vpet) {
        lastVPet.put(player.toString(), vpet);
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
