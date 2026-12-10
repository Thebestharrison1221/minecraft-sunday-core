package dev.blinci.mcsunday.core;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

final class DuoRuntime {
   static final double MAX_DISTANCE_SQUARED = (double)64.0F;
   private static DuoRegistry registry;
   private static DuoStore store;

   private DuoRuntime() {
   }

   static void onStarted(MinecraftServer server) {
      store = new DuoStore(server.getWorldPath(LevelResource.ROOT).resolve("data/minecraft_sunday/duos.properties"));
      registry = null;
   }

   static void onStopped() {
      registry = null;
      store = null;
   }

   static void onTick() {
      try {
         EventState state = CoreApi.state();
         if (state.phase() != Phase.LIVE || state.activeTicks() % 20L != 0L) {
            return;
         }

         DuoRegistry duos = current();
         if (duos.shouldAutoLock(state.activeTicks())) {
            store.save(duos.runId(), duos.pairs(), true, duos.autoLockSeconds());
            duos.commitLock(true);
            MinecraftSundayCore.LOGGER.info("Automatic duo lock at {} live seconds for run {}", state.activeTicks() / 20L, duos.runId());
         }
      } catch (IllegalStateException | IOException ex) {
         MinecraftSundayCore.LOGGER.error("Duo automatic lock could not be persisted", ex);
      }

   }

   static String health() {
      return store == null ? "not started" : "ok";
   }

   static boolean cancelFriendlyFire(UUID attacker, UUID victim) {
      try {
         EventState state = CoreApi.state();
         if (state.phase() != Phase.LIVE && state.phase() != Phase.PAUSED && state.phase() != Phase.PREPARED && state.phase() != Phase.COUNTDOWN) {
            return false;
         } else {
            DuoRegistry duos = current();
            if (duos.partner(attacker) != null && victim.equals(duos.partner(attacker))) {
               PlayerLedger ledger = CoreRuntime.requirePlayers();
               return DuoDamagePolicy.shouldCancel(state.runId(), state.phase(), attacker, victim, duos.pairs(), ledger.get(attacker), ledger.get(victim));
            } else {
               return false;
            }
         }
      } catch (IllegalStateException | IOException var5) {
         return false;
      }
   }

   static String configureAutoLock(long seconds) throws IOException {
      DuoRegistry duos = current();
      if (duos.autoLockSeconds() == seconds) {
         return "Auto-lock unchanged: " + describeAutoLock(seconds);
      } else {
         store.save(duos.runId(), duos.pairs(), duos.locked(), seconds);
         duos.commitAutoLock(seconds);
         return "Auto-lock configured: " + describeAutoLock(seconds) + " (counts LIVE time only).";
      }
   }

   private static String describeAutoLock(long seconds) {
      return seconds == -1L ? "disabled" : seconds + "s";
   }

   private static DuoRegistry current() throws IOException {
      if (store == null) {
         throw new IllegalStateException("duo service not ready");
      } else {
         EventState state = CoreApi.state();
         if (state.phase() != Phase.IDLE && state.phase() != Phase.FINISHED) {
            if (registry == null || !registry.runId().equals(state.runId())) {
               registry = store.load(state.runId());
            }

            return registry;
         } else {
            throw new IllegalStateException("duos available only in an active prepared run");
         }
      }
   }

   static String status(UUID player) throws IOException {
      UUID partner = current().partner(player);
      UUID incoming = current().incoming(player, Instant.now().getEpochSecond());
      if (partner != null) {
         String var10000 = String.valueOf(partner);
         return "Paired with " + var10000 + (current().locked() ? " [LOCKED]" : "");
      } else {
         return current().locked() ? "Pairing LOCKED. No duo." : (incoming == null ? "No duo. No pending invitation." : "Pending invitation from " + String.valueOf(incoming));
      }
   }

   private static void allowPairing() {
      Phase phase = CoreApi.state().phase();
      if (phase != Phase.PREPARED && phase != Phase.COUNTDOWN && phase != Phase.LIVE) {
         throw new IllegalStateException("pairing disabled in " + String.valueOf(phase));
      }
   }

   private static void requireEligible(ServerPlayer player) {
      EventState state = CoreApi.state();
      PlayerRecord record = CoreRuntime.requirePlayers().get(player.getUUID());
      if (record == null || !record.runId().equals(state.runId()) || record.participation() != Participation.ALIVE) {
         throw new IllegalStateException(player.getName().getString() + " must be enrolled and ALIVE");
      }
   }

   private static void requireNearby(ServerPlayer a, ServerPlayer b) {
      if (!a.level().dimension().equals(b.level().dimension()) || a.position().distanceToSqr(b.position()) > (double)64.0F) {
         throw new IllegalStateException("both players must be in the same dimension and within 8 blocks");
      }
   }

   static void invite(ServerPlayer sender, ServerPlayer recipient) throws IOException {
      allowPairing();
      requireEligible(sender);
      requireEligible(recipient);
      requireNearby(sender, recipient);
      current().invite(sender.getUUID(), recipient.getUUID(), Instant.now().getEpochSecond());
   }

   static void accept(ServerPlayer recipient, ServerPlayer sender) throws IOException {
      allowPairing();
      requireEligible(sender);
      requireEligible(recipient);
      requireNearby(sender, recipient);
      DuoRegistry duos = current();
      Map<UUID, UUID> changed = duos.proposeAccept(recipient.getUUID(), sender.getUUID(), Instant.now().getEpochSecond());
      store.save(duos.runId(), changed, duos.locked(), duos.autoLockSeconds());
      duos.commit(changed);
   }

   static String overview() throws IOException {
      DuoRegistry duos = current();
      String var10000 = duos.runId();
      return "run=" + var10000 + " | pairs=" + duos.pairCount() + " | lock=" + duos.locked() + " | autoLock=" + describeAutoLock(duos.autoLockSeconds()) + " | pending=" + duos.pendingCount(Instant.now().getEpochSecond());
   }

   static void setLocked(boolean value) throws IOException {
      DuoRegistry duos = current();
      if (duos.locked() != value) {
         store.save(duos.runId(), duos.pairs(), value, duos.autoLockSeconds());
         duos.commitLock(value);
      }
   }

   static void decline(ServerPlayer recipient) throws IOException {
      current().decline(recipient.getUUID());
   }

   static void unpair(UUID player) throws IOException {
      DuoRegistry duos = current();
      Map<UUID, UUID> changed = duos.proposeUnpair(player);
      store.save(duos.runId(), changed, duos.locked(), duos.autoLockSeconds());
      duos.commit(changed);
   }
}
