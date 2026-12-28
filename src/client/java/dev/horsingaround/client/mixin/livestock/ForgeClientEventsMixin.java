package dev.horsingaround.client.mixin.livestock;

import com.dragn0007.dragnlivestock.client.event.ForgeClientEvents;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.horsingaround.client.HorsingAroundClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Livestock Overhaul's speed-up and slow-down keys ask the server for its gaits, which are changes to the horse's speed:
 * not on a horse this mod rides, whose gaits go by its own keys. (Kept from being sent, so the server still answers a
 * player without this mod.) Its emote keys stay.
 */
@Mixin(value = ForgeClientEvents.class, remap = false)
public abstract class ForgeClientEventsMixin {
	/** No key at all (an unbound one is -1). */
	@Unique
	private static final int NONE = Integer.MIN_VALUE;
	@Unique
	private static final String KEY =
		//? if neoforge {
		"Lnet/neoforged/neoforge/client/event/InputEvent$Key;getKey()I";
		//?} else
		/*"Lnet/minecraftforge/client/event/InputEvent$Key;getKey()I";*/

	@ModifyExpressionValue(method = "onKeyPressEvent", at = {@At(value = "INVOKE", target = KEY, ordinal = 0, remap = false), @At(value = "INVOKE", target = KEY, ordinal = 1, remap = false)}, remap = false)
	private static int horsingaround$noGaitKeys(final int key) {
		return HorsingAroundClient.riding() ? NONE : key;
	}
}
