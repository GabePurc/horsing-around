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
 * and when the host changes it: whose riding horses use there, one for each of the two mods, and how long Livestock
 * Overhaul's horses last by the server's setting for it (see IcyCompat, LivestockCompat). A payload of its own so the
 * rules keep their format; {@code flags} is a byte older versions send and read as a yes or no for Icy's.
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
	/** Set on the one about Livestock Overhaul, whose other bits say whose riding and how long a sprint, in steps of so many seconds (0: not said). */
	private static final int ABOUT_LIVESTOCK = 128;
	private static final int LIVESTOCK = 64;
	private static final int SPRINT_MOST = 63;
	private static final int SPRINT_STEP = 5;

	public static StylePayload icys(final boolean icyRides) {
		return new StylePayload((byte) (icyRides ? ICYS : 0));
	}

	/** Goes out before Icy's: an older client takes any of these for an answer about Icy's, and the last one stands. */
	public static StylePayload livestock(final boolean livestockRides, final int sprintSeconds) {
		final int sprint = sprintSeconds <= 0 ? 0 : Math.min(Math.max(Math.round((float) sprintSeconds / SPRINT_STEP), 1), SPRINT_MOST);
		return new StylePayload((byte) (ABOUT_LIVESTOCK | (livestockRides ? LIVESTOCK : 0) | sprint));
	}

	public boolean aboutLivestock() {
		return (flags & ABOUT_LIVESTOCK) != 0;
	}

	public int sprintSeconds() {
		return (flags & SPRINT_MOST) * SPRINT_STEP;
	}

	public boolean icyRides() {
		return (flags & ICYS) != 0;
	}

	public boolean livestockRides() {
		return (flags & LIVESTOCK) != 0;
	}
}
