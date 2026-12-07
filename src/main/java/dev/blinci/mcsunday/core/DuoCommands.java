package dev.blinci.mcsunday.core;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

final class DuoCommands {
   private DuoCommands() {
   }

   static void register() {
      CommandRegistrationCallback.EVENT.register((CommandRegistrationCallback)(dispatcher, registryAccess, environment) -> dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("msduo").then(Commands.literal("status").executes(DuoCommands::status))).then(((LiteralArgumentBuilder)Commands.literal("overview").requires((s) -> s.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))).executes(DuoCommands::overview))).then(((LiteralArgumentBuilder)Commands.literal("lock").requires((s) -> s.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))).executes((c) -> setLocked(c, true)))).then(((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("autolock").requires((s) -> s.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))).then(Commands.literal("off").executes((c) -> setAutoLock(c, -1L)))).then(Commands.argument("seconds", IntegerArgumentType.integer(1, 86400)).executes((c) -> setAutoLock(c, (long)IntegerArgumentType.getInteger(c, "seconds")))))).then(((LiteralArgumentBuilder)Commands.literal("unlock").requires((s) -> s.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))).executes((c) -> setLocked(c, false)))).then(Commands.literal("invite").then(Commands.argument("player", EntityArgument.player()).executes(DuoCommands::invite)))).then(Commands.literal("accept").then(Commands.argument("player", EntityArgument.player()).executes(DuoCommands::accept)))).then(Commands.literal("decline").executes(DuoCommands::decline))).then(((LiteralArgumentBuilder)Commands.literal("unpair").requires((s) -> s.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))).then(Commands.argument("player", EntityArgument.player()).executes(DuoCommands::unpair)))));
   }

   private static int overview(CommandContext<CommandSourceStack> c) {
      try {
         return ok(c, DuoRuntime.overview());
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int setLocked(CommandContext<CommandSourceStack> c, boolean locked) {
      try {
         DuoRuntime.setLocked(locked);
         return ok(c, "Duo invitations " + (locked ? "LOCKED" : "UNLOCKED") + ".");
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int setAutoLock(CommandContext<CommandSourceStack> c, long seconds) {
      try {
         return ok(c, DuoRuntime.configureAutoLock(seconds));
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int status(CommandContext<CommandSourceStack> c) {
      try {
         return ok(c, DuoRuntime.status(((CommandSourceStack)c.getSource()).getPlayerOrException().getUUID()));
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int invite(CommandContext<CommandSourceStack> c) {
      try {
         ServerPlayer sender = ((CommandSourceStack)c.getSource()).getPlayerOrException();
         ServerPlayer target = EntityArgument.getPlayer(c, "player");
         DuoRuntime.invite(sender, target);
         String var10001 = sender.getName().getString();
         target.sendSystemMessage(Component.literal("[MS Duo] " + var10001 + " invited you. Stand within 8 blocks and type /msduo accept " + sender.getName().getString() + " within 60 seconds."));
         return ok(c, "Invitation sent to " + target.getName().getString() + " (60 seconds).");
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int accept(CommandContext<CommandSourceStack> c) {
      try {
         ServerPlayer recipient = ((CommandSourceStack)c.getSource()).getPlayerOrException();
         ServerPlayer sender = EntityArgument.getPlayer(c, "player");
         DuoRuntime.accept(recipient, sender);
         sender.sendSystemMessage(Component.literal("[MS Duo] " + recipient.getName().getString() + " accepted. Your duo is confirmed."));
         return ok(c, "Confirmed duo with " + sender.getName().getString() + ".");
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int decline(CommandContext<CommandSourceStack> c) {
      try {
         DuoRuntime.decline(((CommandSourceStack)c.getSource()).getPlayerOrException());
         return ok(c, "Pending invitation cleared.");
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int unpair(CommandContext<CommandSourceStack> c) {
      try {
         ServerPlayer player = EntityArgument.getPlayer(c, "player");
         DuoRuntime.unpair(player.getUUID());
         return ok(c, "Duo containing " + player.getName().getString() + " unpaired (staff override).");
      } catch (Exception e) {
         return fail(c, e.getMessage());
      }
   }

   private static int ok(CommandContext<CommandSourceStack> c, String msg) {
      ((CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("[MS Duo] " + msg), false);
      return 1;
   }

   private static int fail(CommandContext<CommandSourceStack> c, String msg) {
      ((CommandSourceStack)c.getSource()).sendFailure(Component.literal("[MS Duo] " + msg));
      return 0;
   }
}
