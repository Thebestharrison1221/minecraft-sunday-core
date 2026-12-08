package dev.blinci.mcsunday.core.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.blinci.mcsunday.core.CountdownShow;
import dev.blinci.mcsunday.core.MinecraftSundayCore;
import dev.blinci.mcsunday.core.client.mixin.PostChainAccessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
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

/**
 * Client half of the countdown upgrade: an animated dial on the HUD (sparks, hype meter, confetti on GO)
 * and the world shader.
 */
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
   private static final float SHADER_FADE = 1.6F;
   // the HUD stays a little longer so the confetti can fall
   private static final float HUD_FADE = 2.6F;

   private static final int WHITE = 0xFFF4F5F7;
   private static final int FAINT = 0xFF8E959F;
   private static final int ACCENT = 0xFFF0B055;
   private static final int RED = 0xFFFF5A4E;
   private static final int GREEN = 0xFF7FE08A;
   private static final int[] CONFETTI = {ACCENT, GREEN, 0xFF6FB7FF, 0xFFFF6B9A, WHITE, 0xFFB98CFF};

   private static final int SEGMENTS = 48;
   private static final float RADIUS = 30.0F;

   private static int remaining = -1; // seconds left; 0 = GO; -1 = idle
   private static int total;
   private static long startNanos;
   private static long lastPacketNanos;
   private static long goNanos;
   private static boolean reportedShader;
   private static final ByteBuffer DATA = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());

   // HUD animation state
   private static final class Spark {
      float x, y, vx, vy, life, max, size, rot, spin, gravity;
      int color;
   }

   private static final List<Spark> SPARKS = new ArrayList<>();
   private static final Random RNG = new Random();
   private static long lastFrameNanos;
   private static int lastSecondSeen = -1;
   private static float orbit;
   private static float hype;
   private static boolean jumpWasDown;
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
            hype = 0.0F;
            SPARKS.clear();
            lastSecondSeen = -1;
            MinecraftSundayCore.LOGGER.info("Countdown board started: {}s", p.remaining());
         }
         remaining = p.remaining();
         total = Math.max(1, p.total());
         lastPacketNanos = now;
         goNanos = 0L;
      } else if (p.remaining() == 0 && remaining > 0) {
         remaining = 0;
         goNanos = now;
         MinecraftSundayCore.LOGGER.info("Countdown board: GO (hype {}%)", Math.round(hype * 100.0F));
      } else {
         remaining = -1;
         goNanos = 0L;
         SPARKS.clear();
      }
   }

   private static boolean active() {
      return remaining > 0 || remaining == 0 && since(goNanos) < HUD_FADE;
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
         SPARKS.clear();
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

      boolean go = remaining == 0;
      float t = go ? since(goNanos) : since(lastPacketNanos);
      float intro = since(startNanos);
      float p = progress();
      int heat = go ? GREEN : p < 0.6F ? mix(WHITE, ACCENT, p / 0.6F) : mix(ACCENT, RED, (p - 0.6F) / 0.4F);

      // the dial swings when you turn your head
      if (mc.player != null) {
         float yaw = mc.player.getYRot();
         if (!Float.isNaN(lastYaw)) {
            swayV -= Mth.wrapDegrees(yaw - lastYaw) * 3.0F;
         }
         lastYaw = yaw;
      }
      swayV += (-swayX * 90.0F - swayV * 10.0F) * dt;
      swayX = Mth.clamp(swayX + swayV * dt, -36.0F, 36.0F);

      // shake on the last three numbers and on GO
      float shake = go ? 5.0F * (float) Math.exp(-t * 5.0F) : remaining <= 3 ? 2.5F * (float) Math.exp(-t * 7.0F) : 0.0F;
      float cx = g.guiWidth() / 2.0F + swayX + (RNG.nextFloat() - 0.5F) * 2.0F * shake;
      float cy = g.guiHeight() * 0.24F + (RNG.nextFloat() - 0.5F) * 2.0F * shake;

      if (remaining != lastSecondSeen) {
         lastSecondSeen = remaining;
         if (go) {
            explode(cx, cy);
         } else if (intro > 0.3F) {
            burst(cx, cy, heat, remaining <= 3 ? 2 : 1);
         }
      }

      hypeInput(mc, cx, cy, heat, dt, go);

      float hudAlpha = go ? 1.0F - Mth.clamp((t - 1.2F) / 1.0F, 0.0F, 1.0F) : 1.0F;

      if (!go) {
         drawRing(g, cx, cy, intro, p, heat, dt);
         // the new number slams in with an elastic overshoot and a colour split; the old one flies off
         float slam = 1.0F + 1.5F * (float) Math.exp(-t * 13.0F) - 0.12F * (float) Math.sin(t * 24.0F) * (float) Math.exp(-t * 7.0F);
         float split = 3.0F * (float) Math.exp(-t * 9.0F);
         if (t < 0.3F && remaining < total) {
            number(g, font, String.valueOf(remaining + 1), cx, cy, 3.2F * (1.0F + t * 4.0F), 0.0F, WHITE, (1.0F - t / 0.3F) * 0.5F);
         }
         number(g, font, String.valueOf(remaining), cx, cy, 3.2F * slam, split, heat, Math.min(1.0F, t * 10.0F));

         Component label = AdminPanelScreen.sc("event starts in");
         g.text(font, label, Math.round(cx - font.width(label) / 2.0F), Math.round(cy - RADIUS - 22.0F), fade(FAINT, Math.min(1.0F, intro * 3.0F)), true);
         drawHype(g, font, cx, cy + RADIUS + 16.0F, heat);
      } else {
         // GO zooms past the camera
         number(g, font, "GO", cx, cy, 3.2F + t * 9.0F, 3.0F + t * 6.0F, GREEN, 1.0F - Mth.clamp(t / 1.1F, 0.0F, 1.0F));
         Component live = AdminPanelScreen.sc("event is live");
         g.text(font, live, Math.round(cx - font.width(live) / 2.0F), Math.round(cy + RADIUS + 12.0F), fade(GREEN, hudAlpha), true);
      }

      updateAndDrawSparks(g, dt);
   }

   private static void drawRing(GuiGraphicsExtractor g, float cx, float cy, float intro, float p, int heat, float dt) {
      for (int i = 0; i < SEGMENTS; i++) {
         // segments unfold one after another when the countdown starts
         float appear = Mth.clamp((intro - i * 0.008F) / 0.15F, 0.0F, 1.0F);
         if (appear <= 0.0F) {
            continue;
         }
         boolean lit = (i + 0.5F) / SEGMENTS <= p;
         boolean lead = lit && (i + 1.5F) / SEGMENTS > p;
         int color = lit ? heat : 0x30FFFFFF;
         int len = lead ? 11 : lit ? 7 : 5;
         g.pose().pushMatrix();
         g.pose().translate(cx, cy);
         g.pose().rotate((float) (i * Math.PI * 2.0 / SEGMENTS));
         g.fill(-1, -Math.round(RADIUS + len), 1, -Math.round(RADIUS), fade(color, appear));
         g.pose().popMatrix();
      }
      // three dashes orbit the dial, faster as zero gets closer
      orbit += dt * (0.8F + 6.0F * p * p);
      for (int d = 0; d < 3; d++) {
         for (int k = 0; k < 5; k++) {
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().rotate(orbit + d * (float) (Math.PI * 2.0 / 3.0) + k * 0.06F);
            g.fill(-1, -Math.round(RADIUS + 16.0F), 1, -Math.round(RADIUS + 13.0F), fade(heat, Math.min(1.0F, intro * 2.0F) * (1.0F - k * 0.18F)));
            g.pose().popMatrix();
         }
      }
   }

   private static void drawHype(GuiGraphicsExtractor g, Font font, float cx, float y, int heat) {
      int bw = 70;
      int x0 = Math.round(cx - bw / 2.0F);
      int y0 = Math.round(y);
      g.fill(x0, y0, x0 + bw, y0 + 3, 0x40FFFFFF);
      boolean max = hype >= 0.999F;
      int barColor = max ? rainbow() : heat;
      g.fill(x0, y0, x0 + Math.round(bw * hype), y0 + 3, barColor);
      Component text;
      int color;
      if (hype < 0.02F) {
         text = AdminPanelScreen.sc("spam space to hype it up");
         color = fade(WHITE, 0.55F + 0.45F * (float) Math.sin(since(startNanos) * 6.0F));
      } else if (max) {
         text = AdminPanelScreen.sc("max hype");
         color = barColor;
      } else {
         text = AdminPanelScreen.sc("hype " + Math.round(hype * 100.0F) + "%");
         color = heat;
      }
      g.text(font, text, Math.round(cx - font.width(text) / 2.0F), y0 + 7, color, true);
   }

   /** space bar fills the hype meter while counting; more hype = bigger confetti on GO */
   private static void hypeInput(Minecraft mc, float cx, float cy, int heat, float dt, boolean go) {
      boolean down = mc.gui.screen() == null && mc.options.keyJump.isDown();
      if (!go) {
         if (down && !jumpWasDown) {
            hype = Math.min(1.0F, hype + 0.07F);
            float by = cy + RADIUS + 16.0F;
            for (int i = 0; i < 6; i++) {
               spark(cx + (RNG.nextFloat() - 0.5F) * 70.0F * hype, by, (RNG.nextFloat() - 0.5F) * 120.0F, -80.0F - RNG.nextFloat() * 160.0F,
                  0.5F + RNG.nextFloat() * 0.4F, 2.0F, 260.0F, hype >= 0.999F ? rainbow() : heat);
            }
         }
         hype = Math.max(0.0F, hype - dt * 0.04F);
      }
      jumpWasDown = down;
   }

   private static void burst(float cx, float cy, int color, int strength) {
      for (int i = 0; i < 28; i++) {
         double a = i * Math.PI * 2.0 / 28.0;
         float speed = 90.0F + RNG.nextFloat() * 40.0F;
         spark(cx + (float) Math.sin(a) * RADIUS, cy - (float) Math.cos(a) * RADIUS,
            (float) Math.sin(a) * speed, -(float) Math.cos(a) * speed, 0.45F, 1.5F, 0.0F, color);
      }
      for (int i = 0; i < 10 * strength; i++) {
         double a = RNG.nextDouble() * Math.PI * 2.0;
         float speed = 140.0F + RNG.nextFloat() * 160.0F;
         spark(cx + (float) Math.sin(a) * RADIUS, cy - (float) Math.cos(a) * RADIUS,
            (float) Math.sin(a) * speed, -(float) Math.cos(a) * speed, 0.6F + RNG.nextFloat() * 0.5F, 2.0F, 120.0F, color);
      }
   }

   /** GO: the ring shatters and confetti fills the screen */
   private static void explode(float cx, float cy) {
      for (int i = 0; i < SEGMENTS; i++) {
         double a = i * Math.PI * 2.0 / SEGMENTS;
         float speed = 160.0F + RNG.nextFloat() * 160.0F;
         spark(cx + (float) Math.sin(a) * RADIUS, cy - (float) Math.cos(a) * RADIUS,
            (float) Math.sin(a) * speed, -(float) Math.cos(a) * speed, 1.0F + RNG.nextFloat() * 0.6F, 2.5F, 200.0F, GREEN);
      }
      int confetti = 90 + Math.round(hype * 230.0F);
      for (int i = 0; i < confetti; i++) {
         double a = RNG.nextDouble() * Math.PI * 2.0;
         float speed = 120.0F + RNG.nextFloat() * 320.0F * (0.7F + hype * 0.6F);
         spark(cx, cy, (float) Math.cos(a) * speed, (float) Math.sin(a) * speed - 120.0F,
            1.4F + RNG.nextFloat() * 1.1F, 2.0F + RNG.nextFloat() * 2.5F, 380.0F, CONFETTI[RNG.nextInt(CONFETTI.length)]);
      }
   }

   private static void spark(float x, float y, float vx, float vy, float life, float size, float gravity, int color) {
      if (SPARKS.size() >= 700) {
         return;
      }
      Spark s = new Spark();
      s.x = x;
      s.y = y;
      s.vx = vx;
      s.vy = vy;
      s.life = life;
      s.max = life;
      s.size = size;
      s.gravity = gravity;
      s.color = color;
      s.rot = RNG.nextFloat() * 6.28F;
      s.spin = (RNG.nextFloat() - 0.5F) * 14.0F;
      SPARKS.add(s);
   }

   private static void updateAndDrawSparks(GuiGraphicsExtractor g, float dt) {
      Iterator<Spark> it = SPARKS.iterator();
      while (it.hasNext()) {
         Spark s = it.next();
         s.life -= dt;
         if (s.life <= 0.0F) {
            it.remove();
            continue;
         }
         s.vy += s.gravity * dt;
         s.vx *= 1.0F - 1.2F * dt;
         s.x += s.vx * dt;
         s.y += s.vy * dt;
         s.rot += s.spin * dt;
         float half = s.size / 2.0F;
         g.pose().pushMatrix();
         g.pose().translate(s.x, s.y);
         g.pose().rotate(s.rot);
         g.pose().scale(half, half);
         g.fill(-1, -1, 1, 1, fade(s.color, Math.min(1.0F, s.life / s.max * 1.5F)));
         g.pose().popMatrix();
      }
   }

   /** a scaled number with red/cyan ghost copies split sideways */
   private static void number(GuiGraphicsExtractor g, Font font, String s, float cx, float cy, float scale, float split, int color, float alpha) {
      if (alpha <= 0.01F) {
         return;
      }
      int w = font.width(s);
      if (split > 0.2F) {
         numberAt(g, font, s, w, cx + split, cy, scale, fade(0xFFFF4060, alpha * 0.55F), false);
         numberAt(g, font, s, w, cx - split, cy, scale, fade(0xFF40E0FF, alpha * 0.55F), false);
      }
      numberAt(g, font, s, w, cx, cy, scale, fade(color, alpha), true);
   }

   private static void numberAt(GuiGraphicsExtractor g, Font font, String s, int w, float cx, float cy, float scale, int color, boolean shadow) {
      g.pose().pushMatrix();
      g.pose().translate(cx, cy);
      g.pose().scale(scale, scale);
      g.text(font, s, -w / 2, -4, color, shadow);
      g.pose().popMatrix();
   }

   // ---- timing and colour ----

   private static float progress() {
      if (remaining <= 0) {
         return 1.0F;
      }
      float exact = remaining - Math.min(1.0F, since(lastPacketNanos));
      return Mth.clamp(1.0F - exact / total, 0.0F, 1.0F);
   }

   private static float goAmount() {
      return remaining == 0 ? Math.max(0.0001F, Math.min(1.0F, since(goNanos) / SHADER_FADE)) : 0.0F;
   }

   private static float since(long nanos) {
      return (System.nanoTime() - nanos) / 1.0E9F;
   }

   private static int rainbow() {
      return 0xFF000000 | Mth.hsvToRgb(since(startNanos) * 0.8F % 1.0F, 0.6F, 1.0F);
   }

   private static int mix(int a, int b, float t) {
      t = Mth.clamp(t, 0.0F, 1.0F);
      int r = Math.round(((a >> 16) & 0xFF) * (1.0F - t) + ((b >> 16) & 0xFF) * t);
      int gr = Math.round(((a >> 8) & 0xFF) * (1.0F - t) + ((b >> 8) & 0xFF) * t);
      int bl = Math.round((a & 0xFF) * (1.0F - t) + (b & 0xFF) * t);
      return 0xFF000000 | r << 16 | gr << 8 | bl;
   }

   private static int fade(int argb, float alpha) {
      int a = Math.round((argb >>> 24) * Mth.clamp(alpha, 0.0F, 1.0F));
      return a << 24 | argb & 0xFFFFFF;
   }
}
