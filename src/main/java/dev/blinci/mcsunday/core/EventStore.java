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
import java.util.stream.Collectors;

public final class EventStore {
   private final Path file;

   public EventStore(Path file) {
      this.file = file;
   }

   public EventState load() throws IOException {
      return this.loadData().state();
   }

   public CoreData loadData() throws IOException {
      Path backup = this.backupPath();
      if (!Files.exists(this.file, new LinkOption[0])) {
         return Files.exists(backup, new LinkOption[0]) ? this.parse(backup) : CoreData.empty();
      } else {
         try {
            return this.parse(this.file);
         } catch (IOException primaryError) {
            if (!Files.exists(backup, new LinkOption[0])) {
               throw new IOException("Core state corrupt and no backup: " + String.valueOf(this.file), primaryError);
            } else {
               try {
                  CoreData recovered = this.parse(backup);
                  Files.move(this.file, this.file.resolveSibling(String.valueOf(this.file.getFileName()) + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
                  Files.copy(backup, this.file, StandardCopyOption.REPLACE_EXISTING);
                  return recovered;
               } catch (IOException backupError) {
                  throw new IOException("Core state and backup cannot be recovered", backupError);
               }
            }
         }
      }
   }

   private CoreData parse(Path source) throws IOException {
      Properties p = new Properties();
      InputStream input = Files.newInputStream(source);

      try {
         p.load(input);
      } catch (Throwable var15) {
         if (input != null) {
            try {
               input.close();
            } catch (Throwable var14) {
               var15.addSuppressed(var14);
            }
         }

         throw var15;
      }

      if (input != null) {
         input.close();
      }

      try {
         EventState event = new EventState(Integer.parseInt(required(p, "schema")), Phase.valueOf(required(p, "phase")), p.getProperty("runId", ""), Long.parseLong(required(p, "activeTicks")), Long.parseLong(required(p, "revision")));
         Map<UUID, PlayerRecord> records = new HashMap();
         String ids = p.getProperty("players.ids", "").trim();
         if (!ids.isEmpty()) {
            String[] uuids = ids.split(",", -1);
            if (uuids.length > 10000) {
               throw new IllegalArgumentException("Roster exceeds safety limit");
            }

            for(String raw : uuids) {
               UUID id = UUID.fromString(raw);
               String key = "player." + String.valueOf(id) + ".";
               PlayerRecord record = new PlayerRecord(id, required(p, key + "name"), required(p, key + "run"), Participation.valueOf(required(p, key + "state")), Long.parseLong(required(p, key + "joins")), Long.parseLong(required(p, key + "deaths")), Long.parseLong(required(p, key + "seen")));
               if (records.putIfAbsent(id, record) != null) {
                  throw new IllegalArgumentException("Duplicate UUID " + String.valueOf(id));
               }
            }
         }

         return new CoreData(event, new PlayerLedger(records));
      } catch (RuntimeException ex) {
         throw new IOException("Invalid state data: " + String.valueOf(source), ex);
      }
   }

   private static String required(Properties p, String key) {
      String value = p.getProperty(key);
      if (value == null) {
         throw new IllegalArgumentException("Missing key: " + key);
      } else {
         return value;
      }
   }

   public void save(EventState state) throws IOException {
      this.save(new CoreData(state, PlayerLedger.empty()));
   }

   public void save(CoreData data) throws IOException {
      long start = System.nanoTime();
      try {
         write(data);
      } finally {
         Perf.add("save core state", start);
      }
   }

   private void write(CoreData data) throws IOException {
      Files.createDirectories(this.file.getParent());
      Properties p = new Properties();
      EventState s = data.state();
      p.setProperty("schema", Integer.toString(s.schema()));
      p.setProperty("phase", s.phase().name());
      p.setProperty("runId", s.runId());
      p.setProperty("activeTicks", Long.toString(s.activeTicks()));
      p.setProperty("revision", Long.toString(s.revision()));
      p.setProperty("players.ids", (String)data.ledger().records().keySet().stream().map(UUID::toString).sorted().collect(Collectors.joining(",")));

      for(PlayerRecord r : data.ledger().records().values()) {
         String key = "player." + String.valueOf(r.uuid()) + ".";
         p.setProperty(key + "name", r.lastName());
         p.setProperty(key + "run", r.runId());
         p.setProperty(key + "state", r.participation().name());
         p.setProperty(key + "joins", Long.toString(r.joinCount()));
         p.setProperty(key + "deaths", Long.toString(r.deathCount()));
         p.setProperty(key + "seen", Long.toString(r.lastSeenEpochSeconds()));
      }

      Path tmp = Files.createTempFile(this.file.getParent(), "mcs-core-", ".tmp");

      try {
         OutputStream output = Files.newOutputStream(tmp);

         try {
            p.store(output, "Minecraft Sunday v0.2: event and roster");
         } catch (Throwable var15) {
            if (output != null) {
               try {
                  output.close();
               } catch (Throwable var13) {
                  var15.addSuppressed(var13);
               }
            }

            throw var15;
         }

         if (output != null) {
            output.close();
         }

         if (Files.exists(this.file, new LinkOption[0])) {
            Files.copy(this.file, this.backupPath(), StandardCopyOption.REPLACE_EXISTING);
         }

         try {
            Files.move(tmp, this.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (AtomicMoveNotSupportedException var14) {
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
         }
      } finally {
         Files.deleteIfExists(tmp);
      }

   }

   private Path backupPath() {
      return this.file.resolveSibling(String.valueOf(this.file.getFileName()) + ".bak");
   }
}
