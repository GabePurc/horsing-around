package dev.horsingaround.client.neoforge;

//? if <1.21.2 {
/*import dev.horsingaround.client.compat.EpicFightRider;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.LinkAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.event.EpicFightClientEventHooks;
import yesman.epicfight.api.client.event.types.render.ValidatePlayerModelEvent;
import yesman.epicfight.client.world.capabilites.entitypatch.player.AbstractClientPlayerPatch;
*///?}

/** Epic Fight's question, whether it draws a player itself (see {@code EpicFightRider}). Only loaded with Epic Fight. */
final class EpicFightModel {
	private EpicFightModel() {
	}

	//? if <1.21.2 {
	/*static void register() {
		EpicFightClientEventHooks.Render.VALIDATE_PLAYER_MODEL_TO_RENDER.registerEvent(EpicFightModel::answer);
	}

	private static void answer(final ValidatePlayerModelEvent event) {
		final AbstractClientPlayerPatch<?> patch = event.getPlayerPatch();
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
	*///?}
}
