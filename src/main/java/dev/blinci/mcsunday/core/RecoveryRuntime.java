package dev.blinci.mcsunday.core;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

final class RecoveryRuntime {
   private RecoveryRuntime() {
   }

   static RecoveryStore.Snapshot snapshot(MinecraftServer server, ServerPlayer target) throws IOException {
      Phase phase = CoreApi.state().phase();
      if (phase != Phase.LIVE && phase != Phase.COUNTDOWN) {
         server.getPlayerList().saveAll();
         RecoveryStore store = new RecoveryStore(server.getWorldPath(LevelResource.ROOT));
         RecoveryStore.Snapshot snap = store.capture(target.getUUID(), CoreApi.state().runId(), "manual_staff_checkpoint");
         MinecraftSundayCore.LOGGER.info("Staff recovery snapshot captured for {}: {}", target.getName().getString(), snap.id());
         return snap;
      } else {
         throw new IllegalStateException("Pause the run before snapshotting; avoid disk I/O during gameplay");
      }
   }

   static Optional<RecoveryStore.Snapshot> latest(MinecraftServer server, UUID playerId) throws IOException {
      return (new RecoveryStore(server.getWorldPath(LevelResource.ROOT))).latest(playerId);
   }
}
