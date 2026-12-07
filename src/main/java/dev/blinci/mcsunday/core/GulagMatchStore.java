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

public final class GulagMatchStore {
   private final Path file;

   public GulagMatchStore(Path file) {
      this.file = file.toAbsolutePath();
   }

   public GulagMatches load(String runId) throws IOException {
      if (!Files.exists(this.file, new LinkOption[0])) {
         return GulagMatches.empty(runId);
      } else {
         Properties props = new Properties();
         InputStream in = Files.newInputStream(this.file);

         try {
            props.load(in);
         } catch (Throwable var12) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var10) {
                  var12.addSuppressed(var10);
               }
            }

            throw var12;
         }

         if (in != null) {
            in.close();
         }

         if (!"1".equals(props.getProperty("schema"))) {
            throw new IOException("unsupported match schema");
         } else {
            String savedRun = props.getProperty("runId");
            if (savedRun != null && !savedRun.isBlank()) {
               if (!runId.equals(savedRun)) {
                  return GulagMatches.empty(runId);
               } else {
                  try {
                     Map<UUID, GulagMatches.Match> next = new HashMap();

                     for(String key : props.stringPropertyNames()) {
                        if (key.startsWith("match.")) {
                           UUID id = UUID.fromString(key.substring(6));
                           String[] p = props.getProperty(key).split(";", -1);
                           if (p.length != 6) {
                              throw new IllegalArgumentException("malformed match");
                           }

                           GulagMatches.Match match = new GulagMatches.Match(id, UUID.fromString(p[0]), UUID.fromString(p[1]), p[2], Long.parseLong(p[3]), GulagMatches.Result.valueOf(p[4]), Long.parseLong(p[5]));
                           next.put(id, match);
                        }
                     }

                     return new GulagMatches(runId, next);
                  } catch (RuntimeException ex) {
                     throw new IOException("corrupt Gulag match state", ex);
                  }
               }
            } else {
               throw new IOException("invalid saved run ID");
            }
         }
      }
   }

   public void save(GulagMatches journal) throws IOException {
      Files.createDirectories(this.file.getParent());
      Properties props = new Properties();
      props.setProperty("schema", "1");
      props.setProperty("runId", journal.runId());
      journal.matches().forEach((id, m) -> {
         String var10001 = "match." + String.valueOf(id);
         String var10002 = String.valueOf(m.a());
         props.setProperty(var10001, var10002 + ";" + String.valueOf(m.b()) + ";" + m.arena() + ";" + m.startedAt() + ";" + String.valueOf(m.result()) + ";" + m.resolvedAt());
      });
      Path tmp = Files.createTempFile(this.file.getParent(), "matches-", ".tmp");

      try {
         OutputStream out = Files.newOutputStream(tmp);

         try {
            props.store(out, "Minecraft Sunday local Gulag matches");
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
            Files.move(tmp, this.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (AtomicMoveNotSupportedException var13) {
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
         }
      } finally {
         Files.deleteIfExists(tmp);
      }

   }
}
