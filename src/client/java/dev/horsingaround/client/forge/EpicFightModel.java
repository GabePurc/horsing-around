package dev.horsingaround.client.forge;

import dev.horsingaround.client.compat.EpicFightRider;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.LinkAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.forgeevent.RenderEpicFightPlayerEvent;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/** Epic Fight's question, whether it draws a player itself (see {@link EpicFightRider}). Only loaded with Epic Fight. */
final class EpicFightModel {
	private EpicFightModel() {
	}

	static void register() {
		MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderEpicFightPlayerEvent.class, EpicFightModel::answer);
	}

	private static void answer(final RenderEpicFightPlayerEvent event) {
		final PlayerPatch<?> patch = event.getPlayerPatch();
		if (event.getShouldRender() && EpicFightRider.posed(patch.getOriginal())) {
			// (The game's rider comes back once Epic Fight's is sitting again.)
			if (!action(patch.getClientAnimator().getPlayerFor(null).getAnimation().get())) {
				event.setShouldRender(false);
			}
		}
	}

	// An action of Epic Fight's, or the blend into or out of one. Not the blend from one way of sitting to another, which it
	// plays whenever what's held changes (issue 188: its model flashed in at every change).
	private static boolean action(final DynamicAnimation playing) {
		if (playing.isMainFrameAnimation()) {
			return true;
		}
		final AssetAccessor<? extends DynamicAnimation> from = playing instanceof LinkAnimation link ? link.getFromAnimation() : null;
		final DynamicAnimation left = from == null ? null : from.get();
		return left != null && left.isMainFrameAnimation();
	}
}
