package dev.blinci.mcsunday.core.client.mixin;

import dev.blinci.mcsunday.core.client.CountdownClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Entities move with the chunk they stand in while the countdown moves the world. */
@Mixin(EntityRenderer.class)
public class EntityRendererMixin {
   @Inject(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"), require = 0)
   private void mcsunday$followChunk(Entity entity, float partialTick, CallbackInfoReturnable<EntityRenderState> cir) {
      if (CountdownClient.isFalling() && entity != Minecraft.getInstance().player) {
         EntityRenderState state = cir.getReturnValue();
         state.y += CountdownClient.offsetAt(state.x, state.y, state.z);
      }
   }
}
