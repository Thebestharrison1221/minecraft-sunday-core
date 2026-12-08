package dev.blinci.mcsunday.core.client.mixin;

import com.mojang.blaze3d.buffers.GpuBuffer;
import dev.blinci.mcsunday.core.client.CountdownClient;
import java.util.Map;
import net.minecraft.client.renderer.PostPass;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(PostPass.class)
public abstract class PostPassMixin implements CountdownClient.PassUniforms {
   @Shadow
   @Final
   private Map<String, GpuBuffer> customUniforms;

   @Override
   public Map<String, GpuBuffer> mcsunday$uniforms() {
      return customUniforms;
   }

   // vanilla creates post uniform buffers read-only; allow writes so the countdown effect can animate them
   @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
      target = "Lcom/mojang/blaze3d/systems/GpuDevice;createBuffer(Ljava/util/function/Supplier;ILjava/nio/ByteBuffer;)Lcom/mojang/blaze3d/buffers/GpuBuffer;",
      ordinal = 0), index = 1)
   private int mcsunday$writable(int usage) {
      return usage | GpuBuffer.USAGE_COPY_DST;
   }
}
