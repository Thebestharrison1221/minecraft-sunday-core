package dev.blinci.mcsunday.core.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.blinci.mcsunday.core.CountdownShow;
import dev.blinci.mcsunday.core.MinecraftSundayCore;
import dev.blinci.mcsunday.core.client.mixin.PostChainAccessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** Client half of the countdown upgrade: a big number on the HUD and the world shader. */
public final class CountdownClient {
   /** implemented on GameRenderer by GameRendererMixin */
   public interface PostEffectHost {
      void mcsunday$setPostEffect(Identifier id);
   }

   /** implemented on PostPass by PostPassMixin */
   public interface PassUniforms {
      Map<String, GpuBuffer> mcsunday$uniforms();
   }

   private static final Identifier EFFECT = Identifier.fromNamespaceAndPath(MinecraftSundayCore.ID, "countdown");
   private static final float GO_FADE = 1.6F;

   private static final int WHITE = 0xFFF4F5F7;
   private static final int FAINT = 0xFF8E959F;
   private static final int ACCENT = 0xFFF0B055;
   private static final int GREEN = 0xFF7FE08A;

   private static int remaining = -1; // seconds left; 0 = GO; -1 = idle
   private static int total;
   private static long startNanos;
   private static long lastPacketNanos;
   private static long goNanos;
   private static boolean reportedShader;
   private static final ByteBuffer DATA = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());

   // the number drifts a little against camera turns, then settles
   private static long lastFrameNanos;
   private static float swayX;
   private static float swayV;
   private static float lastYaw = Float.NaN;

   private CountdownClient() {
   }

   static void register() {
      ClientPlayNetworking.registerGlobalReceiver(CountdownShow.Payload.TYPE, (payload, context) -> onPacket(payload));
      HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MinecraftSundayCore.ID, "countdown_board"), CountdownClient::drawHud);
      ClientTickEvents.END_CLIENT_TICK.register(CountdownClient::tick);
   }

   private static void onPacket(CountdownShow.Payload p) {
      long now = System.nanoTime();
      if (p.remaining() > 0) {
         if (remaining <= 0) {
            startNanos = now;
            reportedShader = false;
            MinecraftSundayCore.LOGGER.info("Countdown board started: {}s", p.remaining());
         }
         remaining = p.remaining();
         total = Math.max(1, p.total());
         lastPacketNanos = now;
         goNanos = 0L;
      } else if (p.remaining() == 0 && remaining > 0) {
         remaining = 0;
         goNanos = now;
         MinecraftSundayCore.LOGGER.info("Countdown board: GO");
      } else {
         remaining = -1;
         goNanos = 0L;
      }
   }

   private static boolean active() {
      return remaining > 0 || remaining == 0 && since(goNanos) < GO_FADE;
   }

   private static void tick(Minecraft mc) {
      if (mc.level == null) {
         remaining = -1;
      }
      boolean ours = EFFECT.equals(mc.gameRenderer.currentPostEffect());
      if (active() && !ours) {
         ((PostEffectHost) mc.gameRenderer).mcsunday$setPostEffect(EFFECT);
         if (!reportedShader) {
            reportedShader = true;
            boolean loaded = mc.getShaderManager().getPostChain(EFFECT, LevelTargetBundle.MAIN_TARGETS) != null;
            MinecraftSundayCore.LOGGER.info("Countdown shader {}", loaded ? "active" : "FAILED to load (board still shows)");
         }
      } else if (!active() && ours) {
         mc.gameRenderer.clearPostEffect();
      }
      if (remaining == 0 && !active()) {
         remaining = -1;
      }
   }

   /** called at the start of every frame: feeds progress and time into the shader */
   public static void beforeFrame() {
      if (!active()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (!EFFECT.equals(mc.gameRenderer.currentPostEffect())) {
         return;
      }
      PostChain chain = mc.getShaderManager().getPostChain(EFFECT, LevelTargetBundle.MAIN_TARGETS);
      if (chain == null) {
         return;
      }
      DATA.clear();
      DATA.putFloat(progress()).putFloat(since(startNanos) % 1000.0F).putFloat(goAmount());
      DATA.flip();
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      for (PostPass pass : ((PostChainAccessor) chain).mcsunday$passes()) {
         GpuBuffer buffer = ((PassUniforms) pass).mcsunday$uniforms().get("CountdownConfig");
         if (buffer != null) {
            DATA.rewind();
            encoder.writeToBuffer(buffer.slice(), DATA);
         }
      }
   }

   // ---- HUD ----

   private static void drawHud(GuiGraphicsExtractor g, DeltaTracker delta) {
      if (!active()) {
         lastFrameNanos = 0L;
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      Font font = mc.font;
      long now = System.nanoTime();
      float dt = lastFrameNanos == 0L ? 0.0F : Math.min(0.05F, (now - lastFrameNanos) / 1.0E9F);
      lastFrameNanos = now;

      if (mc.player != null) {
         float yaw = mc.player.getYRot();
         if (!Float.isNaN(lastYaw)) {
            swayV -= Mth.wrapDegrees(yaw - lastYaw) * 1.5F;
         }
         lastYaw = yaw;
      }
      swayV += (-swayX * 80.0F - swayV * 12.0F) * dt;
      swayX = Mth.clamp(swayX + swayV * dt, -12.0F, 12.0F);

      boolean go = remaining == 0;
      float t = go ? since(goNanos) : since(lastPacketNanos);
      float cx = g.guiWidth() / 2.0F + swayX;
      float cy = g.guiHeight() * 0.22F;
      float in = Math.min(1.0F, since(startNanos) * 3.0F);
      float out = go ? Mth.clamp((t - 0.6F) / 0.8F, 0.0F, 1.0F) : 0.0F;
      float alpha = in * (1.0F - out);

      Component label = AdminPanelScreen.sc(go ? "live" : "starting in");
      g.text(font, label, Math.round(cx - font.width(label) / 2.0F), Math.round(cy - 26.0F), fade(FAINT, alpha), false);

      // each new number drops in from just above
      float drop = 1.0F - ease(Math.min(1.0F, t / 0.18F));
      String big = go ? "GO" : String.valueOf(remaining);
      int color = go ? GREEN : remaining <= 3 ? ACCENT : WHITE;
      g.pose().pushMatrix();
      g.pose().translate(cx, cy - drop * 6.0F - out * 8.0F);
      g.pose().scale(4.0F, 4.0F);
      g.text(font, big, -font.width(big) / 2, -4, fade(color, alpha * (1.0F - drop * 0.8F)), false);
      g.pose().popMatrix();

      int bw = 60;
      int x0 = Math.round(cx - bw / 2.0F);
      int y0 = Math.round(cy + 22.0F);
      g.fill(x0, y0, x0 + bw, y0 + 1, fade(0x40FFFFFF, alpha));
      g.fill(x0, y0, x0 + Math.round(bw * progress()), y0 + 1, fade(color, alpha));
   }

   // ---- timing ----

   private static float progress() {
      if (remaining <= 0) {
         return 1.0F;
      }
      float exact = remaining - Math.min(1.0F, since(lastPacketNanos));
      return Mth.clamp(1.0F - exact / total, 0.0F, 1.0F);
   }

   private static float goAmount() {
      return remaining == 0 ? Math.max(0.0001F, Math.min(1.0F, since(goNanos) / GO_FADE)) : 0.0F;
   }

   private static float since(long nanos) {
      return (System.nanoTime() - nanos) / 1.0E9F;
   }

   private static float ease(float t) {
      return 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
   }

   private static int fade(int argb, float alpha) {
      int a = Math.round((argb >>> 24) * Mth.clamp(alpha, 0.0F, 1.0F));
      return a << 24 | argb & 0xFFFFFF;
   }
}
