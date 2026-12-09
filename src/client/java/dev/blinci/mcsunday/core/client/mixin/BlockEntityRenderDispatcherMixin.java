package dev.blinci.mcsunday.core.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.blinci.mcsunday.core.client.CountdownClient;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chests, signs and other block entities move with their chunk while the countdown moves the world. */
@Mixin(BlockEntityRenderDispatcher.class)
public class BlockEntityRenderDispatcherMixin {
   @Unique private static float shifted;

   @Inject(method = "submit", at = @At("HEAD"), require = 0)
   private void mcsunday$shift(BlockEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
      shifted = CountdownClient.isFalling() && state.blockPos != null
         ? CountdownClient.offsetAt(state.blockPos.getX(), state.blockPos.getY(), state.blockPos.getZ())
         : 0.0F;
      if (shifted != 0.0F) {
         pose.translate(0.0F, shifted, 0.0F);
      }
   }

   @Inject(method = "submit", at = @At("RETURN"), require = 0)
   private void mcsunday$unshift(BlockEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
      if (shifted != 0.0F) {
         pose.translate(0.0F, -shifted, 0.0F);
         shifted = 0.0F;
      }
   }
}
