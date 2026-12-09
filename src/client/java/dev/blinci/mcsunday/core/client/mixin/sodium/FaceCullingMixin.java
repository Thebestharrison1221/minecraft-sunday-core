package dev.blinci.mcsunday.core.client.mixin.sodium;

import dev.blinci.mcsunday.core.client.CountdownClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// face culling uses the real section position, moved sections end up see-through without this
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer")
public class FaceCullingMixin {
   @Inject(method = "getVisibleFaces", at = @At("HEAD"), cancellable = true, require = 0)
   private static void mcsunday$allFaces(int camX, int camY, int camZ, int x, int y, int z, CallbackInfoReturnable<Integer> cir) {
      if (CountdownClient.isFalling()) {
         cir.setReturnValue(-1);
      }
   }
}
