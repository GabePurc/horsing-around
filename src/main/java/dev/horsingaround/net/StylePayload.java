package dev.horsingaround.net;

import dev.horsingaround.HorsingAround;
//? if >=1.20.5 {
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//?} elif fabric {
/*import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
*///?} else
/*import net.minecraft.network.FriendlyByteBuf;*/
import net.minecraft.resources.Identifier;

/**
 * Server to client, from a server with Icy's Better Horses or Livestock Overhaul installed too, on join (before the rules)
 * and when the host changes it: whose riding horses use there (see IcyCompat, LivestockCompat). A payload of its own so the
 * rules keep their format; {@code flags} is a byte older versions sent as a yes or no for Icy's.
 */
//? if >=1.20.5 {
public record StylePayload(byte flags) implements CustomPacketPayload {
	public static final Type<StylePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(HorsingAround.MOD_ID, "riding_style"));
	public static final StreamCodec<FriendlyByteBuf, StylePayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.BYTE, StylePayload::flags,
		StylePayload::new
	);

	@Override
	public Type<StylePayload> type() {
		return TYPE;
	}
//?} elif fabric {
/*public record StylePayload(byte flags) implements FabricPacket {
	public static final PacketType<StylePayload> TYPE = PacketType.create(
		Identifier.fromNamespaceAndPath(HorsingAround.MOD_ID, "riding_style"), buf -> new StylePayload(buf.readByte()));

	@Override
	public void write(final FriendlyByteBuf buf) {
		buf.writeByte(flags);
	}

	@Override
	public PacketType<StylePayload> getType() {
		return TYPE;
	}
*///?} else {
/*// (Forge: one channel carries every payload, forge/HorsingAroundForge; TYPE names it to Platform.canSend.)
public record StylePayload(byte flags) {
	public static final Class<StylePayload> TYPE = StylePayload.class;

	public static StylePayload read(final FriendlyByteBuf buf) {
		return new StylePayload(buf.readByte());
	}

	public void write(final FriendlyByteBuf buf) {
		buf.writeByte(flags);
	}
*///?}

	private static final int ICYS = 1;
	private static final int LIVESTOCK = 2;

	public static StylePayload of(final boolean icyRides, final boolean livestockRides) {
		return new StylePayload((byte) ((icyRides ? ICYS : 0) | (livestockRides ? LIVESTOCK : 0)));
	}

	public boolean icyRides() {
		return (flags & ICYS) != 0;
	}

	public boolean livestockRides() {
		return (flags & LIVESTOCK) != 0;
	}
}
