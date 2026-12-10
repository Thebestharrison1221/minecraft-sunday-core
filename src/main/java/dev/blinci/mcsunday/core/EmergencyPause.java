package dev.blinci.mcsunday.core;

import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// one button for "stop everything": pauses a live run or freezes the countdown, and nobody can be hurt until staff carry on
final class EmergencyPause {
   // shortcut: kept in memory only, a restart drops it (the run still comes back PAUSED). persist it if staff rely on it across crashes
   private static boolean active;
   private static MinecraftServer server;

   private EmergencyPause() {
   }

   static void register() {
      ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
      ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
         server = null;
         active = false;
      });
      // resume, countdown, start, finish or reset all end it
      CoreApi.onTransition(tx -> {
         if (active) {
            active = false;
            show("Event resumed", null, ChatFormatting.GREEN);
         }
      });
      CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
         Commands.literal("mscore").requires(StaffLevels.VIEW)
            .then(Commands.literal("emergency").requires(StaffLevels.RUN).executes(EmergencyPause::trigger))));
   }

   static boolean active() {
      return active;
   }

   private static int trigger(CommandContext<CommandSourceStack> c) {
      Phase phase;
      try {
         phase = CoreApi.state().phase();
         switch (phase) {
            case LIVE -> CoreRuntime.perform(EventEngine.Action.PAUSE);
            case COUNTDOWN -> CountdownShow.stop();
            case PAUSED -> {
            }
            default -> {
               c.getSource().sendFailure(Component.literal("[MS Core] Nothing to stop: the event is " + phase));
               return 0;
            }
         }
      } catch (Exception e) {
         c.getSource().sendFailure(Component.literal("[MS Core] Emergency pause failed: " + e.getMessage()));
         return 0;
      }
      active = true;
      show("Event paused", "Staff are sorting out a problem, hold tight", ChatFormatting.RED);
      String next = phase == Phase.COUNTDOWN ? "/mscore countdown or /mscore start" : "/mscore resume";
      MinecraftSundayCore.LOGGER.warn("Emergency pause by {} during {}", c.getSource().getTextName(), phase);
      c.getSource().sendSuccess(() -> Component.literal("[MS Core] Emergency pause on: players can't be hurt. " + next + " carries on."), true);
      return 1;
   }

   private static void show(String title, String subtitle, ChatFormatting colour) {
      if (server == null) {
         return;
      }
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         player.connection.send(new ClientboundClearTitlesPacket(true));
         player.connection.send(new ClientboundSetTitlesAnimationPacket(5, 60, 15));
         if (subtitle != null) {
            player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
         }
         player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title).withStyle(colour, ChatFormatting.BOLD)));
         if (subtitle != null) {
            player.sendSystemMessage(Component.literal("[MS Core] " + title + ". " + subtitle + ".").withStyle(colour));
         }
      }
   }
}
