package dev.blinci.mcsunday.core.client.mixin.mirror;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.blinci.mcsunday.core.client.CountdownClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// mirror caches the draw lists per region, which made the sections stutter. force a rebuild while moving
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
