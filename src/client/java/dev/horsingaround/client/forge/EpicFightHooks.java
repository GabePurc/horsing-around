package dev.horsingaround.client.forge;

import dev.horsingaround.client.compat.EpicFightRider;
import net.minecraftforge.common.MinecraftForge;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.client.event.EpicFightClientHooks;
import yesman.epicfight.api.client.forgeevent.PrepareModelEvent;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/** What is asked of Epic Fight through its own events, for a rider (see {@link EpicFightRider}). Only loaded with Epic Fight. */
final class EpicFightHooks {
	private EpicFightHooks() {
	}

	static void register() {
		EpicFightClientHooks.Camera.ACTIVATE_TPS_CAMERA.registerEvent(event -> {
			if (EpicFightRider.ridingView()) {
				event.cancel();
			}
		});
		MinecraftForge.EVENT_BUS.addListener((final PrepareModelEvent event) -> aim(event.getEntityPatch(), event.getPartialTicks()));
	}

	// Its model is posed by now and not yet drawn: an aiming rider's is posed again, the chest and the head turned.
	private static void aim(final LivingEntityPatch<?> patch, final float partialTicks) {
		if (!(patch instanceof PlayerPatch<?> player)) {
			return;
		}
		final boolean aiming = patch.currentCompositeMotion == LivingMotions.AIM || patch.currentCompositeMotion == LivingMotions.SHOT;
		if (EpicFightRider.aim(player.getOriginal(), aiming, player.getYRotO(), player.getYRot(), partialTicks)) {
			final Armature armature = patch.getArmature();
			final Pose pose = patch.getAnimator().getPose(partialTicks);
			turn(armature, pose, "Chest", EpicFightRider.chestTurn);
			turn(armature, pose, "Head", EpicFightRider.headTurn);
			armature.setPose(pose);
		}
	}

	// Turns a joint to the right about the model's upright, on top of all else it has in the pose.
	private static void turn(final Armature armature, final Pose pose, final String joint, final float degrees) {
		final OpenMatrix4f toJoint = new OpenMatrix4f(armature.getBoundTransformFor(pose, armature.searchJointByName(joint)))
			.removeScale().removeTranslation().invert();
		final Vec3f upright = OpenMatrix4f.transform3v(toJoint, Vec3f.Y_AXIS, null);
		pose.orElseEmpty(joint).overwriteRotation(JointTransform.fromMatrix(OpenMatrix4f.createRotatorDeg(-degrees, upright)));
	}
}
