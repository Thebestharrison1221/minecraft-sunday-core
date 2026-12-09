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
import net.fabricmc.loader.api.FabricLoader;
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
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public final class CountdownClient {
   public interface PostEffectHost {
      void mcsunday$setPostEffect(Identifier id);
   }

   public interface PassUniforms {
      Map<String, GpuBuffer> mcsunday$uniforms();
   }

   private static final Identifier EFFECT = Identifier.fromNamespaceAndPath(MinecraftSundayCore.ID, "countdown");
   private static final float GO_FADE = 1.6F;

   private static final int IVORY = 0xFFEDE6DA;
   private static final int AMBER = 0xFFFFC66D;
   private static final int MINT = 0xFF9BE8B4;
   private static final int LABEL = 0xF0EDE6DA;
   private static final int SHADOW = 0x55000000;
   private static final int LETTERBOX = 0xF2050608;

   private static int remaining = -1; // 0 = GO, -1 = idle
   private static int total;
   private static long startNanos;
   private static long lastPacketNanos;
   private static long goNanos;
   private static boolean reportedShader;
   private static final ByteBuffer DATA = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());

   // number sways a bit when you turn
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

   public static void beforeFrame() {
      Minecraft mc = Minecraft.getInstance();
      updateFall(mc);
      if (!active()) {
         return;
      }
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
      float in = smooth(Math.min(1.0F, since(startNanos) / 0.9F));
      float out = go ? smooth(Mth.clamp((t - 0.7F) / 0.8F, 0.0F, 1.0F)) : 0.0F;
      float alpha = in * (1.0F - out);

      // letterbox
      float bars = in * (go ? 1.0F - smooth(Mth.clamp((t - 0.15F) / 0.9F, 0.0F, 1.0F)) : 1.0F);
      int barH = Math.round(g.guiHeight() * 0.08F * bars);
      if (barH > 0) {
         g.fill(0, 0, g.guiWidth(), barH, LETTERBOX);
         g.fill(0, g.guiHeight() - barH, g.guiWidth(), g.guiHeight(), LETTERBOX);
      }

      float cx = g.guiWidth() / 2.0F + swayX;
      float cy = g.guiHeight() * 0.28F;
      float scale = 6.0F;

      // crossfade from the previous number
      float swap = smooth(Math.min(1.0F, t / 0.35F));
      if (swap < 1.0F && (go || remaining < total)) {
         int prev = go ? 1 : remaining + 1;
         number(g, font, String.valueOf(prev), cx, cy, scale * (1.0F - 0.08F * swap), colorFor(prev), alpha * (1.0F - swap));
      }
      String big = go ? "GO" : String.valueOf(remaining);
      number(g, font, big, cx, cy, scale * (1.06F - 0.06F * swap), go ? MINT : colorFor(remaining), alpha * swap);

      tracked(g, font, go ? "live" : "starting in", cx, cy - 4.0F * scale - 14.0F, alpha);
   }

   private static int colorFor(int n) {
      return n <= 3 ? AMBER : IVORY;
   }

   private static void number(GuiGraphicsExtractor g, Font font, String s, float cx, float cy, float scale, int color, float alpha) {
      if (alpha <= 0.01F) {
         return;
      }
      int w = font.width(s);
      g.pose().pushMatrix();
      g.pose().translate(cx, cy);
      g.pose().scale(scale, scale);
      // sub-pixel shadow, a full pixel looks doubled at this scale
      g.pose().pushMatrix();
      g.pose().translate(0.25F, 0.3F);
      g.text(font, s, -w / 2, -4, fade(SHADOW, alpha), false);
      g.pose().popMatrix();
      g.text(font, s, -w / 2, -4, fade(color, alpha), false);
      g.pose().popMatrix();
   }

   private static void tracked(GuiGraphicsExtractor g, Font font, String text, float cx, float y, float alpha) {
      int spacing = 2;
      int width = -spacing;
      for (int i = 0; i < text.length(); i++) {
         width += font.width(AdminPanelScreen.sc(text.substring(i, i + 1))) + spacing;
      }
      float x = cx - width / 2.0F;
      for (int i = 0; i < text.length(); i++) {
         Component ch = AdminPanelScreen.sc(text.substring(i, i + 1));
         g.text(font, ch, Math.round(x) + 1, Math.round(y) + 1, fade(SHADOW, alpha), false);
         g.text(font, ch, Math.round(x), Math.round(y), fade(LABEL, alpha), false);
         x += font.width(ch) + spacing;
      }
   }

   // world drop / rise. keep in sync with shaders/sodium/block_layer_opaque.vsh
   private static boolean falling;
   private static float fallProgress;
   private static float fallAway;
   private static double fallX;
   private static double fallZ;
   private static float fallRadius;
   private static long lastFallNanos;
   public static volatile boolean mirrorShaderPatched;

   // sodium's shader has no absolute chunk coords so it can't do the per-column hash, use a fixed value there
   private static final boolean SODIUM_SHADER = FabricLoader.getInstance().isModLoaded("sodium") && !FabricLoader.getInstance().isModLoaded("mirror");

   private static void updateFall(Minecraft mc) {
      falling = remaining > 0 && mc.player != null;
      if (!falling) {
         return;
      }
      lastFallNanos = System.nanoTime();
      fallProgress = progress();
      fallAway = Math.min(1.0F, since(startNanos) / Math.min(1.5F, total * 0.15F));
      fallX = mc.player.getX();
      fallZ = mc.player.getZ();
      fallRadius = Math.max(32.0F, mc.options.getEffectiveRenderDistance() * 16.0F);
   }

   public static boolean isFalling() {
      return falling;
   }

   public static boolean rebuildTerrain() {
      return falling || lastFallNanos != 0L && since(lastFallNanos) < 0.5F;
   }

   // 0 = still gone, 1 = back in place. nearest first, furthest lands on zero
   private static float landing(int x, int z, float h) {
      double dx = x + 8 - fallX;
      double dz = z + 8 - fallZ;
      float order = (float) Math.min(1.0, Math.sqrt(dx * dx + dz * dz) / fallRadius) * 0.85F + h * 0.15F;
      return Mth.clamp((fallProgress - 0.18F - order * 0.52F) / 0.3F, 0.0F, 1.0F);
   }

   private static float away(float h) {
      return Mth.clamp(fallAway * 1.4F - h * 0.4F, 0.0F, 1.0F);
   }

   public static Matrix4fc sectionMatrix(Matrix4f m, int x, int y, int z) {
      return m.translate(0.0F, sectionOffset(x, y, z), 0.0F);
   }

   private static float columnHash(int x, int z) {
      return SODIUM_SHADER ? 0.5F : hash(x, 0, z);
   }

   public static float offsetAt(double x, double y, double z) {
      return sectionOffset(Mth.floor(x) & ~15, Mth.floor(y) & ~15, Mth.floor(z) & ~15);
   }

   public static float sectionOffset(int x, int y, int z) {
      float h = columnHash(x, z);
      float lp = landing(x, z, h);
      if (lp <= 0.0F) {
         float a = away(h);
         // park it way below once it's dropped, mirror can't fade sections out
         return a >= 1.0F ? -4096.0F : -80.0F * a * a;
      }
      float u = 1.0F - lp;
      return -56.0F * u * u * u; // rise from below, from above you just see the unlit undersides
   }

   public static float sectionVisibility(float visibility, int x, int y, int z) {
      float h = columnHash(x, z);
      float lp = landing(x, z, h);
      float shown = lp <= 0.0F ? 1.0F - smooth(away(h)) : smooth(Math.min(1.0F, lp / 0.4F));
      return visibility * shown;
   }

   // sneaks progress + drop time into sodium's fade-in uniform, negative so the shader knows it's ours
   public static float sodiumFadeSlot(float fadeInFactor) {
      if (!falling) {
         return fadeInFactor;
      }
      int p = Math.round(fallProgress * 1023.0F);
      int a = Math.round(fallAway * 1023.0F);
      return -(p * 1024 + a + 1.0F);
   }

   private static float hash(int x, int y, int z) {
      int h = x * 73856093 ^ y * 19349663 ^ z * 83492791;
      h ^= h >>> 13;
      h *= 0x5bd1e995;
      h ^= h >>> 15;
      return (h & 0xFFFF) / 65535.0F;
   }

   private static float progress() {
      if (remaining <= 0) {
         return 1.0F;
      }
      // local clock, server packets only come once a second
      return Mth.clamp(since(startNanos) / total, 0.0F, 1.0F);
   }

   private static float goAmount() {
      return remaining == 0 ? Math.max(0.0001F, Math.min(1.0F, since(goNanos) / GO_FADE)) : 0.0F;
   }

   private static float since(long nanos) {
      return (System.nanoTime() - nanos) / 1.0E9F;
   }

   private static float smooth(float t) {
      return t * t * (3.0F - 2.0F * t);
   }

   private static int fade(int argb, float alpha) {
      int a = Math.round((argb >>> 24) * Mth.clamp(alpha, 0.0F, 1.0F));
      return a << 24 | argb & 0xFFFFFF;
   }
}
