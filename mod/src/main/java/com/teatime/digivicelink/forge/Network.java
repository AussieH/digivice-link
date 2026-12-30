package com.teatime.digivicelink.forge;

import com.teatime.digivicelink.VPet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

final class Network {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(DigiviceLinkMod.ID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    /** The raw words a V-Pet sent. The server decodes them itself, so bad or made-up values are caught there. */
    record Scan(VPet vpet, List<Integer> words, boolean emulated) {
        void write(FriendlyByteBuf buf) {
            buf.writeEnum(vpet);
            buf.writeBoolean(emulated);
            buf.writeByte(words.size());
            for (int w : words) buf.writeShort(w);
        }

        static Scan read(FriendlyByteBuf buf) {
            VPet vpet = buf.readEnum(VPet.class);
            boolean emulated = buf.readBoolean();
            int count = buf.readUnsignedByte();
            if (count > vpet.words) throw new IllegalArgumentException("Too many words in a scan: " + count);
            List<Integer> words = new ArrayList<>();
            for (int i = 0; i < count; i++) words.add(buf.readUnsignedShort());
            return new Scan(vpet, words, emulated);
        }
    }

    private Network() {}

    static void register() {
        CHANNEL.messageBuilder(Scan.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Scan::write)
                .decoder(Scan::read)
                .consumerMainThread((scan, context) -> Partners.receive(context.get().getSender(), scan))
                .add();
    }

    static void send(Scan scan) {
        CHANNEL.sendToServer(scan);
    }
}
