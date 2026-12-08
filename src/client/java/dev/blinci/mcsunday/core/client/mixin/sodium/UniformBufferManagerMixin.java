package dev.blinci.mcsunday.core.client.mixin.sodium;

import dev.blinci.mcsunday.core.client.CountdownClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Carries the countdown into Sodium's chunk shader through the chunk fade-in slot (the only float it writes). */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager$GlobalUniforms")
public class UniformBufferManagerMixin {
   @ModifyArg(
      method = "write",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;"),
      require = 0
   )
   private float mcsunday$fadeSlot(float fadeInFactor) {
      return CountdownClient.sodiumFadeSlot(fadeInFactor);
   }
}
