package dev.blinci.mcsunday.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

public final class GulagSessionStore {
   private final Path path;

   public GulagSessionStore(Path path) {
      this.path = path.toAbsolutePath();
   }

   public GulagSession load(String runId) throws IOException {
      if (runId != null && !runId.isBlank()) {
         if (!Files.exists(this.path, new LinkOption[0])) {
            return GulagSession.empty(runId);
         } else {
            Properties p = new Properties();
            InputStream in = Files.newInputStream(this.path);

            try {
               p.load(in);
            } catch (Throwable var23) {
               if (in != null) {
                  try {
                     in.close();
                  } catch (Throwable var21) {
                     var23.addSuppressed(var21);
                  }
               }

               throw var23;
            }

            if (in != null) {
               in.close();
            }

            if (!"1".equals(p.getProperty("schema"))) {
               throw new IOException("unsupported combined Gulag schema");
            } else {
               String savedRun = p.getProperty("runId");
               if (savedRun != null && !savedRun.isBlank()) {
                  try {
                     String closedValue = p.getProperty("closed", "false");
                     if (!closedValue.equals("true") && !closedValue.equals("false")) {
                        throw new IllegalArgumentException("invalid Gulag closure flag");
                     } else {
                        boolean closed = Boolean.parseBoolean(closedValue);
                        Map<UUID, GulagLedger.Entry> attempts = new HashMap();
                        Map<UUID, GulagMatches.Match> matches = new HashMap();
                        Map<UUID, GulagSession.Score> scores = new HashMap();
                        Map<String, GulagSession.Arena> arenas = new HashMap();
                        Map<String, GulagSession.Position[]> positions = new HashMap();

                        for(String key : p.stringPropertyNames()) {
                           String value = p.getProperty(key);
                           if (key.startsWith("attempt.")) {
                              UUID id = UUID.fromString(key.substring(8));
                              String[] parts = value.split(":", -1);
                              requireSize(parts, 2);
                              attempts.put(id, new GulagLedger.Entry(GulagLedger.Status.valueOf(parts[0]), Long.parseLong(parts[1])));
                           } else if (key.startsWith("match.")) {
                              UUID id = UUID.fromString(key.substring(6));
                              String[] parts = value.split(":", -1);
                              requireSize(parts, 6);
                              GulagMatches.Match match = new GulagMatches.Match(id, UUID.fromString(parts[0]), UUID.fromString(parts[1]), parts[2], Long.parseLong(parts[3]), GulagMatches.Result.valueOf(parts[4]), Long.parseLong(parts[5]));
                              matches.put(id, match);
                           } else if (key.startsWith("score.")) {
                              UUID id = UUID.fromString(key.substring(6));
                              String[] parts = value.split(":", -1);
                              requireSize(parts, 4);
                              scores.put(id, new GulagSession.Score(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Long.parseLong(parts[2]), Long.parseLong(parts[3])));
                           } else if (key.startsWith("arena.")) {
                              String nameAndSlot = key.substring(6);
                              int dot = nameAndSlot.lastIndexOf(46);
                              if (dot < 1) {
                                 throw new IllegalArgumentException("malformed arena key");
                              }

                              String arena = GulagSession.requireName(nameAndSlot.substring(0, dot));
                              byte var10000;
                              switch (nameAndSlot.substring(dot + 1)) {
                                 case "a" -> var10000 = 0;
                                 case "b" -> var10000 = 1;
                                 case "exit" -> var10000 = 2;
                                 default -> throw new IllegalArgumentException("invalid arena slot");
                              }

                              int index = var10000;
                              String[] parts = value.split("\\|", -1);
                              requireSize(parts, 6);
                              GulagSession.Position pos = new GulagSession.Position(parts[0], Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Double.parseDouble(parts[3]), Float.parseFloat(parts[4]), Float.parseFloat(parts[5]));
                              ((GulagSession.Position[])positions.computeIfAbsent(arena, (ignored) -> new GulagSession.Position[3]))[index] = pos;
                           } else if (!key.equals("schema") && !key.equals("runId") && !key.equals("closed")) {
                              throw new IllegalArgumentException("unknown Gulag key: " + key);
                           }
                        }

                        positions.forEach((name, slots) -> arenas.put(name, new GulagSession.Arena(slots[0], slots[1], slots[2])));
                        GulagMatchCoordinator coordinator = new GulagMatchCoordinator(new GulagLedger(savedRun, attempts), new GulagMatches(savedRun, matches));
                        GulagSession loaded = new GulagSession(savedRun, coordinator, arenas, scores, closed);
                        return savedRun.equals(runId) ? loaded : loaded.forRun(runId);
                     }
                  } catch (RuntimeException ex) {
                     throw new IOException("Corrupt combined Gulag journal. Gameplay locked; DO NOT delete the file", ex);
                  }
               } else {
                  throw new IOException("invalid saved Gulag run");
               }
            }
         }
      } else {
         throw new IllegalArgumentException("missing run ID");
      }
   }

