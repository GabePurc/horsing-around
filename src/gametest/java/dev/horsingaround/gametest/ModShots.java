package dev.horsingaround.gametest;

import dev.horsingaround.gametest.harness.context.ClientGameTestContext;
import dev.horsingaround.gametest.harness.context.TestSingleplayerContext;
import dev.horsingaround.gametest.harness.screenshot.TestScreenshotOptions;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

/** Close shots of another mod's mount and its rider, from beside it whichever way it goes, for the tests of those mods. */
final class ModShots {
	private static final double DISTANCE = 4.5;

	private ModShots() {
	}

	/**
	 * The ridden mount broadside, without the HUD. The camera is an armour stand of the server's (one only the client knows
	 * draws what moves in the wrong place), brought beside the mount as it is this very frame.
	 */
	static void side(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String name) {
		world.getServer().runCommand("kill @e[type=minecraft:armor_stand,tag=side_camera]");
		world.getServer().runCommand("execute at @p run summon minecraft:armor_stand ~ ~3 ~ {Invisible:1b,NoGravity:1b,Invulnerable:1b,Marker:1b,Tags:[\"side_camera\"]}");
		ctx.waitFor(mc -> stand(mc) != null);
		final CameraType camera = ctx.computeOnClient(mc -> mc.options.getCameraType());
		ctx.runOnClient(mc -> {
			final Entity mount = mc.player.getVehicle() == null ? mc.player : mc.player.getVehicle();
			final float yaw = mount instanceof LivingEntity living ? living.yBodyRot : mount.getYRot();
			final float across = (yaw + 90.0F) * Mth.DEG_TO_RAD;
			final ArmorStand stand = stand(mc);
			stand.setPos(mount.getX() - Mth.sin(across) * DISTANCE, mount.getY() + (stand.isMarker() ? 1.6 : 0.0), mount.getZ() + Mth.cos(across) * DISTANCE);
			stand.setYRot(yaw - 90.0F);
			stand.setXRot(6.0F);
			stand.yHeadRot = yaw - 90.0F;
			stand.yHeadRotO = yaw - 90.0F;
			stand.setOldPosAndRot();
			mc.setCameraEntity(stand);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			Versions.toggleHud(mc);
		});
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(960, 720));
		ctx.runOnClient(mc -> {
			Versions.toggleHud(mc);
			mc.setCameraEntity(mc.player);
			mc.options.setCameraType(camera);
		});
	}

	private static ArmorStand stand(final Minecraft mc) {
		final List<ArmorStand> stands = mc.level.getEntitiesOfClass(ArmorStand.class, mc.player.getBoundingBox().inflate(16.0), ArmorStand::isInvisible);
		return stands.isEmpty() ? null : stands.get(0);
	}
}
