package dev.blinci.mcsunday.core.client.mixin;

import dev.blinci.mcsunday.core.client.CountdownClient;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla chunk rendering: lets the countdown move each chunk section on its own. */
@Mixin(targets = "net.minecraft.client.renderer.DynamicUniforms$ChunkSectionInfo")
public class ChunkSectionInfoMixin {
   @Shadow @Final @Mutable private Matrix4fc modelView;
   @Shadow @Final @Mutable private float visibility;
   @Shadow @Final private int x;
   @Shadow @Final private int y;
   @Shadow @Final private int z;

   @Inject(method = "<init>", at = @At("RETURN"), require = 0)
   private void mcsunday$fall(CallbackInfo ci) {
      if (CountdownClient.isFalling()) {
         modelView = CountdownClient.sectionMatrix(new Matrix4f(modelView), x, y, z);
         visibility = CountdownClient.sectionVisibility(visibility, x, y, z);
      }
   }
}
