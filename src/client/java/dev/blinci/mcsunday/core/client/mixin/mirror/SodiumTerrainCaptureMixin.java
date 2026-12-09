package dev.blinci.mcsunday.core.client.mixin.mirror;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.blinci.mcsunday.core.client.CountdownClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Mirror caches each Sodium region's draw list and reuses the whole terrain capture while those lists
 * are unchanged, so moved sections would only update now and then. Rebuild them every frame while the
 * countdown moves the world (and briefly after, so normal face culling comes back).
 */
@Pseudo
@Mixin(targets = "dev.krl.mirror.compat.sodium.SodiumTerrainCapture")
public class SodiumTerrainCaptureMixin {
   @ModifyExpressionValue(
      method = "capture",
      at = @At(value = "INVOKE", target = "Ldev/krl/mirror/compat/sodium/SodiumBatchCommands;mirror$commands()[I"),
      require = 0
   )
   private static int[] mcsunday$rebuildWhileMoving(int[] cached) {
      return CountdownClient.rebuildTerrain() ? null : cached;
   }
}
