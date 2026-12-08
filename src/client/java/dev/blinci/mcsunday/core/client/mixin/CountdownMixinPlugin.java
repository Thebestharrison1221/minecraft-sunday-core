package dev.blinci.mcsunday.core.client.mixin;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Sodium and Mirror replace vanilla chunk rendering, so the falling-world hooks depend on which is installed. */
public class CountdownMixinPlugin implements IMixinConfigPlugin {
   private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
   private static final boolean MIRROR = FabricLoader.getInstance().isModLoaded("mirror");

   @Override
   public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
      if (mixinClassName.contains(".mirror.")) {
         return MIRROR;
      }
      if (mixinClassName.contains(".sodium.")) {
         return SODIUM;
      }
      if (mixinClassName.endsWith(".ChunkSectionInfoMixin")) {
         return !SODIUM;
      }
      return true;
   }

   @Override
   public void onLoad(String mixinPackage) {
   }

   @Override
   public String getRefMapperConfig() {
      return null;
   }

   @Override
   public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
   }

   @Override
   public List<String> getMixins() {
      return null;
   }

   @Override
   public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }

   @Override
   public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }
}
