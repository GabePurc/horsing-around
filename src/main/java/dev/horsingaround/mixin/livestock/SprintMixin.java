package dev.horsingaround.mixin.livestock;

import com.dragn0007.dragnlivestock.entities.donkey.ODonkey;
import com.dragn0007.dragnlivestock.entities.horse.OHorse;
import com.dragn0007.dragnlivestock.entities.mule.OMule;
import com.dragn0007.dragnlivestock.entities.util.AbstractOMount;
import com.dragn0007.dragnlivestock.util.LivestockOverhaulClientConfig;
import dev.horsingaround.net.ServerRules;
import dev.horsingaround.ride.LivestockCompat;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Livestock Overhaul's sprint timer, which its sprint bar and its message over the hotbar show: on a horse this mod rides
 * it reads the ride's stamina instead of counting on its own. A gallop lasts as long as its sprint would (BreedTraits), so
 * the time it says is left is true.
 */
@Mixin(value = {OHorse.class, ODonkey.class, OMule.class}, remap = false)
public abstract class SprintMixin implements LivestockCompat.Sprinter {
	@Shadow(remap = false)
	public int maxSprint;
	@Shadow(remap = false)
	public int sprintTick;

	@Override
	public int horsingaround$maxSprint() {
		return this.maxSprint;
	}

	/** What its bar showed, against what its own timer has made of it since. */
	@Unique
	private int horsingaround$shown;

	// (Its donkeys and mules count in the tick itself, its horses in a method of their own, called there: all are done here.)
	@Inject(method = {"tick", "m_8119_"}, at = @At("RETURN"), remap = false)
	private void horsingaround$stamina(final CallbackInfo ci) {
		final AbstractOMount horse = (AbstractOMount) (Object) this;
		final RideState ride = RideStateHolder.managedRide(horse);
		if (ride == null || !horse.level().isClientSide()) {
			return;
		}
		if (ServerRules.livestockSprint > 0) {
			// (Its settings aren't sent to clients.)
			this.maxSprint = ServerRules.livestockSprint;
		}
		// (Never quite 0, which has its own timer take a gait of its off the horse: the bar is empty well before.)
		this.sprintTick = Math.max(Math.round(ride.stamina * ((LivestockCompat.Mount) horse).horsingaround$sprintTime()), 1);
		if (this.sprintTick < this.horsingaround$shown && horse.getControllingPassenger() instanceof Player rider && rider.isLocalPlayer()
			&& LivestockOverhaulClientConfig.HORSE_SPRINT_TIMER.get()) {
			rider.displayClientMessage(
				this.sprintTick > 1 ? Component.literal("Sprint Left: " + this.sprintTick / 20 + "s").withStyle(ChatFormatting.GOLD)
					: Component.literal("Sprint Depleted").withStyle(ChatFormatting.DARK_RED), true
			);
		}
		this.horsingaround$shown = this.sprintTick;
	}
}
