package dev.blinci.mcsunday.core.client.mixin.mirror;

import com.llamalad7.mixinextras.sugar.Local;
import dev.blinci.mcsunday.core.MinecraftSundayCore;
import dev.blinci.mcsunday.core.client.CountdownClient;
import java.lang.reflect.Field;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The Mirror renderer draws terrain itself from a list of section origins. During the countdown each
 * section's offset goes into the origin's spare w slot (1/256 block steps, read by the patched shader),
 * or, if the shader patch did not apply, into y in whole blocks.
 */
@Pseudo
@Mixin(targets = "dev.krl.mirror.client.render.world.WorldGeometryRenderer$Frame")
public class WorldGeometryFrameMixin {
   @Unique private static Field outerField;
   @Unique private static Field storeField;
   @Unique private static boolean broken;

   @ModifyVariable(method = "addSection", at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
   private int mcsunday$sectionY(int y, @Local(argsOnly = true, ordinal = 0) int x, @Local(argsOnly = true, ordinal = 2) int z) {
      if (!CountdownClient.isFalling() || CountdownClient.mirrorShaderPatched && !broken) {
         return y;
      }
      return y + Math.round(CountdownClient.sectionOffset(x, y, z));
   }

   @Inject(method = "addSection", at = @At("RETURN"), require = 0)
   private void mcsunday$sectionOffset(int x, int y, int z, CallbackInfoReturnable<Integer> cir) {
      if (!CountdownClient.isFalling() || !CountdownClient.mirrorShaderPatched || broken) {
         return;
      }
      try {
         if (storeField == null) {
            outerField = getClass().getDeclaredField("this$0");
            outerField.setAccessible(true);
            storeField = outerField.getType().getDeclaredField("sectionOriginStore");
            storeField.setAccessible(true);
         }
         int[] store = (int[]) storeField.get(outerField.get(this));
         store[cir.getReturnValue() * 4 + 3] = Math.round(CountdownClient.sectionOffset(x, y, z) * 256.0F);
      } catch (ReflectiveOperationException | RuntimeException e) {
         broken = true; // fall back to whole-block steps
         MinecraftSundayCore.LOGGER.warn("Countdown: smooth chunk motion unavailable with this Mirror version", e);
      }
   }
}
