package dev.horsingaround.gametest;

import com.dragn0007.dragnlivestock.entities.util.AbstractOMount;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;

/**
 * {@link LegProbe} on Livestock Overhaul's horses, which GeckoLib draws: its bones and boxes as they were just drawn, made
 * into the game's own model parts (mirrored: GeckoLib's point up and to the left) for the probe to walk.
 */
public final class GeoLegProbe {
	private static final float GROUND = 24.0F;

	private GeoLegProbe() {
	}

	/** After a model is drawn: if it is the ridden horse's, measures its legs. */
	public static void measure(final Object model, final Entity entity, final PoseStack poseStack, final float partialTicks) {
		if (!LegProbe.wants(entity) || !(entity instanceof AbstractOMount horse)) {
			return;
		}
		final Map<String, ModelPart> bones = new HashMap<>();
		for (final GeoBone bone : ((BakedGeoModel) model).topLevelBones()) {
			bones.put(bone.getName(), part(bone, 0.0F, 0.0F, 0.0F));
		}
		poseStack.pushPose();
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0F, -GROUND / 16.0F, 0.0F);
		LegProbe.measure(new ModelPart(List.of(), bones), horse, Mth.lerp(partialTicks, horse.xo, horse.getX()), Mth.lerp(partialTicks, horse.yo, horse.getY()),
			Mth.lerp(partialTicks, horse.zo, horse.getZ()), Mth.rotLerp(partialTicks, horse.yBodyRotO, horse.yBodyRot), poseStack.last());
		poseStack.popPose();
	}

	/** The bone as a part in its parent, whose pivot is at (px, py, pz) in the model. */
	private static ModelPart part(final GeoBone bone, final float px, final float py, final float pz) {
		final float x = -bone.getPivotX();
		final float y = GROUND - bone.getPivotY();
		final float z = bone.getPivotZ();
		final Map<String, ModelPart> children = new HashMap<>();
		if (!bone.isHidingChildren()) {
			for (final GeoBone child : bone.getChildBones()) {
				children.put(child.getName(), part(child, x, y, z));
			}
		}
		final List<ModelPart.Cube> boxes = new ArrayList<>();
		if (!bone.isHidden()) {
			for (final GeoCube cube : bone.getCubes()) {
				if (cube.rotation().lengthSqr() < 1.0E-6) {
					boxes.add(box(cube, x, y, z));
				} else {
					final float cx = (float) -cube.pivot().x;
					final float cy = GROUND - (float) cube.pivot().y;
					final float cz = (float) cube.pivot().z;
					final ModelPart turned = new ModelPart(List.of(box(cube, cx, cy, cz)), Map.of());
					turned.setPos(cx - x, cy - y, cz - z);
					turned.setRotation((float) -cube.rotation().x, (float) -cube.rotation().y, (float) cube.rotation().z);
					children.put("box" + children.size(), turned);
				}
			}
		}
		final ModelPart part = new ModelPart(boxes, children);
		part.setPos(x - px + bone.getPosX(), y - py - bone.getPosY(), z - pz + bone.getPosZ());
		part.setRotation(-bone.getRotX(), -bone.getRotY(), bone.getRotZ());
		part.xScale = bone.getScaleX();
		part.yScale = bone.getScaleY();
		part.zScale = bone.getScaleZ();
		return part;
	}

	private static ModelPart.Cube box(final GeoCube cube, final float x, final float y, final float z) {
		float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, z0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE, z1 = -Float.MAX_VALUE;
		for (final GeoQuad quad : cube.quads()) {
			if (quad != null) {
				for (final GeoVertex vertex : quad.vertices()) {
					final float vx = -vertex.position().x() * 16.0F - x;
					final float vy = GROUND - vertex.position().y() * 16.0F - y;
					final float vz = vertex.position().z() * 16.0F - z;
					x0 = Math.min(x0, vx);
					y0 = Math.min(y0, vy);
					z0 = Math.min(z0, vz);
					x1 = Math.max(x1, vx);
					y1 = Math.max(y1, vy);
					z1 = Math.max(z1, vz);
				}
			}
		}
		return new ModelPart.Cube(0, 0, x0, y0, z0, x1 - x0, y1 - y0, z1 - z0, 0.0F, 0.0F, 0.0F, false, 64.0F, 64.0F, Set.of(net.minecraft.core.Direction.values()));
	}
}
