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

public final class DuoStore {
   private final Path file;

   public DuoStore(Path file) {
      this.file = file;
   }

   public DuoRegistry load(String currentRun) throws IOException {
      if (currentRun != null && !currentRun.isBlank()) {
         if (!Files.exists(this.file, new LinkOption[0])) {
            return new DuoRegistry(currentRun, Map.of());
         } else {
            Properties p = new Properties();
            InputStream input = Files.newInputStream(this.file);

            try {
               p.load(input);
            } catch (Throwable var11) {
               if (input != null) {
                  try {
                     input.close();
                  } catch (Throwable var10) {
                     var11.addSuppressed(var10);
                  }
               }

               throw var11;
            }

            if (input != null) {
               input.close();
            }

            String schema = p.getProperty("schema");
            if (!"1".equals(schema) && !"2".equals(schema) && !"3".equals(schema)) {
               throw new IOException("unsupported duo schema");
            } else {
               String savedRun = p.getProperty("runId");
               if (savedRun != null && !savedRun.isBlank()) {
                  if (!savedRun.equals(currentRun)) {
                     return new DuoRegistry(currentRun, Map.of());
                  } else {
                     Map<UUID, UUID> pairs = new HashMap();

                     try {
                        for(String key : p.stringPropertyNames()) {
                           if (key.startsWith("pair.")) {
                              UUID player = UUID.fromString(key.substring(5));
                              UUID partner = UUID.fromString(p.getProperty(key));
                              if (pairs.put(player, partner) != null) {
                                 throw new IllegalArgumentException("duplicate UUID");
                              }
                           }
                        }

                        DuoRegistry result = new DuoRegistry(currentRun, pairs);
                        if ("2".equals(schema) || "3".equals(schema)) {
                           String lock = p.getProperty("locked");
                           if (!"true".equals(lock) && !"false".equals(lock)) {
                              throw new IllegalArgumentException("invalid lock state");
                           }

                           result.loadLock(Boolean.parseBoolean(lock));
                           if ("3".equals(schema)) {
                              long seconds = Long.parseLong(p.getProperty("autoLockSeconds", "INVALID"));
                              result.loadAutoLock(seconds);
                           }
                        }

                        return result;
                     } catch (RuntimeException ex) {
                        throw new IOException("invalid saved duo data; refusing to overwrite", ex);
                     }
                  }
               } else {
                  throw new IOException("missing saved run ID");
               }
            }
         }
      } else {
         throw new IllegalArgumentException("run required");
      }
   }

   public void save(String runId, Map<UUID, UUID> pairs) throws IOException {
      this.save(runId, pairs, false);
   }

   public void save(String runId, Map<UUID, UUID> pairs, boolean locked) throws IOException {
      this.save(runId, pairs, locked, -1L);
   }

   public void save(String runId, Map<UUID, UUID> pairs, boolean locked, long autoLockSeconds) throws IOException {
      DuoRegistry.validatePairs(pairs);
      if (autoLockSeconds >= -1L && autoLockSeconds <= 86400L) {
         if (runId != null && !runId.isBlank()) {
            Files.createDirectories(this.file.toAbsolutePath().getParent());
            Properties p = new Properties();
            p.setProperty("schema", "3");
            p.setProperty("autoLockSeconds", Long.toString(autoLockSeconds));
            p.setProperty("locked", Boolean.toString(locked));
            p.setProperty("runId", runId);
            pairs.forEach((player, partner) -> p.setProperty("pair." + String.valueOf(player), partner.toString()));
            Path tmp = Files.createTempFile(this.file.toAbsolutePath().getParent(), "duos-", ".tmp");

            try {
               OutputStream output = Files.newOutputStream(tmp);

               try {
                  p.store(output, "Minecraft Sunday duos");
               } catch (Throwable var18) {
                  if (output != null) {
                     try {
                        output.close();
                     } catch (Throwable var16) {
                        var18.addSuppressed(var16);
                     }
                  }

                  throw var18;
               }

               if (output != null) {
                  output.close();
               }

               try {
                  Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
               } catch (AtomicMoveNotSupportedException var17) {
                  Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
               }
            } finally {
               Files.deleteIfExists(tmp);
            }

         } else {
            throw new IllegalArgumentException("run required");
         }
      } else {
         throw new IllegalArgumentException("invalid auto-lock seconds");
      }
   }
}
