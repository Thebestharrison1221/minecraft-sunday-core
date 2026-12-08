package dev.blinci.mcsunday.core.client.mixin;

import dev.blinci.mcsunday.core.client.CountdownClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin implements CountdownClient.PostEffectHost {
   @Shadow
   private void setPostEffect(Identifier id) {
   }

   @Override
   public void mcsunday$setPostEffect(Identifier id) {
      setPostEffect(id);
   }

   @Inject(method = "render", at = @At("HEAD"))
   private void mcsunday$beforeRender(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
      CountdownClient.beforeFrame();
   }
}
