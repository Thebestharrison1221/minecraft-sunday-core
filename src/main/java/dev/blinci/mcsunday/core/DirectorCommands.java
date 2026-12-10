package dev.blinci.mcsunday.core;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

public final class DirectorCommands {
   private DirectorCommands() {
   }

   static void register() {
      CommandRegistrationCallback.EVENT.register((CommandRegistrationCallback)(dispatcher, access, environment) -> dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("msdirector").requires(StaffLevels.VIEW)).then(Commands.literal("status").executes((c) -> run(c, () -> {
               EventState state = CoreApi.state();
               DirectorTimeline t = DirectorRuntime.snapshot();
               String var10000 = String.valueOf(state.phase());
               return "phase=" + var10000 + " live=" + state.activeTicks() / 20L + "s | cues=" + t.cues().size() + " | run=" + t.runId();
            })))).then(Commands.literal("list").executes((c) -> run(c, () -> {
               List<DirectorTimeline.Cue> cues = DirectorRuntime.snapshot().cues();
               if (cues.isEmpty()) {
                  return "No cues. Use /msdirector add <id> <liveSeconds> <announcement>";
               } else {
                  new StringBuilder();
                  cues.stream().sorted(Comparator.comparingLong(DirectorTimeline.Cue::atSecond)).forEach((x) -> ((CommandSourceStack)c.getSource()).sendSuccess(() -> {
                        String var10000 = x.id();
                        return Component.literal("[Director] " + var10000 + " @" + x.atSecond() + "s | " + (x.fired() ? "FIRED" : (x.skipped() ? "SKIPPED" : "PENDING")) + " | " + (DirectorAction.isAction(x.message()) ? "ACTION " + DirectorAction.decode(x.message()).id() : x.message()));
                     }, false));
                  return "Listed " + cues.size() + " cue(s)";
               }
            })))).then(Commands.literal("add").requires(StaffLevels.RUN).then(Commands.argument("id", StringArgumentType.word()).then(Commands.argument("seconds", IntegerArgumentType.integer(0, 86400)).then(Commands.argument("message", StringArgumentType.greedyString()).executes((c) -> run(c, () -> {
               DirectorRuntime.add(StringArgumentType.getString(c, "id"), (long)IntegerArgumentType.getInteger(c, "seconds"), StringArgumentType.getString(c, "message"));
               return "Cue added";
            }))))))).then(Commands.literal("action").requires(StaffLevels.RUN).then(Commands.literal("add").requires(StaffLevels.RUN).then(Commands.argument("id", StringArgumentType.word()).then(Commands.argument("seconds", IntegerArgumentType.integer(0, 86400)).then(Commands.argument("action", StringArgumentType.word()).executes((c) -> run(c, () -> {
               DirectorRuntime.addAction(StringArgumentType.getString(c, "id"), (long)IntegerArgumentType.getInteger(c, "seconds"), StringArgumentType.getString(c, "action"));
               return "Action cue added";
            })))))))).then(Commands.literal("remove").requires(StaffLevels.RUN).then(Commands.argument("id", StringArgumentType.word()).executes((c) -> run(c, () -> {
               DirectorRuntime.remove(StringArgumentType.getString(c, "id"));
               return "Cue removed";
            }))))).then(Commands.literal("skip").requires(StaffLevels.RUN).then(Commands.argument("id", StringArgumentType.word()).executes((c) -> run(c, () -> {
               DirectorRuntime.skip(StringArgumentType.getString(c, "id"));
               return "Cue skipped";
            }))))).then(Commands.literal("fire").requires(StaffLevels.RUN).then(Commands.argument("id", StringArgumentType.word()).executes((c) -> run(c, () -> {
               DirectorRuntime.fire(StringArgumentType.getString(c, "id"));
               return "Cue fired";
            }))))));
   }

   private static int run(CommandContext<CommandSourceStack> c, Work w) {
      try {
         String result = w.go();
         ((CommandSourceStack)c.getSource()).sendSuccess(() -> Component.literal("[Director] " + result), false);
         return 1;
      } catch (Exception ex) {
         ((CommandSourceStack)c.getSource()).sendFailure(Component.literal("[Director] " + ex.getMessage()));
         return 0;
      }
   }

   interface Work {
      String go() throws Exception;
   }
}
