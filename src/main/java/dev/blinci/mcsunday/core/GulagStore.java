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

public final class GulagStore {
   private final Path file;

   public GulagStore(Path file) {
      this.file = file.toAbsolutePath();
   }

   public GulagLedger load(String runId) throws IOException {
      if (runId != null && !runId.isBlank()) {
         if (!Files.exists(this.file, new LinkOption[0])) {
            return GulagLedger.empty(runId);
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
               throw new IOException("unsupported Gulag schema");
            } else {
               String savedRun = props.getProperty("runId");
               if (savedRun != null && !savedRun.isBlank()) {
                  if (!savedRun.equals(runId)) {
                     return GulagLedger.empty(runId);
                  } else {
                     try {
                        Map<UUID, GulagLedger.Entry> entries = new HashMap();

                        for(String key : props.stringPropertyNames()) {
                           if (key.startsWith("entry.")) {
                              UUID id = UUID.fromString(key.substring(6));
                              String[] parts = props.getProperty(key).split(":", -1);
                              if (parts.length != 2) {
                                 throw new IllegalArgumentException("malformed Gulag entry");
                              }

                              GulagLedger.Entry entry = new GulagLedger.Entry(GulagLedger.Status.valueOf(parts[0]), Long.parseLong(parts[1]));
                              if (entries.put(id, entry) != null) {
                                 throw new IllegalArgumentException("duplicate player");
                              }
                           }
                        }

                        return new GulagLedger(runId, entries);
                     } catch (RuntimeException ex) {
                        throw new IOException("Corrupt Gulag state; refusing to reset attempts", ex);
                     }
                  }
               } else {
                  throw new IOException("invalid Gulag run ID");
               }
            }
         }
      } else {
         throw new IllegalArgumentException("missing run ID");
      }
   }

   public void save(GulagLedger ledger) throws IOException {
      Path parent = this.file.getParent();
      Files.createDirectories(parent);
      Properties props = new Properties();
      props.setProperty("schema", "1");
      props.setProperty("runId", ledger.runId());
      ledger.entries().forEach((id, entry) -> {
         String var10001 = "entry." + String.valueOf(id);
         String var10002 = entry.status().name();
         props.setProperty(var10001, var10002 + ":" + entry.updatedEpochSeconds());
      });
      Path temp = Files.createTempFile(parent, "gulag-", ".tmp");

      try {
         OutputStream out = Files.newOutputStream(temp);

         try {
            props.store(out, "Minecraft Sunday Gulag entitlements (no inventory data)");
         } catch (Throwable var15) {
            if (out != null) {
               try {
                  out.close();
               } catch (Throwable var13) {
                  var15.addSuppressed(var13);
               }
            }

            throw var15;
         }

         if (out != null) {
            out.close();
         }

         try {
            Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException var14) {
            Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING);
         }
      } finally {
         Files.deleteIfExists(temp);
      }

   }
}
