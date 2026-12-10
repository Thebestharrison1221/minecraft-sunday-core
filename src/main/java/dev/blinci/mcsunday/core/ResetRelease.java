package dev.blinci.mcsunday.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;

// after a reset nobody is eliminated any more, but the gallery and finale left those players in adventure/spectator.
// everyone eliminated in the reset run goes back to survival at world spawn; offline players on their next join
final class ResetRelease {
   private static MinecraftServer server;
   private static Path file;
   private static final Set<UUID> pending = new HashSet<>();

   private ResetRelease() {
   }

   static void onStarted(MinecraftServer s) {
      server = s;
      file = s.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/release-on-join.txt");
      pending.clear();
      try {
         if (Files.exists(file)) {
            for (String line : Files.readAllLines(file)) {
               if (!line.isBlank()) {
                  pending.add(UUID.fromString(line.trim()));
               }
            }
         }
      } catch (IOException | IllegalArgumentException e) {
         MinecraftSundayCore.LOGGER.error("Could not read {}; players eliminated before the last reset may need /gamemode survival", file, e);
      }
   }

   static void onStopped() {
      server = null;
      file = null;
      pending.clear();
   }

   static void afterReset(Collection<UUID> eliminated) {
      if (server == null) {
         return;
      }
      for (UUID id : eliminated) {
         ServerPlayer online = server.getPlayerList().getPlayer(id);
         if (online != null) {
            release(online);
         } else {
            pending.add(id);
         }
      }
      save();
   }

   static int pendingCount() {
      return pending.size();
   }

   static void onJoin(ServerPlayer player) {
      if (pending.remove(player.getUUID())) {
         release(player);
         save();
      }
   }

   private static void release(ServerPlayer player) {
      GameType mode = player.gameMode.getGameModeForPlayer();
      // staff who switched themselves to creative or survival keep what they chose
      if (mode != GameType.ADVENTURE && mode != GameType.SPECTATOR) {
         return;
      }
      if (!player.isDeadOrDying()) {
         ServerLevel overworld = server.overworld();
         BlockPos spawn = overworld.getRespawnData().pos();
         player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
      }
      player.setGameMode(GameType.SURVIVAL);
      MinecraftSundayCore.LOGGER.info("Event reset: returned {} from the Gulag spectator area to survival", player.getName().getString());
   }

   private static void save() {
      try {
         Files.createDirectories(file.getParent());
         Files.write(file, pending.stream().map(UUID::toString).toList());
      } catch (IOException e) {
         MinecraftSundayCore.LOGGER.error("Could not save {}; offline eliminated players may need /gamemode survival after the reset", file, e);
      }
   }
}
