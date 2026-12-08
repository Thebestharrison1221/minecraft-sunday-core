package dev.blinci.mcsunday.core;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * Countdown upgrade (off by default, config/mcsunday_core.properties). When on, the COUNTDOWN phase runs a real
 * timer: clients with this mod get an on-screen board and a screen shader, everyone else gets plain titles,
 * and the event goes LIVE automatically at zero.
 */
public final class CountdownShow {
   /** remaining: seconds left (total..1), 0 = go, -1 = cancelled */
   public record Payload(int remaining, int total) implements CustomPacketPayload {
      public static final Type<Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(MinecraftSundayCore.ID, "countdown"));
      public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC =
         StreamCodec.composite(ByteBufCodecs.VAR_INT, Payload::remaining, ByteBufCodecs.VAR_INT, Payload::total, Payload::new);

      @Override
      public Type<Payload> type() {
         return TYPE;
      }
   }

   private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("mcsunday_core.properties");
   private static boolean enabled;
   private static int seconds = 10;

   private static MinecraftServer server;
   private static int ticksLeft = -1;
   private static int total;

   private CountdownShow() {
   }

   static void register() {
      PayloadTypeRegistry.clientboundPlay().register(Payload.TYPE, Payload.CODEC);
      load();
      CoreApi.onTransition(CountdownShow::onTransition);
      ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
      ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
         server = null;
         ticksLeft = -1;
      });
      ServerTickEvents.END_SERVER_TICK.register(s -> tick());
      // merges into the existing /mscore node
      CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
         Commands.literal("mscore").requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
            .then(Commands.literal("config")
               .executes(CountdownShow::show)
               .then(Commands.literal("countdownUpgrade")
                  .then(Commands.literal("on").executes(c -> setEnabled(c, true)))
                  .then(Commands.literal("off").executes(c -> setEnabled(c, false))))
               .then(Commands.literal("countdownSeconds")
                  .then(Commands.argument("seconds", IntegerArgumentType.integer(3, 60))
                     .executes(c -> setSeconds(c, IntegerArgumentType.getInteger(c, "seconds"))))))));
   }

   private static void onTransition(EventEngine.Transition tx) {
      Phase after = tx.after().phase();
      if (after == Phase.COUNTDOWN && enabled) {
         total = seconds;
         ticksLeft = seconds * 20;
         broadcast(total);
      } else if (ticksLeft >= 0) {
         // left COUNTDOWN: zero reached, staff pressed Start early, or it was reset
         ticksLeft = -1;
         broadcast(after == Phase.LIVE ? 0 : -1);
      }
   }

   private static void tick() {
      if (ticksLeft <= 0 || server == null) {
         return;
      }
      ticksLeft--;
      if (ticksLeft > 0 && ticksLeft % 20 == 0) {
         broadcast(ticksLeft / 20);
      } else if (ticksLeft == 0) {
         try {
            CoreRuntime.perform(EventEngine.Action.START);
         } catch (Exception e) {
            MinecraftSundayCore.LOGGER.error("Countdown reached zero but the event could not start", e);
            ticksLeft = -1;
            broadcast(-1);
         }
      }
   }

   private static void broadcast(int remaining) {
      if (server == null) {
         return;
      }
      Payload payload = new Payload(remaining, total);
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
         } else if (remaining >= 0) {
            // players without the mod still see the numbers
            Component text = remaining == 0
               ? Component.literal("GO").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
               : Component.literal(String.valueOf(remaining)).withStyle(remaining <= 3 ? ChatFormatting.GOLD : ChatFormatting.WHITE, ChatFormatting.BOLD);
            player.connection.send(new ClientboundSetTitlesAnimationPacket(0, 22, 6));
            player.connection.send(new ClientboundSetTitleTextPacket(text));
         }
      }
   }

   // ---- config ----

   private static void load() {
      if (!Files.exists(CONFIG)) {
         save();
         return;
      }
      Properties p = new Properties();
      try (InputStream in = Files.newInputStream(CONFIG)) {
         p.load(in);
         enabled = Boolean.parseBoolean(p.getProperty("countdownUpgrade", "false"));
         seconds = Math.max(3, Math.min(60, Integer.parseInt(p.getProperty("countdownSeconds", "10").trim())));
      } catch (IOException | NumberFormatException e) {
         MinecraftSundayCore.LOGGER.error("Could not read {}, using defaults", CONFIG, e);
      }
   }

   private static boolean save() {
      Properties p = new Properties();
      p.setProperty("countdownUpgrade", String.valueOf(enabled));
      p.setProperty("countdownSeconds", String.valueOf(seconds));
      try {
         Files.createDirectories(CONFIG.getParent());
         try (OutputStream out = Files.newOutputStream(CONFIG)) {
            p.store(out, "Minecraft Sunday Core. countdownUpgrade: on-screen board + effects, event starts at zero. countdownSeconds: 3-60");
         }
         return true;
      } catch (IOException e) {
         MinecraftSundayCore.LOGGER.error("Could not write {}", CONFIG, e);
         return false;
      }
   }

   private static int show(CommandContext<CommandSourceStack> c) {
      c.getSource().sendSuccess(() -> Component.literal("[MS Core] Countdown upgrade " + (enabled ? "ON" : "OFF") + ", " + seconds + "s"), false);
      return 1;
   }

   private static int setEnabled(CommandContext<CommandSourceStack> c, boolean on) {
      enabled = on;
      if (!save()) {
         c.getSource().sendFailure(Component.literal("[MS Core] Countdown upgrade set for this session but the config file could not be saved"));
         return 0;
      }
      return show(c);
   }

   private static int setSeconds(CommandContext<CommandSourceStack> c, int value) {
      seconds = value;
      if (!save()) {
         c.getSource().sendFailure(Component.literal("[MS Core] Countdown length set for this session but the config file could not be saved"));
         return 0;
      }
      return show(c);
   }
}
