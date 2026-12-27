package dev.horsingaround;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Applies the mixins into DragN's Livestock Overhaul (mixin/livestock, client/mixin/livestock; see ride/LivestockCompat)
 * only when it is installed: without it they'd have nothing to patch (and the mixin audit would look for its classes).
 * Their injections aren't required: a hook that stops fitting a changed version of it brings back that part of its own
 * riding or drawing instead of crashing the game, and the livestock test shows it.
 */
public final class LivestockMixinPlugin implements IMixinConfigPlugin {
	/** One of its classes, looked up as a file: no mod's classes may be loaded this early. */
	private static final String LIVESTOCK_CLASS = "com/dragn0007/dragnlivestock/entities/util/AbstractOMount.class";

	private List<String> mixins = List.of();

	@Override
	public void onLoad(final String mixinPackage) {
		if (LivestockMixinPlugin.class.getClassLoader().getResource(LIVESTOCK_CLASS) == null) {
			return;
		}
		if (!mixinPackage.endsWith(".client.mixin.livestock")) {
			this.mixins = List.of("AbstractOMountMixin", "CommonConfigMixin", "SprintMixin");
		} else if (MixinEnvironment.getCurrentEnvironment().getSide() != MixinEnvironment.Side.SERVER) {
			this.mixins = List.of("AnimationControllerAccessor", "ForgeClientEventsMixin", "GeoEntityRendererMixin", "GaitAnimationMixin");
		}
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
		return true;
	}

	@Override
	public void acceptTargets(final Set<String> myTargets, final Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return this.mixins;
	}

	@Override
	public void preApply(final String targetClassName, final ClassNode targetClass, final String mixinClassName, final IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(final String targetClassName, final ClassNode targetClass, final String mixinClassName, final IMixinInfo mixinInfo) {
	}
}
