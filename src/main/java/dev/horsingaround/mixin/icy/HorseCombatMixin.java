package dev.horsingaround.mixin.icy;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.horsingaround.ride.RideStateHolder;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Icy's charge bashes whatever a galloping horse runs into, then slows the horse to 40% for a second and a half. On a
 * horse this mod rides the charge is Icy's own (its meter, thud, shake, cooldown and the Percheron's perks), but it
 * bashes hostile mobs only and the horse keeps its pace (user, 2026-11-01).
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.feature.HorseCombat", remap = false)
public abstract class HorseCombatMixin {
	@ModifyReturnValue(method = "targets", at = @At("RETURN"))
	private List<LivingEntity> horsingaround$hostileOnly(final List<LivingEntity> targets, @Local(argsOnly = true) final AbstractHorse horse) {
		if (!targets.isEmpty() && RideStateHolder.managedRide(horse) != null) {
			targets.removeIf(target -> !(target instanceof Enemy));
		}
		return targets;
	}

	// (By its amount: found by the call it goes to, it needs that call's descriptor, which differs between versions.)
	@ModifyExpressionValue(method = "tick", at = @At(value = "CONSTANT", args = "doubleValue=-0.6"))
	private double horsingaround$keepPace(final double slowdown, @Local(argsOnly = true) final AbstractHorse horse) {
		return RideStateHolder.managedRide(horse) == null ? slowdown : 0.0;
	}

	//? if <26 {
	/*// Here Icy's takes the horse's pace from where it was a tick ago, so a tick in which no move came from the rider's
	// client (all the time, on a server) starts the run-up over. Take it over a few ticks. (From 26, Icy's goes by the pace the game keeps.)
	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "tick", at = @At("STORE"), ordinal = 0)
	private net.minecraft.world.phys.Vec3 horsingaround$steadyPace(final net.minecraft.world.phys.Vec3 moved, @Local(argsOnly = true) final AbstractHorse horse) {
		final dev.horsingaround.ride.RideState ride = RideStateHolder.managedRide(horse);
		return ride == null || ride.serverPace < 0.03F ? moved : net.minecraft.world.phys.Vec3.directionFromRotation(0.0F, horse.getYRot()).scale(ride.serverPace);
	}

	// (The least it must have moved for the run-up to go on.)
	@ModifyExpressionValue(method = "trackStraightLine", at = @At(value = "CONSTANT", args = "doubleValue=0.001"))
	private double horsingaround$steadyRunUp(final double least, @Local(argsOnly = true) final AbstractHorse horse) {
		final dev.horsingaround.ride.RideState ride = RideStateHolder.managedRide(horse);
		return ride == null || ride.serverPace < 0.03F ? least : -1.0;
	}
	*///?}
}
