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

   private static final int IVORY = 0xFFEDE6DA;
   private static final int AMBER = 0xFFFFC66D;
   private static final int MINT = 0xFF9BE8B4;
   private static final int LABEL = 0xB4EDE6DA;
   private static final int SHADOW = 0x70000000;
   private static final int LETTERBOX = 0xF2050608;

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
      float in = ease(Math.min(1.0F, since(startNanos) / 0.6F));
      float out = go ? Mth.clamp((t - 0.6F) / 0.8F, 0.0F, 1.0F) : 0.0F;
      float alpha = in * (1.0F - out);

      // cinematic bars slide in for the countdown and pull away on GO
      float bars = in * (go ? 1.0F - ease(Mth.clamp((t - 0.1F) / 0.5F, 0.0F, 1.0F)) : 1.0F);
      int barH = Math.round(g.guiHeight() * 0.085F * bars);
      if (barH > 0) {
         g.fill(0, 0, g.guiWidth(), barH, LETTERBOX);
         g.fill(0, g.guiHeight() - barH, g.guiWidth(), g.guiHeight(), LETTERBOX);
      }

      float cx = g.guiWidth() / 2.0F + swayX;
      float cy = g.guiHeight() * 0.27F;
      float scale = 5.0F;

      // each new number drops in from just above
      float drop = 1.0F - ease(Math.min(1.0F, t / 0.2F));
      String big = go ? "GO" : String.valueOf(remaining);
      int color = go ? MINT : remaining <= 3 ? AMBER : IVORY;
      float numberAlpha = alpha * (1.0F - drop * 0.8F);
      float ny = cy - drop * 6.0F - out * 8.0F;
      g.pose().pushMatrix();
      g.pose().translate(cx, ny);
      g.pose().scale(scale, scale);
      int w = font.width(big);
      g.text(font, big, -w / 2 + 1, -3, fade(SHADOW, numberAlpha), false);
      g.text(font, big, -w / 2, -4, fade(color, numberAlpha), false);
      g.pose().popMatrix();

      // letter-spaced label sitting just above the number
      tracked(g, font, go ? "live" : "starting in", cx, ny - 4.0F * scale - 13.0F, fade(LABEL, alpha));
   }

   private static void tracked(GuiGraphicsExtractor g, Font font, String text, float cx, float y, int color) {
      int spacing = 2;
      int width = -spacing;
      for (int i = 0; i < text.length(); i++) {
         width += font.width(AdminPanelScreen.sc(text.substring(i, i + 1))) + spacing;
      }
      float x = cx - width / 2.0F;
      for (int i = 0; i < text.length(); i++) {
         Component ch = AdminPanelScreen.sc(text.substring(i, i + 1));
         g.text(font, ch, Math.round(x), Math.round(y), color, false);
         x += font.width(ch) + spacing;
      }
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
