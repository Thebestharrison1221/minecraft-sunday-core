package dev.blinci.mcsunday.core.client.mixin;

import dev.blinci.mcsunday.core.client.MinecraftSundayCoreClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Reads command replies at the packet, before chat mods (e.g. Chatterbox) cancel or reroute them.
@Mixin(ClientPacketListener.class)
abstract class SystemChatMixin {
   @Inject(method = "handleSystemChat", at = @At("HEAD"))
   private void mcsunday$capture(ClientboundSystemChatPacket packet, CallbackInfo ci) {
      // the handler first runs on the network thread and re-queues itself; only record once, on the client thread
      if (!packet.overlay() && Minecraft.getInstance().isSameThread()) {
         MinecraftSundayCoreClient.record(packet.content().getString());
      }
   }
}
