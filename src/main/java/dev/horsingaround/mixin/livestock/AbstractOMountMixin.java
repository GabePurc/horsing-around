package dev.horsingaround.mixin.livestock;

import com.dragn0007.dragnlivestock.entities.horse.OHorse;
import com.dragn0007.dragnlivestock.entities.mule.OMule;
import com.dragn0007.dragnlivestock.entities.unicorn.Unicorn;
import com.dragn0007.dragnlivestock.entities.util.AbstractOMount;
import dev.horsingaround.ride.LivestockCompat;
import dev.horsingaround.ride.RideStateHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Livestock Overhaul's mounts take vanilla's riding over with a copy of their own, which none of this mod's hooks are in:
 * one this mod rides goes back to vanilla's, and so to this mod's (AbstractHorseMixin). The rest keep its riding.
 *
 * <p>(The game's names for these methods on Forge for 1.20.1 are its runtime ones; the mod's class isn't in the refmap.)
 */
@Mixin(value = AbstractOMount.class, remap = false)
public abstract class AbstractOMountMixin extends AbstractChestedHorse implements LivestockCompat.Mount {
	protected AbstractOMountMixin(final EntityType<? extends AbstractChestedHorse> type, final Level level) {
		super(type, level);
	}

	@Inject(method = {"tickRidden", "m_274498_"}, at = @At("HEAD"), cancellable = true, remap = false)
	private void horsingaround$tickRidden(final Player rider, final Vec3 input, final CallbackInfo ci) {
		if (((RideStateHolder) this).horsingaround$managed()) {
			super.tickRidden(rider, input);
			ci.cancel();
		}
	}

	@Inject(method = {"getRiddenInput", "m_274312_"}, at = @At("HEAD"), cancellable = true, remap = false)
	private void horsingaround$riddenInput(final Player rider, final Vec3 input, final CallbackInfoReturnable<Vec3> cir) {
		if (((RideStateHolder) this).horsingaround$managed()) {
			cir.setReturnValue(super.getRiddenInput(rider, input));
		}
	}

	@Override
	public void horsingaround$dropGaits() {
		final AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
		speed.removeModifier(AbstractOMount.SPRINT_SPEED_MOD);
		speed.removeModifier(AbstractOMount.TROT_SPEED_MOD);
		speed.removeModifier(AbstractOMount.WALK_SPEED_MOD);
	}

	@Override
	public float horsingaround$endurance() {
		// (As its own sprint timer has them, at its default of 45 seconds for the least enduring.)
		int more = 0;
		if ((Object) this instanceof OHorse horse) {
			more = horse.isWarmbloodedBreed() ? horse.warmbloodSprintAddition : horse.isStockBreed() ? horse.stockSprintAddition
				: horse.isDraftBreed() ? horse.draftSprintAddition : horse.isPonyBreed() ? horse.ponySprintAddition : 0;
		} else if ((Object) this instanceof OMule mule) {
			more = mule.getBreed() == 0 ? mule.stockSprintAddition : mule.getBreed() == 2 ? mule.draftSprintAddition : 0;
		}
		return 1.0F + more / (45.0F * 20.0F);
	}

	@Override
	public boolean horsingaround$fallsUnhurt() {
		return (Object) this instanceof Unicorn;
	}
}
