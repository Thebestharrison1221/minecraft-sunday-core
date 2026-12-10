package dev.blinci.mcsunday.core.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Admin panel drawn by hand (no vanilla widgets or textures). Every button runs an existing
 * /mscore, /msduo, /msgulag or /msdirector command, so the server keeps doing permission checks.
 */
public final class AdminPanelScreen extends Screen {
   private static final int BG = 0xD60A0C10;
   private static final int EDGE = 0x40FFFFFF;
   private static final int RULE = 0x22FFFFFF;
   private static final int TEXT = 0xFFF4F5F7;
   private static final int MUTED = 0xFFC2C7CE;
   private static final int FAINT = 0xFF8E959F;
   private static final int ACCENT = 0xFFF0B055;
   private static final int DANGER = 0xFFFF7A7F;
   private static final int BTN = 0x1CFFFFFF;
   private static final int BTN_HOVER = 0x36FFFFFF;
   private static final int BTN_H = 16;

   private enum Tab { EVENT, PLAYERS, DUOS, GULAG, DIRECTOR }

   private record Hit(int x0, int y0, int x1, int y1, IntConsumer onClick) {
      boolean contains(double x, double y) {
         return x >= x0 && x < x1 && y >= y0 && y < y1;
      }
   }

   private static final class Field {
      final String hint;
      final int width;
      String text = "";

      Field(String hint, int width) {
         this.hint = hint;
         this.width = width;
      }

      String value() {
         return text.trim();
      }
   }

   // remembered between openings so the panel reopens where you left it
   private static Tab tab = Tab.EVENT;
   private static String targetA;
   private static String targetB;
   private static final Field arena = new Field("arena", 74);
   private static final Field match = new Field("match id", 74);
   private static final Field slot = new Field("exit #", 46);
   private static final Field duoSeconds = new Field("seconds", 56);
   private static final Field cueId = new Field("cue id", 70);
   private static final Field cueSeconds = new Field("at sec", 48);
   private static final Field cueText = new Field("message to show", 190);
   private static final Field countdownLength = new Field("seconds", 56);

   private static final String ID = "[A-Za-z0-9_\\-]+";

   private final List<Hit> hits = new ArrayList<>();
   private Field focused;
   private String armed;
   private long armedAt;
   private int mouseX;
   private int mouseY;
   // text for the bar under the content: what the hovered thing does, or why it is greyed out
   private String hint;
   private String hintCmd;
   private boolean hintWarn;
   // layout cursor for the content area
   private int cx;
   private int cy;
   private int left;
   private int right;

   public AdminPanelScreen() {
      super(Component.literal("Sunday Core"));
   }

