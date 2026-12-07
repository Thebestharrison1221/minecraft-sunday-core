package dev.blinci.mcsunday.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class DuoRegistry {
   public static final int MAX_PLAYERS = 200;
   public static final int INVITE_SECONDS = 60;
   private final String runId;
   private final Map<UUID, UUID> partners;
   private final Map<UUID, Invite> pending;
   private boolean locked;
   private long autoLockSeconds = -1L;

   public DuoRegistry(String runId, Map<UUID, UUID> pairs) {
      if (runId != null && !runId.isBlank()) {
         this.runId = runId;
         this.partners = new HashMap((Map)Objects.requireNonNull(pairs));
         this.pending = new HashMap();
         this.locked = false;
         validatePairs(this.partners);
      } else {
         throw new IllegalArgumentException("run ID required");
      }
   }

   public String runId() {
      return this.runId;
   }

   public UUID partner(UUID player) {
      return (UUID)this.partners.get(player);
   }

   public boolean locked() {
      return this.locked;
   }

   public long autoLockSeconds() {
      return this.autoLockSeconds;
   }

   public void loadAutoLock(long seconds) {
      if (seconds >= -1L && seconds <= 86400L) {
         this.autoLockSeconds = seconds;
      } else {
         throw new IllegalArgumentException("invalid auto-lock seconds");
      }
   }

   public void commitAutoLock(long seconds) {
      this.loadAutoLock(seconds);
   }

   public boolean shouldAutoLock(long activeTicks) {
      return !this.locked && this.autoLockSeconds > 0L && activeTicks >= this.autoLockSeconds * 20L;
   }

   public int pendingCount(long now) {
      return (int)this.pending.values().stream().filter((i) -> now < i.expiresAt()).count();
   }

   public void loadLock(boolean value) {
      this.locked = value;
   }

   public void commitLock(boolean value) {
      this.locked = value;
      if (value) {
         this.pending.clear();
      }

   }

   public int pairCount() {
      return this.partners.size() / 2;
   }

   public Map<UUID, UUID> pairs() {
      return Map.copyOf(this.partners);
   }

   static void validatePairs(Map<UUID, UUID> pairs) {
      if (pairs.size() > 200) {
         throw new IllegalArgumentException("duo registry over capacity");
      } else {
         for(Map.Entry<UUID, UUID> entry : pairs.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || ((UUID)entry.getKey()).equals(entry.getValue()) || !((UUID)entry.getKey()).equals(pairs.get(entry.getValue()))) {
               throw new IllegalArgumentException("invalid or asymmetric saved duo");
            }
         }

      }
   }

   public void invite(UUID sender, UUID recipient, long now) {
      this.requireUnlocked();
      this.requireDistinctFree(sender, recipient);
      if (now >= 0L && now <= 9223372036854775747L) {
         Invite existing = (Invite)this.pending.get(recipient);
         if (existing != null && existing.expiresAt > now && !existing.sender.equals(sender)) {
            throw new IllegalStateException("recipient already has an active invite");
         } else {
            this.pending.put(recipient, new Invite(sender, now + 60L));
         }
      } else {
         throw new IllegalArgumentException("invalid clock");
      }
   }

   public UUID incoming(UUID recipient, long now) {
      Invite invite = (Invite)this.pending.get(recipient);
      return invite != null && now < invite.expiresAt ? invite.sender : null;
   }

   public Map<UUID, UUID> proposeAccept(UUID recipient, UUID sender, long now) {
      this.requireUnlocked();
      this.requireDistinctFree(sender, recipient);
      if (!sender.equals(this.incoming(recipient, now))) {
         throw new IllegalStateException("no active invitation from that player");
      } else if (this.partners.size() + 2 > 200) {
         throw new IllegalStateException("duo capacity reached");
      } else {
         Map<UUID, UUID> changed = new HashMap(this.partners);
         changed.put(sender, recipient);
         changed.put(recipient, sender);
         return Map.copyOf(changed);
      }
   }

   public Map<UUID, UUID> proposeUnpair(UUID player) {
      UUID partner = (UUID)this.partners.get(player);
      if (partner == null) {
         throw new IllegalStateException("not currently paired");
      } else {
         Map<UUID, UUID> changed = new HashMap(this.partners);
         changed.remove(player);
         changed.remove(partner);
         return Map.copyOf(changed);
      }
   }

   public void commit(Map<UUID, UUID> savedPairs) {
      validatePairs(savedPairs);
      this.partners.clear();
      this.partners.putAll(savedPairs);
      this.pending.entrySet().removeIf((e) -> this.partners.containsKey(e.getKey()) || this.partners.containsKey(((Invite)e.getValue()).sender));
   }

   public void decline(UUID recipient) {
      this.pending.remove(recipient);
   }

   private void requireUnlocked() {
      if (this.locked) {
         throw new IllegalStateException("duo pairing is locked by staff");
      }
   }

   private void requireDistinctFree(UUID a, UUID b) {
      if (a != null && b != null && !a.equals(b)) {
         if (this.partners.containsKey(a) || this.partners.containsKey(b)) {
            throw new IllegalStateException("one player already belongs to a duo");
         }
      } else {
         throw new IllegalArgumentException("select two different players");
      }
   }

   public static record Invite(UUID sender, long expiresAt) {
   }
}
