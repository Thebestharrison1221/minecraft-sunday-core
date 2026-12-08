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

/** Client half of the countdown upgrade: the board on screen and the world shader. */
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

   private static final int BG = 0xE00A0C10;
   private static final int EDGE = 0x40FFFFFF;
   private static final int TEXT = 0xFFF4F5F7;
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

   private CountdownClient() {
   }

   static void register() {
      ClientPlayNetworking.registerGlobalReceiver(CountdownShow.Payload.TYPE, (payload, context) -> onPacket(payload));
      HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MinecraftSundayCore.ID, "countdown_board"), CountdownClient::drawBoard);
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

   // ---- the board ----

   private static void drawBoard(GuiGraphicsExtractor g, DeltaTracker delta) {
      if (!active()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      Font font = mc.font;
      int w = 150;
      int h = 86;
      int x = (g.guiWidth() - w) / 2;
      // drops in when the countdown starts, lifts away after GO
      float in = ease(Math.min(1.0F, since(startNanos) / 0.45F));
      float out = remaining == 0 ? ease(Math.min(1.0F, since(goNanos) / GO_FADE)) : 0.0F;
      float alpha = in * (1.0F - out);
      int y = Math.round(g.guiHeight() * 0.1F - (1.0F - in) * 30.0F - out * 24.0F);

      g.fill(x, y, x + w, y + h, fade(BG, alpha));
      g.outline(x, y, w, h, fade(EDGE, alpha));
      g.fill(x, y, x + w, y + 2, fade(remaining == 0 ? GREEN : ACCENT, alpha));

      Component label = AdminPanelScreen.sc(remaining == 0 ? "event is live" : "event starts in");
      g.text(font, label, x + (w - font.width(label)) / 2, y + 9, fade(FAINT, alpha), false);

      String big = remaining == 0 ? "GO" : String.valueOf(remaining);
      int color = remaining == 0 ? GREEN : remaining <= 3 ? ACCENT : TEXT;
      float scale = 4.0F;
      g.pose().pushMatrix();
      g.pose().translate(x + w / 2.0F, y + 44.0F);
      g.pose().scale(scale, scale);
      g.text(font, big, -font.width(big) / 2, -4, fade(color, alpha), true);
      g.pose().popMatrix();

      // progress bar with a notch per second
      int bx = x + 12;
      int bw = w - 24;
      int by = y + h - 14;
      g.fill(bx, by, bx + bw, by + 4, fade(0x30FFFFFF, alpha));
      g.fill(bx, by, bx + Math.round(bw * (remaining == 0 ? 1.0F : progress())), by + 4, fade(color, alpha));
      if (total <= 30) {
         for (int i = 1; i < total; i++) {
            int nx = bx + bw * i / total;
            g.fill(nx, by, nx + 1, by + 4, fade(0xA00A0C10, alpha));
         }
      }
   }

   // ---- timing ----

   private static float progress() {
      if (remaining <= 0) {
         return 1.0F;
      }
      float exact = remaining - Math.min(1.0F, since(lastPacketNanos));
      return Math.max(0.0F, Math.min(1.0F, 1.0F - exact / total));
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
      int a = Math.round((argb >>> 24) * Math.max(0.0F, Math.min(1.0F, alpha)));
      return a << 24 | argb & 0xFFFFFF;
   }
}