   @Override
   protected void init() {
      send("mscore status");
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float dt) {
      // light dim only: the world stays visible behind the panel (no vanilla blur)
      g.fill(0, 0, width, height, 0x38000000);
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {
      extractBackground(g, mx, my, dt);
      hits.clear();
      hint = null;
      hintCmd = null;
      hintWarn = false;
      mouseX = mx;
      mouseY = my;

      int w = Math.min(560, width - 16);
      int h = Math.min(350, height - 16);
      int x0 = (width - w) / 2;
      int y0 = (height - h) / 2;
      int logH = 72;
      int navW = 90;

      g.fill(x0, y0, x0 + w, y0 + h, BG);
      g.outline(x0, y0, w, h, EDGE);

      // header
      Component title = sc("Sunday Core");
      g.text(font, title, x0 + 10, y0 + 8, TEXT, false);
      g.text(font, sc("admin"), x0 + 10 + font.width(title) + 6, y0 + 8, FAINT, false);
      String ph = MinecraftSundayCoreClient.phase;
      Component close = sc("esc / right shift to close");
      int closeX = x0 + w - 10 - font.width(close);
      g.text(font, close, closeX, y0 + 8, FAINT, false);
      Component phaseValue = sc(ph);
      Component phaseLabel = sc("phase ");
      int phx = closeX - 18 - font.width(phaseValue) - font.width(phaseLabel);
      g.text(font, phaseLabel, phx, y0 + 8, FAINT, false);
      g.text(font, phaseValue, phx + font.width(phaseLabel), y0 + 8, phaseColor(ph), false);
      g.fill(x0, y0 + 23, x0 + w, y0 + 24, RULE);

      // navigation, with the number key that jumps to each tab
      int ny = y0 + 32;
      for (Tab t : Tab.values()) {
         boolean sel = t == tab;
         int top = ny;
         if (sel) {
            g.fill(x0 + 1, top - 4, x0 + navW, top + 13, 0x0CFFFFFF);
            g.fill(x0 + 1, top - 4, x0 + 3, top + 13, ACCENT);
         }
         String name = t.name().charAt(0) + t.name().substring(1).toLowerCase();
         boolean hover = inside(x0, top - 4, x0 + navW, top + 13);
         g.text(font, sc(String.valueOf(t.ordinal() + 1)), x0 + 10, top + 1, FAINT, false);
         g.text(font, sc(name), x0 + 22, top + 1, sel || hover ? TEXT : MUTED, false);
         if (hover && !sel) {
            hint = "Open the " + name.toLowerCase() + " tab (or press " + (t.ordinal() + 1) + ")";
         }
         hits.add(new Hit(x0, top - 4, x0 + navW, top + 13, b -> switchTab(t)));
         ny += 19;
      }
      g.fill(x0 + navW, y0 + 24, x0 + navW + 1, y0 + h - logH, RULE);

      // content
      left = x0 + navW + 12;
      right = x0 + w - 12;
      cx = left;
      cy = y0 + 32;
      switch (tab) {
         case EVENT -> eventTab(g);
         case PLAYERS -> playersTab(g);
         case DUOS -> duosTab(g);
         case GULAG -> gulagTab(g);
         case DIRECTOR -> directorTab(g);
      }

      // hint bar + output log share the bottom strip
      int ly = y0 + h - logH;
      g.fill(x0, ly, x0 + w, ly + 1, RULE);
      if (hint != null) {
         Component hc = sc(fit(hint, w - 20));
         g.text(font, hc, x0 + 10, ly + 6, hintWarn ? ACCENT : TEXT, false);
         if (hintCmd != null) {
            int hx = x0 + 10 + font.width(hc) + 10;
            String cmd = fit("/" + hintCmd, x0 + w - 10 - hx);
            g.text(font, sc(cmd), hx, ly + 6, FAINT, false);
         }
      } else {
         g.text(font, sc("output"), x0 + 10, ly + 6, FAINT, false);
         Component tip = sc("hover anything to see what it does");
         g.text(font, tip, x0 + w - 10 - font.width(tip), ly + 6, FAINT, false);
      }
      int lines = (logH - 22) / 10;
      List<String> recent = new ArrayList<>(MinecraftSundayCoreClient.LOG);
      int from = Math.max(0, recent.size() - lines);
      int yy = ly + 20;
      for (int i = from; i < recent.size(); i++) {
         String line = recent.get(i);
         boolean echo = line.startsWith("> ");
         boolean bad = MinecraftSundayCoreClient.isError(line);
         int color = echo ? FAINT : bad ? DANGER : i == recent.size() - 1 ? TEXT : MUTED;
         g.text(font, sc(fit(line, w - 20)), x0 + 10, yy, color, false);
         yy += 10;
      }
   }

   // ---- tabs ----

   private void eventTab(GuiGraphicsExtractor g) {
      String ph = MinecraftSundayCoreClient.phase;
      String next = switch (ph) {
         case "IDLE", "FINISHED" -> "Prepare";
         case "PREPARED" -> "Countdown";
         case "COUNTDOWN" -> "Start";
         case "PAUSED" -> "Resume";
         default -> null;
      };
      String guide = switch (ph) {
         case "IDLE" -> "Nothing running. Prepare the event to begin.";
         case "PREPARED" -> "Ready. Run the countdown, or start straight away.";
         case "COUNTDOWN" -> "Counting down. Press Start to go live.";
         case "LIVE" -> "The event is live. Pause or finish it here.";
         case "PAUSED" -> "Paused. Resume to carry on, or finish it.";
         case "FINISHED" -> "Finished. Prepare a new run, or reset to idle.";
         default -> "Phase unknown. Press Status to check.";
      };
      g.text(font, sc(guide), cx, cy, next == null ? MUTED : TEXT, false);
      cy += 16;

      label(g, "lifecycle");
      lifecycle(g, "Prepare", "mscore prepare", "Set up a new run of the event.", next, "IDLE", "FINISHED");
      lifecycle(g, "Countdown", "mscore countdown", "Begin the countdown before going live (or run it again after a restart).", next, "PREPARED", "COUNTDOWN");
      lifecycle(g, "Start", "mscore start", "Go live.", next, "PREPARED", "COUNTDOWN");
      lifecycle(g, "Pause", "mscore pause", "Freeze the live event.", next, "LIVE");
      lifecycle(g, "Resume", "mscore resume", "Carry on after a pause.", next, "PAUSED");
      lifecycle(g, "Finish", "mscore finish", "End the event.", next, "LIVE", "PAUSED");
      button(g, "Emergency pause", "mscore emergency", false, onlyFrom("LIVE", "COUNTDOWN", "PAUSED"),
         "Stop now: pauses the run or freezes the countdown, titles everyone and blocks all player damage until you resume.");
      newline(6);
      button(g, "Reset event", "mscore reset confirm", true, onlyFrom("IDLE", "PREPARED", "COUNTDOWN", "FINISHED"),
         "Throw the current run away and go back to idle.");
      newline(12);
      label(g, "info");
      button(g, "Status", "mscore status", false, null, "Refresh the phase and event details.");
      button(g, "Integrations", "mscore integrations", false, null, "Show which optional mods are connected.");
      button(g, "Diagnostics", "mscore diagnostics", false, null, "Run the built-in health checks.");
      button(g, "Privacy note", "mscore recovery privacy", false, null, "What player snapshots store.");
      button(g, "Save bug report", "mscore report", false, null, "Write state, mods, timings and the end of the server log to a file in the world folder. Add a note with /mscore report <what happened>.");
      newline(12);
      label(g, "after a restart or crash");
      button(g, "Recovery check", "mscore recovery check", false, null, "Check that the event, Gulag, director and duo files all loaded.");
      button(g, "Reload saved state", "mscore recovery reload confirm", true, onlyFrom("IDLE", "PREPARED", "COUNTDOWN", "PAUSED", "FINISHED"),
         "Re-read every saved event file without restarting the server, after fixing one that failed to load.");
      newline(12);
      label(g, "countdown upgrade");
      button(g, "Turn on", "mscore config countdownUpgrade on", false, null,
         "Countdown shows a big on-screen board and screen effects, and the event goes live by itself at zero.");
      button(g, "Turn off", "mscore config countdownUpgrade off", false, null, "Back to the plain countdown: staff press Start.");
      button(g, "Show setting", "mscore config", false, null, "Show whether the upgrade is on and how long it counts.");
      newline(4);
      field(g, countdownLength, "How many seconds the upgraded countdown lasts (3-60).");
      String len = countdownLength.value();
      button(g, "Set length", "mscore config countdownSeconds " + len, false,
         len.matches("\\d{1,2}") && Integer.parseInt(len) >= 3 && Integer.parseInt(len) <= 60 ? null : "Type 3 to 60 seconds first.",
         "Change how long the upgraded countdown lasts.");
   }

   private void lifecycle(GuiGraphicsExtractor g, String label, String cmd, String help, String next, String... from) {
      String why = onlyFrom(from);
      if (label.equals(next)) {
         // outline the recommended next step so it stands out
         Component c = sc(label);
         int bw = font.width(c) + 16;
         if (cx + bw > right && cx != left) {
            newline(4);
         }
         g.outline(cx - 1, cy - 1, bw + 2, BTN_H + 2, ACCENT);
         help = "Next step: " + help;
      }
      button(g, label, cmd, false, why, help);
   }

   private void playersTab(GuiGraphicsExtractor g) {
      label(g, "pick a player");
      players(g, false);
      newline(10);
      String a = targetA;
      label(g, a == null ? "actions" : "actions for " + a);
      button(g, "Summary", "mscore players summary", false, null, "Counts of every player in the event.");
      button(g, "Record", "mscore players get " + a, false, needA(), "Show this player's event record.");
      button(g, "Enroll", "mscore players enroll " + a, false, needA(), "Add this player to the event.");
      button(g, "Revive", "mscore players revive " + a + " confirm", true, needA(), "Bring this player back into the event.");
      button(g, "Release", "mscore players release " + a + " confirm", true, needA(), "Take this player out of the event.");
      newline(12);
      label(g, "recovery");
      button(g, "Take snapshot", "mscore recovery snapshot " + a, false, needA(), "Save a copy of this player's data.");
      button(g, "Latest snapshot", "mscore recovery latest " + a, false, needA(), "Show this player's most recent snapshot.");
   }

   private void duosTab(GuiGraphicsExtractor g) {
      label(g, "pairing");
      button(g, "Overview", "msduo overview", false, null, "List every duo and pending invite.");
      button(g, "Lock invites", "msduo lock", false, null, "Stop players sending or accepting duo invites.");
      button(g, "Unlock invites", "msduo unlock", false, null, "Let players pair up again.");
      newline(12);
      label(g, "auto-lock");
      field(g, duoSeconds, "Seconds after going live before invites lock.");
      String secs = duoSeconds.value();
      button(g, "Lock after " + (secs.isEmpty() ? "N" : secs) + "s live", "msduo autolock " + secs, false,
         secs.matches("\\d{1,5}") ? null : "Type a number of seconds first.", "Lock invites automatically once the event has been live this long.");
      button(g, "Auto-lock off", "msduo autolock off", false, null, "Turn the automatic lock off.");
      newline(12);
      label(g, "pick a player");
      players(g, false);
      newline(8);
      button(g, "Unpair", "msduo unpair " + targetA, true, needA(), "Split this player from their duo.");
   }

   private void gulagTab(GuiGraphicsExtractor g) {
      label(g, "gulag");
      button(g, "Status", "msgulag status", false, null, "Queue, current match and arena state.");
      button(g, "Exits", "msgulag exits list", false, null, "List the numbered exit points.");
      button(g, "Add exit here", "msgulag exits add", false, null, "Add an exit point where you are standing.");
      button(g, "Close gulag", "msgulag close", true, null, "Shut the gulag down.");
      newline(12);
      label(g, "players: left click = a, right click = b");
      players(g, true);
      newline(8);
      String a = targetA;
      button(g, "Queue A", "msgulag queue " + a, false, needA(), "Put player A in the gulag queue.");
      button(g, "Spectate A", "msgulag spectate " + a, false, needA(), "Watch player A.");
      button(g, "Inspect A", "msgulag inspect " + a, false, needA(), "Show player A's gulag state.");
      button(g, "A won, return", "msgulag return " + a, false, needA(), "Send player A back into the event as the winner.");
      newline(12);
      label(g, "match / arena");
      field(g, arena, "Arena name, used by Begin and the arena buttons.");
      field(g, match, "Match id, used by Resume and Void.");
      field(g, slot, "Exit number 1-10, used by Remove exit.");
      newline(6);
      String ar = arena.value();
      String id = match.value();
      String needArena = ar.matches(ID) ? null : "Type an arena name first.";
      String needMatch = id.matches(ID) ? null : "Type a match id first.";
      String needBegin = needArena != null ? needArena
         : a == null ? "Left click a player for A." : targetB == null ? "Right click a player for B."
         : a.equals(targetB) ? "A and B must be different players." : null;
      button(g, "Begin A vs B", "msgulag begin " + ar + " " + a + " " + targetB, false, needBegin, "Start a gulag fight in this arena.");
      button(g, "Resume match", "msgulag resume " + id, false, needMatch, "Carry on a stopped match.");
      button(g, "Void match", "msgulag void " + id, true, needMatch, "Cancel this match with no winner.");
      newline(6);
      button(g, "Arena info", "msgulag arena info " + ar, false, needArena, "Show this arena's points.");
      button(g, "Set A here", "msgulag arena set " + ar + " a", false, needArena, "Make where you stand fighter A's spawn.");
      button(g, "Set B here", "msgulag arena set " + ar + " b", false, needArena, "Make where you stand fighter B's spawn.");
      button(g, "Set exit here", "msgulag arena set " + ar + " exit", false, needArena, "Make where you stand this arena's exit.");
      String s = slot.value();
      button(g, "Remove exit " + (s.isEmpty() ? "#" : s), "msgulag exits remove " + s, true,
         s.matches("10|[1-9]") ? null : "Type an exit number 1-10 first.", "Delete this numbered exit point.");
   }

   private void directorTab(GuiGraphicsExtractor g) {
      label(g, "timeline");
      button(g, "Status", "msdirector status", false, null, "Show the timeline clock and next cue.");
      button(g, "List cues", "msdirector list", false, null, "List every cue.");
      newline(12);
      label(g, "new cue");
      field(g, cueId, "A short name for the cue, e.g. intro.");
      field(g, cueSeconds, "Seconds after going live when it fires.");
      field(g, cueText, "The message to show, or pick an action below.");
      newline(4);
      g.text(font, sc("actions:"), cx, cy + 5, FAINT, false);
      cx += font.width(sc("actions:")) + 6;
      chip(g, "duo_lock", "Fill in the lock-duo-invites action.");
      chip(g, "duo_unlock", "Fill in the unlock-duo-invites action.");
      newline(6);
      String id = cueId.value();
      String sec = cueSeconds.value();
      String txt = cueText.value();
      String needIdSec = !id.matches(ID) ? "Type a cue id first." : !sec.matches("\\d{1,5}") ? "Type the seconds first." : null;
      boolean isAction = txt.matches("duo_lock|duo_unlock");
      button(g, "Add message cue", "msdirector add " + id + " " + sec + " " + txt, false,
         needIdSec != null ? needIdSec : txt.isEmpty() ? "Type the message first." : isAction ? "That is an action: use Add action cue." : null,
         "Show this message at that time.");
      button(g, "Add action cue", "msdirector action add " + id + " " + sec + " " + txt, false,
         needIdSec != null ? needIdSec : isAction ? null : "Pick duo_lock or duo_unlock above.", "Run this action at that time.");
      newline(12);
      label(g, "existing cue (uses the id above)");
      String needId = id.matches(ID) ? null : "Type a cue id first.";
      button(g, "Fire now", "msdirector fire " + id, false, needId, "Run this cue immediately.");
      button(g, "Skip", "msdirector skip " + id, false, needId, "Mark this cue done without running it.");
      button(g, "Remove", "msdirector remove " + id, true, needId, "Delete this cue.");
   }

   // ---- building blocks ----

   private void label(GuiGraphicsExtractor g, String s) {
      if (cx != left) {
         newline(0);
      }
      g.text(font, sc(s), cx, cy, FAINT, false);
      cy += 13;
   }

   private void newline(int gap) {
      cx = left;
      cy += BTN_H + 3 + gap;
   }

   /** whyDisabled == null means the button is clickable; otherwise it is greyed out and the reason shows on hover. */
   private void button(GuiGraphicsExtractor g, String label, String command, boolean danger, String whyDisabled, String help) {
      boolean enabled = whyDisabled == null;
      boolean isArmed = danger && label.equals(armed) && System.currentTimeMillis() - armedAt < 3000;
      Component c = sc(isArmed ? "Click again to confirm" : label);
      int bw = font.width(c) + 16;
      if (cx + bw > right && cx != left) {
         newline(4);
      }
      int x1 = cx + bw;
      int y1 = cy + BTN_H;
      boolean over = inside(cx, cy, x1, y1);
      boolean hover = enabled && over;
      g.fill(cx, cy, x1, y1, isArmed ? 0x30E0646A : hover ? BTN_HOVER : enabled ? BTN : 0x0AFFFFFF);
      if (isArmed) {
         g.outline(cx, cy, bw, BTN_H, DANGER);
      }
      int color = !enabled ? FAINT : danger ? DANGER : TEXT;
      g.text(font, c, cx + 8, cy + 4, color, false);
      if (over) {
         if (!enabled) {
            hint = whyDisabled;
            hintWarn = true;
         } else {
            hint = danger ? help + (isArmed ? " Click again to do it." : " Needs two clicks.") : help;
            hintCmd = command;
         }
      }
      if (enabled) {
         hits.add(new Hit(cx, cy, x1, y1, b -> {
            if (danger && !isArmed) {
               armed = label;
               armedAt = System.currentTimeMillis();
               return;
            }
            armed = null;
            send(command);
         }));
      }
      cx = x1 + 5;
   }

   /** small text chip that fills the cue message field */
   private void chip(GuiGraphicsExtractor g, String value, String help) {
      Component c = Component.literal(value);
      int bw = font.width(c) + 10;
      boolean over = inside(cx, cy + 1, cx + bw, cy + BTN_H - 1);
      g.fill(cx, cy + 1, cx + bw, cy + BTN_H - 1, over ? BTN_HOVER : BTN);
      g.text(font, c, cx + 5, cy + 4, value.equals(cueText.value()) ? ACCENT : MUTED, false);
      if (over) {
         hint = help;
      }
      hits.add(new Hit(cx, cy, cx + bw, cy + BTN_H, b -> cueText.text = value));
      cx += bw + 4;
   }

   private void field(GuiGraphicsExtractor g, Field f, String help) {
      if (cx + f.width > right && cx != left) {
         newline(4);
      }
      boolean focus = f == focused;
      g.fill(cx, cy, cx + f.width, cy + BTN_H, focus ? 0x1CFFFFFF : 0x0DFFFFFF);
      g.fill(cx, cy + BTN_H - 1, cx + f.width, cy + BTN_H, focus ? ACCENT : EDGE);
      String body = f.text.isEmpty() && !focus ? f.hint : f.text;
      String visible = fitTail(body, f.width - 10);
      g.text(font, Component.literal(visible), cx + 5, cy + 4, f.text.isEmpty() && !focus ? FAINT : TEXT, false);
      if (focus && System.currentTimeMillis() / 500L % 2L == 0L) {
         int caret = cx + 5 + font.width(Component.literal(visible));
         g.fill(caret, cy + 3, caret + 1, cy + 13, ACCENT);
      }
      if (inside(cx, cy, cx + f.width, cy + BTN_H)) {
         hint = help + (focus ? "  Ctrl+V pastes, Ctrl+Backspace clears." : "  Click to type.");
      }
      int x = cx;
      hits.add(new Hit(x, cy, x + f.width, cy + BTN_H, b -> focused = f));
      cx += f.width + 5;
   }

   private void players(GuiGraphicsExtractor g, boolean allowB) {
      List<String> names = onlineNames();
      if (names.isEmpty()) {
         g.text(font, sc("no players online"), cx, cy + 4, FAINT, false);
         return;
      }
      for (String name : names) {
         boolean isA = name.equals(targetA);
         boolean isB = allowB && name.equals(targetB);
         String tag = isA ? "A  " : isB ? "B  " : "";
         Component c = Component.literal(tag + name);
         int bw = font.width(c) + 14;
         if (cx + bw > right && cx != left) {
            newline(2);
         }
         boolean hover = inside(cx, cy, cx + bw, cy + BTN_H);
         g.fill(cx, cy, cx + bw, cy + BTN_H, hover ? BTN_HOVER : BTN);
         if (isA || isB) {
            g.outline(cx, cy, bw, BTN_H, isA ? ACCENT : MUTED);
         }
         g.text(font, c, cx + 7, cy + 4, isA ? ACCENT : isB ? TEXT : MUTED, false);
         if (hover) {
            hint = allowB ? "Left click to make " + name + " player A, right click for player B. Click again to clear."
               : isA ? "Click again to clear the selection." : "Select " + name + " for the buttons below.";
         }
         hits.add(new Hit(cx, cy, cx + bw, cy + BTN_H, b -> {
            if (allowB && b == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
               targetB = name.equals(targetB) ? null : name;
            } else {
               targetA = name.equals(targetA) ? null : name;
            }
         }));
         cx += bw + 4;
      }
   }

   // ---- input ----

   @Override
   public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
      Field before = focused;
      focused = null;
      for (int i = hits.size() - 1; i >= 0; i--) {
         Hit h = hits.get(i);
         if (h.contains(e.x(), e.y())) {
            h.onClick().accept(e.button());
            return true;
         }
      }
      return before != null || super.mouseClicked(e, doubleClick);
   }

