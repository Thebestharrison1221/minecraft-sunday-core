package dev.blinci.mcsunday.core.client.mixin.sodium;

import dev.blinci.mcsunday.core.MinecraftSundayCore;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Swaps Sodium's chunk vertex shader for a copy that can drop each section into place. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer")
public class ShaderChunkRendererMixin {
   @ModifyArg(
      method = "createShader",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;withVertexShader(Lnet/minecraft/resources/Identifier;)Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;"),
      require = 0
   )
   private Identifier mcsunday$vertexShader(Identifier id) {
      return Identifier.fromNamespaceAndPath(MinecraftSundayCore.ID, "sodium/block_layer_opaque");
   }
}
