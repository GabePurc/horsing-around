package dev.horsingaround.gametest;

//? if >=1.21.9 {
import com.mojang.blaze3d.vertex.PoseStack;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.joml.Matrix4f;
//?}
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The reins of one of Icy's carts against the horse's mouth and the driver's hands, all as the game hands them over to be
 * drawn at a part of a tick: what is submitted is caught on the way and posed again here. Render thread.
 */
final class ReinProbe {
	/** Fist, from the shoulder down the arm (model pixels): the arm's box ends at 10. */
	private static final float FIST = 9.0F;

	/** One rein: how far its ends are off the horse's nose and off the middle of the fist (blocks), where they are on the nose and the arm (model pixels), where the horse's chest is as its body is moved (not its gait: Icy's times that by the frames drawn, and these are extra) and where the fist is. */
	record Rein(double offNose, double offFist, Vector3f onNose, Vector3f onArm, Vec3 horse, Vec3 fist) {
	}

	//? if >=1.21.9 {
	private record Drawn(EntityModel<?> model, LivingEntityRenderState state, Matrix4f pose) {
	}

	private record Caught(List<Drawn> models, List<EntityRenderState.LeashState> reins, List<Matrix4f> at) {
	}

	/** The reins of {@code horse} (the right one, then the left), {@code driver} holding them. */
	static List<Rein> reins(final Minecraft mc, final Entity horse, final Entity driver, final float partial) {
		final Vec3 origin = driver.position();
		// (How far its legs have it up is worked out as each real frame is drawn: these are extra ones.)
		final RideState ride = RideStateHolder.managedRide((AbstractHorse) horse);
		final double fit = ride == null ? 0.0 : ride.drawnFit;
		final Caught drawnHorse = submit(mc, horse, origin, partial);
		final Caught drawnDriver = submit(mc, driver, origin, partial);
		final List<Rein> found = new ArrayList<>();
		if (drawnHorse.models.isEmpty() || drawnDriver.models.isEmpty()) {
			return found;
		}
		final Matrix4f nose = pose(drawnHorse.models.getFirst(), "rootPart", "body", "neck", "head", "snout");
		final ModelPart.Cube box = cube(part(drawnHorse.models.getFirst().model, "snout"));
		for (int i = 0; i < drawnHorse.reins.size(); i++) {
			final EntityRenderState.LeashState rein = drawnHorse.reins.get(i);
			final Vector3f start = drawnHorse.at.get(i).transformPosition(rein.offset.toVector3f());
			final Vector3f end = rein.end.subtract(rein.start).toVector3f().add(start);
			final Matrix4f arm = arm(drawnDriver.models.getFirst(), i % 2 == 0);
			final Vector3f onNose = nose.invert(new Matrix4f()).transformPosition(new Vector3f(start)).mul(16.0F);
			final Vector3f onArm = arm.invert(new Matrix4f()).transformPosition(new Vector3f(end)).mul(16.0F);
			final Vector3f nearest = new Vector3f(
				Math.clamp(onNose.x, box.minX, box.maxX), Math.clamp(onNose.y, box.minY, box.maxY), Math.clamp(onNose.z, box.minZ, box.maxZ)
			);
			final Vector3f fist = arm.transformPosition(new Vector3f((i % 2 == 0 ? -1.0F : 1.0F) / 16.0F, FIST / 16.0F, 0.0F));
			found.add(new Rein(nearest.distance(onNose) / 16.0, fist.distance(end), onNose, onArm, origin.add(new Vec3(drawnHorse.models.getFirst().pose.transformPosition(new Vector3f(0.0F, 0.5F, -1.0F)))).add(0.0, -fit, 0.0), origin.add(new Vec3(fist))));
		}
		return found;
	}

	private static Caught submit(final Minecraft mc, final Entity entity, final Vec3 origin, final float partial) {
		final Caught caught = new Caught(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
		final SubmitNodeCollector[] self = new SubmitNodeCollector[1];
		self[0] = (SubmitNodeCollector) Proxy.newProxyInstance(ReinProbe.class.getClassLoader(), new Class<?>[] {SubmitNodeCollector.class}, (proxy, method, args) -> {
			switch (method.getName()) {
				case "order" -> {
					return self[0];
				}
				case "submitModel" -> {
					if (args[0] instanceof EntityModel<?> model && args[1] instanceof LivingEntityRenderState state) {
						caught.models.add(new Drawn(model, state, new Matrix4f(((PoseStack) args[2]).last().pose())));
					}
				}
				case "submitLeash" -> {
					caught.reins.add((EntityRenderState.LeashState) args[1]);
					caught.at.add(new Matrix4f(((PoseStack) args[0]).last().pose()));
				}
				default -> {
				}
			}
			return null;
		});
		final CameraRenderState camera = new CameraRenderState();
		camera.pos = origin;
		final EntityRenderState state = mc.getEntityRenderDispatcher().extractEntity(entity, partial);
		mc.getEntityRenderDispatcher().submit(state, camera, state.x - origin.x, state.y - origin.y, state.z - origin.z, new PoseStack(), self[0]);
		return caught;
	}

	private static Matrix4f arm(final Drawn drawn, final boolean right) {
		setUp(drawn);
		final PoseStack stack = new PoseStack();
		stack.last().pose().set(drawn.pose);
		final HumanoidModel<?> model = (HumanoidModel<?>) drawn.model;
		model.root().translateAndRotate(stack);
		(right ? model.rightArm : model.leftArm).translateAndRotate(stack);
		return stack.last().pose();
	}

	private static Matrix4f pose(final Drawn drawn, final String... parts) {
		setUp(drawn);
		final PoseStack stack = new PoseStack();
		stack.last().pose().set(drawn.pose);
		for (final String part : parts) {
			part(drawn.model, part).translateAndRotate(stack);
		}
		return stack.last().pose();
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void setUp(final Drawn drawn) {
		((EntityModel) drawn.model).setupAnim(drawn.state);
	}

	private static ModelPart.Cube cube(final ModelPart part) {
		final ModelPart.Cube[] own = new ModelPart.Cube[1];
		part.visit(new PoseStack(), (pose, path, index, cube) -> {
			if (path.isEmpty() && own[0] == null) {
				own[0] = cube;
			}
		});
		return own[0];
	}

	private static ModelPart part(final Object model, final String name) {
		for (Class<?> type = model.getClass(); type != null; type = type.getSuperclass()) {
			try {
				final Field field = type.getDeclaredField(name);
				field.setAccessible(true);
				return (ModelPart) field.get(model);
			} catch (final NoSuchFieldException e) {
				// Further up.
			} catch (final IllegalAccessException e) {
				throw new AssertionError(e);
			}
		}
		throw new AssertionError("no " + name + " in " + model.getClass());
	}
	//?} else {
	/*// (Before 1.21.9 nothing is submitted that could be caught.)
	static List<Rein> reins(final Minecraft mc, final Entity horse, final Entity driver, final float partial) {
		return List.of();
	}
	*///?}

	private ReinProbe() {
	}
}
