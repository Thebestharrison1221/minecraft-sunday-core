package dev.blinci.mcsunday.core.client.mixin.mirror;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.blinci.mcsunday.core.client.CountdownClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Lets Mirror's terrain shaders add the countdown's sub-block offset kept in each section origin's w. */
@Pseudo
@Mixin(targets = "dev.krl.mirror.api.client.gpu.shader.GpuShaderIncludeResolver")
public class ShaderIncludeResolverMixin {
   private static final String ORIGIN = "vec3(WorldSectionOrigins[BASE_INSTANCE].xyz - WorldCameraBlock)";
   private static final String SHIFTED = "(" + ORIGIN + " + vec3(0.0, float(WorldSectionOrigins[BASE_INSTANCE].w) * 0.00390625, 0.0))";

   @ModifyReturnValue(method = "expand(Ljava/lang/String;Ljava/lang/String;Ljava/util/function/Function;)Ljava/lang/String;", at = @At("RETURN"), require = 0)
   private static String mcsunday$shiftSections(String source) {
      if (source == null || !source.contains(ORIGIN)) {
         return source;
      }
      CountdownClient.mirrorShaderPatched = true;
      return source.replace(ORIGIN, SHIFTED);
   }
}