   public void save(GulagSession session) throws IOException {
      long start = System.nanoTime();
      try {
         write(session);
      } finally {
         Perf.add("save gulag journal", start);
      }
   }

   private void write(GulagSession session) throws IOException {
      Files.createDirectories(this.path.getParent());
      Properties p = new Properties();
      p.setProperty("schema", "1");
      p.setProperty("runId", session.runId());
      p.setProperty("closed", Boolean.toString(session.closed()));
      session.coordinator().attempts().entries().forEach((id, entry) -> {
         String var10001 = "attempt." + String.valueOf(id);
         String var10002 = String.valueOf(entry.status());
         p.setProperty(var10001, var10002 + ":" + entry.updatedEpochSeconds());
      });
      session.coordinator().matches().matches().forEach((id, m) -> {
         String var10001 = "match." + String.valueOf(id);
         String var10002 = String.valueOf(m.a());
         p.setProperty(var10001, var10002 + ":" + String.valueOf(m.b()) + ":" + m.arena() + ":" + m.startedAt() + ":" + String.valueOf(m.result()) + ":" + m.resolvedAt());
      });
      session.scores().forEach((id, score) -> {
         String var10001 = "score." + String.valueOf(id);
         int var10002 = score.aHits();
         p.setProperty(var10001, var10002 + ":" + score.bHits() + ":" + score.lastA() + ":" + score.lastB());
      });
      session.arenas().forEach((name, arena) -> {
         if (arena.a() != null) {
            p.setProperty("arena." + name + ".a", encode(arena.a()));
         }

         if (arena.b() != null) {
            p.setProperty("arena." + name + ".b", encode(arena.b()));
         }

         if (arena.exit() != null) {
            p.setProperty("arena." + name + ".exit", encode(arena.exit()));
         }

      });
      Path temp = Files.createTempFile(this.path.getParent(), "gulag-session-", ".tmp");

      try {
         OutputStream out = Files.newOutputStream(temp);

         try {
            p.store(out, "Minecraft Sunday Gulag: atomic attempts + matches + scores; no inventory contents");
         } catch (Throwable var14) {
            if (out != null) {
               try {
                  out.close();
               } catch (Throwable var12) {
                  var14.addSuppressed(var12);
               }
            }

            throw var14;
         }

         if (out != null) {
            out.close();
         }

         try {
            Files.move(temp, this.path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException ex) {
            throw new IOException("Gulag requires atomic file replacement; filesystem doesn't support it", ex);
         }
      } finally {
         Files.deleteIfExists(temp);
      }

   }

   private static String encode(GulagSession.Position p) {
      String var10000 = p.dimension();
      return var10000 + "|" + p.x() + "|" + p.y() + "|" + p.z() + "|" + p.yaw() + "|" + p.pitch();
   }

   private static void requireSize(String[] parts, int size) {
      if (parts.length != size) {
         throw new IllegalArgumentException("malformed Gulag entry");
      }
   }
}
