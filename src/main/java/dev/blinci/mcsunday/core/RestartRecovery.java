package dev.blinci.mcsunday.core;

import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

// getting the event back after a restart or a failed load without restarting the server again
final class RestartRecovery {
   private RestartRecovery() {
   }

   static void register() {
      CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
         Commands.literal("mscore").requires(StaffLevels.VIEW)
            .then(Commands.literal("recovery")
               .then(Commands.literal("check").executes(c -> reply(c, check(), true)))
               .then(Commands.literal("reload").requires(StaffLevels.ADMIN)
                  .then(Commands.literal("confirm").executes(RestartRecovery::reload))))));
      ServerPlayerEvents.JOIN.register(RestartRecovery::onJoin);
   }

   static String check() {
      String core;
      try {
         EventState s = CoreApi.state();
         core = s.phase() + " run=" + (s.runId().isBlank() ? "none" : s.runId().substring(0, 8));
      } catch (RuntimeException e) {
         core = "NOT LOADED (" + e.getMessage() + ")";
      }
      String notice = CoreRuntime.startupNotice();
      return "core=" + core + " | gulag=" + GulagRuntime.health() + " | director=" + DirectorRuntime.health() + " | duos=" + DuoRuntime.health()
         + " | waitingForReleaseAfterReset=" + ResetRelease.pendingCount() + (EmergencyPause.active() ? " | EMERGENCY PAUSE ON" : "") + (notice == null ? "" : " | " + notice);
   }

   private static int reload(CommandContext<CommandSourceStack> c) {
      try {
         if (CoreApi.state().phase() == Phase.LIVE) {
            return reply(c, "Pause the event first (/mscore pause); reloading reads the saved files and the live timer is only saved every 5s", false);
         }
      } catch (RuntimeException notLoaded) {
         // core didn't load, which is the main reason to be here
      }
      reloadAll(c.getSource().getServer());
      return reply(c, "Reloaded saved event files. " + check(), true);
   }

   // the same steps a server start runs, in the same order
   static void reloadAll(MinecraftServer server) {
      MinecraftSundayCore.LOGGER.warn("Staff reload of saved event state");
      GulagRuntime.onStopped();
      DirectorRuntime.onStopped();
      DuoRuntime.onStopped();
      ResetRelease.onStopped();
      CoreRuntime.onServerStopped();
      CoreRuntime.onServerStarted(server);
      DuoRuntime.onStarted(server);
      GulagRuntime.onStarted(server);
      DirectorRuntime.onStarted(server);
      ResetRelease.onStarted(server);
   }

   private static void onJoin(ServerPlayer player) {
      String notice = CoreRuntime.startupNotice();
      if (notice == null) {
         return;
      }
      if (player.permissions().hasPermission(Permissions.COMMANDS_MODERATOR)) {
         player.sendSystemMessage(Component.literal("[MS Core] " + notice).withStyle(ChatFormatting.GOLD));
      } else if (CoreApi.state().phase() == Phase.PAUSED) {
         player.sendSystemMessage(Component.literal("[MS Core] The event is paused after a server restart. Staff will resume it shortly.").withStyle(ChatFormatting.GOLD));
      }
   }

   private static int reply(CommandContext<CommandSourceStack> c, String msg, boolean ok) {
      if (ok) {
         c.getSource().sendSuccess(() -> Component.literal("[MS Core] " + msg), false);
         return 1;
      }
      c.getSource().sendFailure(Component.literal("[MS Core] " + msg));
      return 0;
   }
}
