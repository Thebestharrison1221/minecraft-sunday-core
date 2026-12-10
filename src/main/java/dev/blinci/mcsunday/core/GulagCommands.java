package dev.blinci.mcsunday.core;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class GulagCommands {
   private GulagCommands() {
   }

   static void register() {
      CommandRegistrationCallback.EVENT.register((CommandRegistrationCallback)(dispatcher, registryAccess, environment) -> dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("msgulag").requires(StaffLevels.VIEW)).then(Commands.literal("status").executes((c) -> action(c, GulagRuntime::overview)))).then(Commands.literal("close").requires(StaffLevels.ADMIN).executes((c) -> action(c, GulagRuntime::close)))).then(Commands.literal("spectate").requires(StaffLevels.RUN).then(Commands.argument("target", EntityArgument.player()).executes((c) -> action(c, () -> GulagRuntime.spectate(EntityArgument.getPlayer(c, "target"))))))).then(Commands.literal("inspect").then(Commands.argument("target", StringArgumentType.word()).executes((c) -> action(c, () -> GulagRuntime.inspect(StringArgumentType.getString(c, "target"))))))).then(((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("exits").then(Commands.literal("list").executes((c) -> action(c, GulagRuntime::exitsList)))).then(Commands.literal("add").requires(StaffLevels.RUN).executes((c) -> action(c, () -> GulagRuntime.exitsAdd(((CommandSourceStack)c.getSource()).getPlayerOrException()))))).then(Commands.literal("remove").requires(StaffLevels.RUN).then(Commands.argument("slot", IntegerArgumentType.integer(1, 10)).executes((c) -> action(c, () -> GulagRuntime.exitsRemove(IntegerArgumentType.getInteger(c, "slot")))))))).then(((LiteralArgumentBuilder)Commands.literal("arena").then(Commands.literal("info").then(Commands.argument("name", StringArgumentType.word()).executes((c) -> action(c, () -> GulagRuntime.arenaInfo(StringArgumentType.getString(c, "name"))))))).then(Commands.literal("set").requires(StaffLevels.RUN).then(((RequiredArgumentBuilder)((RequiredArgumentBuilder)Commands.argument("name", StringArgumentType.word()).then(Commands.literal("a").executes((c) -> point(c, "a")))).then(Commands.literal("b").executes((c) -> point(c, "b")))).then(Commands.literal("exit").executes((c) -> point(c, "exit"))))))).then(Commands.literal("queue").requires(StaffLevels.RUN).then(Commands.argument("target", EntityArgument.player()).executes((c) -> action(c, () -> {
               ServerPlayer player = EntityArgument.getPlayer(c, "target");
               GulagRuntime.queue(player);
               return "Queued " + player.getName().getString() + " for 15-second matchmaking (one attempt per run)";
            }))))).then(Commands.literal("begin").requires(StaffLevels.RUN).then(Commands.argument("arena", StringArgumentType.word()).then(Commands.argument("a", EntityArgument.player()).then(Commands.argument("b", EntityArgument.player()).executes((c) -> action(c, () -> {
               String arena = StringArgumentType.getString(c, "arena");
               UUID match = GulagRuntime.begin(arena, EntityArgument.getPlayer(c, "a"), EntityArgument.getPlayer(c, "b"));
               String var10000 = String.valueOf(match);
               return "Started NONLETHAL duel " + var10000 + " in " + arena + " (first to 3 hits)";
            }))))))).then(Commands.literal("resume").requires(StaffLevels.RUN).then(Commands.argument("match", StringArgumentType.word()).executes((c) -> action(c, () -> {
               UUID id = UUID.fromString(StringArgumentType.getString(c, "match"));
               GulagRuntime.resume(id);
               return "Resumed duel " + String.valueOf(id) + "; score preserved";
            }))))).then(Commands.literal("void").requires(StaffLevels.RUN).then(Commands.argument("match", StringArgumentType.word()).executes((c) -> action(c, () -> GulagRuntime.voidMatch(UUID.fromString(StringArgumentType.getString(c, "match")))))))).then(Commands.literal("return").requires(StaffLevels.RUN).then(Commands.argument("winner", EntityArgument.player()).executes((c) -> action(c, () -> GulagRuntime.returnWinner(EntityArgument.getPlayer(c, "winner"))))))));
   }

   private static int point(CommandContext<CommandSourceStack> c, String slot) {
      return action(c, () -> {
         String arena = StringArgumentType.getString(c, "name");
         GulagRuntime.setPoint(arena, slot, ((CommandSourceStack)c.getSource()).getPlayerOrException());
         return "Saved " + arena + " " + slot + " point. " + GulagRuntime.arenaInfo(arena);
      });
   }

   private static int action(CommandContext<CommandSourceStack> c, Work op) {
      try {
         String text = op.run();
         ((CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("[MS Gulag] " + text), false);
         if (((CommandSourceStack)c.getSource()).getPlayer() != null) {
            ((CommandSourceStack)c.getSource()).getPlayer().sendSystemMessage(Component.literal("[MS Gulag] " + text));
         }

         return 1;
      } catch (Exception e) {
         ((CommandSourceStack)c.getSource()).sendFailure(Component.literal("[MS Gulag] REJECTED: " + e.getMessage()));
         if (((CommandSourceStack)c.getSource()).getPlayer() != null) {
            ((CommandSourceStack)c.getSource()).getPlayer().sendSystemMessage(Component.literal("[MS Gulag] REJECTED: " + e.getMessage()));
         }

         return 0;
      }
   }

   @FunctionalInterface
   private interface Work {
      String run() throws Exception;
   }
}
