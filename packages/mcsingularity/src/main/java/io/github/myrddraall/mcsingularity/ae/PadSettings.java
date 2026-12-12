package io.github.myrddraall.mcsingularity.ae;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.github.myrddraall.mcsingularity.core.ReceiveMode;
import io.github.myrddraall.mcsingularity.core.SendMode;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;

/**
 * Teleporter pad settings stored on a Memory Card. The singularity is deliberately absent: each
 * entangled pair is unique, so it is never copied. Upgrade cards are handled by AE2 itself.
 *
 * @param modeComponent the mode slot's item, or empty for a receive-only pad
 * @param energyCell    the energy-cell slot's item, or empty
 */
public record PadSettings(SendMode sendMode, ReceiveMode receiveMode, Optional<Item> modeComponent,
        Optional<Item> energyCell) {

    private static final Codec<SendMode> SEND_CODEC = Codec.STRING.xmap(
            s -> parseEnum(SendMode.class, s, SendMode.IGNORE), Enum::name);
    private static final Codec<ReceiveMode> RECEIVE_CODEC = Codec.STRING.xmap(
            s -> parseEnum(ReceiveMode.class, s, ReceiveMode.IGNORE), Enum::name);

    public static final Codec<PadSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            SEND_CODEC.fieldOf("send_mode").forGetter(PadSettings::sendMode),
            RECEIVE_CODEC.fieldOf("receive_mode").forGetter(PadSettings::receiveMode),
            BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("mode_component").forGetter(PadSettings::modeComponent),
            BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("energy_cell").forGetter(PadSettings::energyCell))
            .apply(i, PadSettings::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, PadSettings> STREAM_CODEC = ByteBufCodecs
            .fromCodecWithRegistries(CODEC);

    /** The constant named {@code name}, or {@code fallback} for an unknown name (an older or newer save). */
    static <E extends Enum<E>> E parseEnum(Class<E> type, String name, E fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
