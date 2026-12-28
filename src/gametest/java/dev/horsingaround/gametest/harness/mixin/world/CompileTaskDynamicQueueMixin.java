package dev.horsingaround.gametest.harness.mixin.world;

// 1.21.8 counts the chunk sections waiting to be drawn apart from their list, and forgets to count down when it drops a
// cancelled one. Its queue then never reads as empty, and waiting for the chunks to render never ends. Count the list, as
// the other versions do.
//? if =1.21.8 {
/*import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.chunk.CompileTaskDynamicQueue;

@Mixin(CompileTaskDynamicQueue.class)
public class CompileTaskDynamicQueueMixin {
	@Shadow
	@Final
	private List<?> tasks;

	@Inject(method = "size", at = @At("HEAD"), cancellable = true)
	private void countTheList(CallbackInfoReturnable<Integer> cir) {
		synchronized (this) {
			cir.setReturnValue(this.tasks.size());
		}
	}
}
*///?}