   @Override
   public boolean charTyped(CharacterEvent e) {
      if (focused != null && e.isAllowedChatCharacter() && focused.text.length() < 120) {
         focused.text += e.codepointAsString();
         return true;
      }
      return super.charTyped(e);
   }

   @Override
   public boolean keyPressed(KeyEvent e) {
      if (focused != null) {
         if (e.isPaste()) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]", " ");
            focused.text = (focused.text + clip).substring(0, Math.min(120, focused.text.length() + clip.length()));
            return true;
         }
         switch (e.key()) {
            case GLFW.GLFW_KEY_BACKSPACE -> {
               if (e.hasControlDown()) {
                  focused.text = "";
               } else if (!focused.text.isEmpty()) {
                  focused.text = focused.text.substring(0, focused.text.offsetByCodePoints(focused.text.length(), -1));
               }
            }
            case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_TAB -> focused = null;
            default -> {
            }
         }
         return true;
      }
      if (MinecraftSundayCoreClient.openPanel.matches(e)) {
         onClose();
         return true;
      }
      int n = e.key() - GLFW.GLFW_KEY_1;
      if (n >= 0 && n < Tab.values().length) {
         switchTab(Tab.values()[n]);
         return true;
      }
      return super.keyPressed(e);
   }

   // ---- helpers ----

   private void switchTab(Tab t) {
      tab = t;
      focused = null;
      armed = null;
   }

   private static String needA() {
      return targetA == null ? "Pick a player above first." : null;
   }

   /** null when the event is in one of these phases (or the phase is unknown), otherwise the reason the button is off */
   private static String onlyFrom(String... phases) {
      String ph = MinecraftSundayCoreClient.phase;
      if (ph.equals("?")) {
         return null;
      }
      for (String p : phases) {
         if (p.equals(ph)) {
            return null;
         }
      }
      return "Not while " + ph + ". Works from: " + String.join(", ", phases);
   }

   private void send(String command) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null) {
         return;
      }
      MinecraftSundayCoreClient.record("> /" + command);
      mc.player.connection.sendCommand(command);
   }

   private List<String> onlineNames() {
      Minecraft mc = Minecraft.getInstance();
      List<String> names = new ArrayList<>();
      if (mc.getConnection() != null) {
         for (PlayerInfo p : mc.getConnection().getOnlinePlayers()) {
            names.add(p.getProfile().name());
         }
      }
      names.sort(String.CASE_INSENSITIVE_ORDER);
      // drop selections for players who left
      if (targetA != null && !names.contains(targetA)) {
         targetA = null;
      }
      if (targetB != null && !names.contains(targetB)) {
         targetB = null;
      }
      return names;
   }

   private boolean inside(int x0, int y0, int x1, int y1) {
      return mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y1;
   }

   // a-z as the Unicode small capitals servers use, drawn in the vanilla font
   private static final String SMALL_CAPS =
      "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

   static Component sc(String s) {
      StringBuilder out = new StringBuilder(s.length());
      for (char ch : s.toLowerCase(Locale.ROOT).toCharArray()) {
         out.append(ch >= 'a' && ch <= 'z' ? SMALL_CAPS.charAt(ch - 'a') : ch);
      }
      return Component.literal(out.toString());
   }

   private String fit(String s, int maxWidth) {
      if (font.width(sc(s)) <= maxWidth) {
         return s;
      }
      while (!s.isEmpty() && font.width(sc(s + "...")) > maxWidth) {
         s = s.substring(0, s.length() - 1);
      }
      return s + "...";
   }

   private String fitTail(String s, int maxWidth) {
      while (!s.isEmpty() && font.width(s) > maxWidth) {
         s = s.substring(1);
      }
      return s;
   }

   private static int phaseColor(String phase) {
      return switch (phase) {
         case "LIVE" -> 0xFF7FC48A;
         case "COUNTDOWN", "PREPARED" -> ACCENT;
         case "PAUSED" -> 0xFF9DB4E0;
         case "FINISHED" -> MUTED;
         default -> TEXT;
      };
   }
}
