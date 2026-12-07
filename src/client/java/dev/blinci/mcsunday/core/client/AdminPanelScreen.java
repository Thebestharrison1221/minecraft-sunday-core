package dev.blinci.mcsunday.core.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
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

   // one font definition per GUI scale: TTF glyphs are only crisp when oversample equals the GUI scale
   private static final int MAX_SCALE = 6;
   private static final FontDescription[] REGS = fonts("regular");
   private static final FontDescription[] MEDS = fonts("medium");
   private static FontDescription REG = REGS[1];
   private static FontDescription MED = MEDS[1];

   private static FontDescription[] fonts(String weight) {
      FontDescription[] out = new FontDescription[MAX_SCALE];
      for (int i = 0; i < MAX_SCALE; i++) {
         out[i] = new FontDescription.Resource(Identifier.fromNamespaceAndPath("mcsunday_core", "panel_" + weight + "_" + (i + 1)));
      }
      return out;
   }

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
   private static final Field slot = new Field("slot", 40);
   private static final Field duoSeconds = new Field("seconds", 56);
   private static final Field cueId = new Field("cue id", 70);
   private static final Field cueSeconds = new Field("at sec", 48);
   private static final Field cueText = new Field("message, or duo_lock / duo_unlock", 210);

   private final List<Hit> hits = new ArrayList<>();
   private Field focused;
   private String armed;
   private long armedAt;
   private int mouseX;
   private int mouseY;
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
      int scale = Math.max(1, Math.min(MAX_SCALE, Minecraft.getInstance().getWindow().getGuiScale()));
      REG = REGS[scale - 1];
      MED = MEDS[scale - 1];
      hits.clear();
      mouseX = mx;
      mouseY = my;

      int w = Math.min(540, width - 20);
      int h = Math.min(320, height - 20);
      int x0 = (width - w) / 2;
      int y0 = (height - h) / 2;
      int logH = 70;
      int navW = 84;

      g.fill(x0, y0, x0 + w, y0 + h, BG);
      g.outline(x0, y0, w, h, EDGE);

      // header
      g.text(font, styled("SUNDAY CORE", MED), x0 + 10, y0 + 8, TEXT, false);
      g.text(font, styled("admin", REG), x0 + 10 + font.width(styled("SUNDAY CORE ", MED)), y0 + 8, FAINT, false);
      String ph = MinecraftSundayCoreClient.phase;
      Component phaseLabel = styled("phase ", REG);
      Component phaseValue = styled(ph, MED);
      int phx = x0 + w - 10 - font.width(phaseValue) - font.width(phaseLabel) - 40;
      g.text(font, phaseLabel, phx, y0 + 8, FAINT, false);
      g.text(font, phaseValue, phx + font.width(phaseLabel), y0 + 8, phaseColor(ph), false);
      g.text(font, styled("esc", REG), x0 + w - 10 - font.width(styled("esc", REG)), y0 + 8, FAINT, false);
      g.fill(x0, y0 + 22, x0 + w, y0 + 23, RULE);

      // navigation
      int ny = y0 + 30;
      for (Tab t : Tab.values()) {
         boolean sel = t == tab;
         int top = ny;
         if (sel) {
            g.fill(x0 + 1, top - 3, x0 + navW, top + 12, 0x0CFFFFFF);
            g.fill(x0 + 1, top - 3, x0 + 3, top + 12, ACCENT);
         }
         String name = t.name().charAt(0) + t.name().substring(1).toLowerCase();
         boolean hover = !sel && inside(x0, top - 3, x0 + navW, top + 12);
         g.text(font, styled(name, MED), x0 + 12, top + 1, sel ? TEXT : hover ? TEXT : MUTED, false);
         hits.add(new Hit(x0, top - 3, x0 + navW, top + 12, b -> {
            tab = t;
            focused = null;
            armed = null;
         }));
         ny += 17;
      }
      g.fill(x0 + navW, y0 + 23, x0 + navW + 1, y0 + h - logH, RULE);

      // content
      left = x0 + navW + 12;
      right = x0 + w - 12;
      cx = left;
      cy = y0 + 31;
      switch (tab) {
         case EVENT -> eventTab(g);
         case PLAYERS -> playersTab(g);
         case DUOS -> duosTab(g);
         case GULAG -> gulagTab(g);
         case DIRECTOR -> directorTab(g);
      }

      // output log
      int ly = y0 + h - logH;
      g.fill(x0, ly, x0 + w, ly + 1, RULE);
      g.text(font, styled("OUTPUT", MED), x0 + 10, ly + 6, FAINT, false);
      int lines = (logH - 20) / 10;
      List<String> recent = new ArrayList<>(MinecraftSundayCoreClient.LOG);
      int from = Math.max(0, recent.size() - lines);
      int yy = ly + 18;
      for (int i = from; i < recent.size(); i++) {
         String line = recent.get(i);
         boolean echo = line.startsWith("> ");
         boolean bad = line.contains("REJECTED") || line.contains("rejected") || line.contains("failed");
         int color = echo ? FAINT : bad ? DANGER : i == recent.size() - 1 ? TEXT : MUTED;
         g.text(font, styled(fit(line, w - 20), REG), x0 + 10, yy, color, false);
         yy += 10;
      }
   }

   // ---- tabs ----

   private void eventTab(GuiGraphicsExtractor g) {
      label(g, "LIFECYCLE");
      button(g, "Prepare", "mscore prepare", false, true);
      button(g, "Countdown", "mscore countdown", false, true);
      button(g, "Start", "mscore start", false, true);
      button(g, "Pause", "mscore pause", false, true);
      button(g, "Resume", "mscore resume", false, true);
      button(g, "Finish", "mscore finish", false, true);
      newline(6);
      button(g, "Reset event", "mscore reset confirm", true, true);
      newline(12);
      label(g, "INFO");
      button(g, "Status", "mscore status", false, true);
      button(g, "Integrations", "mscore integrations", false, true);
      button(g, "Diagnostics", "mscore diagnostics", false, true);
      button(g, "Privacy note", "mscore recovery privacy", false, true);
   }

   private void playersTab(GuiGraphicsExtractor g) {
      label(g, "PLAYER");
      players(g, false);
      newline(10);
      label(g, "ACTIONS");
      String a = targetA;
      button(g, "Summary", "mscore players summary", false, true);
      button(g, "Record", "mscore players get " + a, false, a != null);
      button(g, "Enroll", "mscore players enroll " + a, false, a != null);
      button(g, "Revive", "mscore players revive " + a + " confirm", true, a != null);
      button(g, "Release", "mscore players release " + a + " confirm", true, a != null);
      newline(12);
      label(g, "RECOVERY");
      button(g, "Take snapshot", "mscore recovery snapshot " + a, false, a != null);
      button(g, "Latest snapshot", "mscore recovery latest " + a, false, a != null);
   }

   private void duosTab(GuiGraphicsExtractor g) {
      label(g, "PAIRING");
      button(g, "Overview", "msduo overview", false, true);
      button(g, "Lock invites", "msduo lock", false, true);
      button(g, "Unlock invites", "msduo unlock", false, true);
      newline(12);
      label(g, "AUTO-LOCK");
      field(g, duoSeconds);
      String secs = duoSeconds.value();
      button(g, "Lock after " + (secs.isEmpty() ? "N" : secs) + "s live", "msduo autolock " + secs, false, secs.matches("\\d{1,5}"));
      button(g, "Auto-lock off", "msduo autolock off", false, true);
      newline(12);
      label(g, "PLAYER");
      players(g, false);
      newline(8);
      button(g, "Unpair", "msduo unpair " + targetA, true, targetA != null);
   }

   private void gulagTab(GuiGraphicsExtractor g) {
      label(g, "GULAG");
      button(g, "Status", "msgulag status", false, true);
      button(g, "Exits", "msgulag exits list", false, true);
      button(g, "Add exit here", "msgulag exits add", false, true);
      button(g, "Close gulag", "msgulag close", true, true);
      newline(12);
      label(g, "PLAYERS  click = A, right-click = B");
      players(g, true);
      newline(8);
      String a = targetA;
      button(g, "Queue A", "msgulag queue " + a, false, a != null);
      button(g, "Spectate A", "msgulag spectate " + a, false, a != null);
      button(g, "Inspect A", "msgulag inspect " + a, false, a != null);
      button(g, "A won, return", "msgulag return " + a, false, a != null);
      newline(12);
      label(g, "MATCH / ARENA");
      field(g, arena);
      field(g, match);
      field(g, slot);
      newline(6);
      String ar = arena.value();
      String id = match.value();
      boolean hasArena = ar.matches("[A-Za-z0-9_\\-]+");
      boolean hasMatch = id.matches("[A-Za-z0-9_\\-]+");
      button(g, "Begin A vs B", "msgulag begin " + ar + " " + a + " " + targetB, false, hasArena && a != null && targetB != null && !a.equals(targetB));
      button(g, "Resume match", "msgulag resume " + id, false, hasMatch);
      button(g, "Void match", "msgulag void " + id, true, hasMatch);
      newline(6);
      button(g, "Arena info", "msgulag arena info " + ar, false, hasArena);
      button(g, "Set A here", "msgulag arena set " + ar + " a", false, hasArena);
      button(g, "Set B here", "msgulag arena set " + ar + " b", false, hasArena);
      button(g, "Set exit here", "msgulag arena set " + ar + " exit", false, hasArena);
      button(g, "Remove exit " + (slot.value().isEmpty() ? "#" : slot.value()), "msgulag exits remove " + slot.value(), true, slot.value().matches("10|[1-9]"));
   }

   private void directorTab(GuiGraphicsExtractor g) {
      label(g, "TIMELINE");
      button(g, "Status", "msdirector status", false, true);
      button(g, "List cues", "msdirector list", false, true);
      newline(12);
      label(g, "NEW CUE");
      field(g, cueId);
      field(g, cueSeconds);
      field(g, cueText);
      newline(6);
      String id = cueId.value();
      String sec = cueSeconds.value();
      String txt = cueText.value();
      boolean ok = id.matches("[A-Za-z0-9_\\-]+") && sec.matches("\\d{1,5}");
      button(g, "Add message cue", "msdirector add " + id + " " + sec + " " + txt, false, ok && !txt.isEmpty());
      button(g, "Add action cue", "msdirector action add " + id + " " + sec + " " + txt, false, ok && txt.matches("duo_lock|duo_unlock"));
      newline(12);
      label(g, "CUE  uses the id above");
      boolean hasId = id.matches("[A-Za-z0-9_\\-]+");
      button(g, "Fire now", "msdirector fire " + id, false, hasId);
      button(g, "Skip", "msdirector skip " + id, false, hasId);
      button(g, "Remove", "msdirector remove " + id, true, hasId);
   }

   // ---- building blocks ----

   private void label(GuiGraphicsExtractor g, String s) {
      if (cx != left) {
         newline(0);
      }
      g.text(font, styled(s, MED), cx, cy, FAINT, false);
      cy += 13;
   }

   private void newline(int gap) {
      cx = left;
      cy += 16 + gap;
   }

   private void button(GuiGraphicsExtractor g, String label, String command, boolean danger, boolean enabled) {
      boolean isArmed = danger && label.equals(armed) && System.currentTimeMillis() - armedAt < 3000;
      String shown = isArmed ? "Confirm " + label.toLowerCase() : label;
      Component c = styled(shown, MED);
      int bw = font.width(c) + 14;
      if (cx + bw > right && cx != left) {
         newline(4);
      }
      int x1 = cx + bw;
      int y1 = cy + 14;
      boolean hover = enabled && inside(cx, cy, x1, y1);
      g.fill(cx, cy, x1, y1, isArmed ? 0x30E0646A : hover ? BTN_HOVER : BTN);
      if (isArmed) {
         g.outline(cx, cy, bw, 14, DANGER);
      }
      int color = !enabled ? FAINT : danger ? DANGER : TEXT;
      g.text(font, c, cx + 7, cy + 3, color, false);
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

   private void field(GuiGraphicsExtractor g, Field f) {
      if (cx + f.width > right && cx != left) {
         newline(4);
      }
      boolean focus = f == focused;
      g.fill(cx, cy, cx + f.width, cy + 14, focus ? 0x1CFFFFFF : 0x0DFFFFFF);
      g.fill(cx, cy + 13, cx + f.width, cy + 14, focus ? ACCENT : EDGE);
      String body = f.text.isEmpty() && !focus ? f.hint : f.text;
      String visible = fitTail(body, f.width - 10);
      g.text(font, styled(visible, REG), cx + 5, cy + 3, f.text.isEmpty() && !focus ? FAINT : TEXT, false);
      if (focus && System.currentTimeMillis() / 500L % 2L == 0L) {
         int caret = cx + 5 + font.width(styled(visible, REG));
         g.fill(caret, cy + 3, caret + 1, cy + 11, ACCENT);
      }
      int x = cx;
      hits.add(new Hit(x, cy, x + f.width, cy + 14, b -> focused = f));
      cx += f.width + 5;
   }

   private void players(GuiGraphicsExtractor g, boolean allowB) {
      List<String> names = onlineNames();
      if (names.isEmpty()) {
         g.text(font, styled("no players online", REG), cx, cy + 3, FAINT, false);
         cx = left;
         return;
      }
      for (String name : names) {
         boolean isA = name.equals(targetA);
         boolean isB = allowB && name.equals(targetB);
         String tag = isA ? "A  " : isB ? "B  " : "";
         Component c = styled(tag + name, MED);
         int bw = font.width(c) + 12;
         if (cx + bw > right && cx != left) {
            newline(2);
         }
         boolean hover = inside(cx, cy, cx + bw, cy + 14);
         g.fill(cx, cy, cx + bw, cy + 14, hover ? BTN_HOVER : BTN);
         if (isA || isB) {
            g.outline(cx, cy, bw, 14, isA ? ACCENT : MUTED);
         }
         g.text(font, c, cx + 6, cy + 3, isA ? ACCENT : isB ? TEXT : MUTED, false);
         hits.add(new Hit(cx, cy, cx + bw, cy + 14, b -> {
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
         switch (e.key()) {
            case GLFW.GLFW_KEY_BACKSPACE -> {
               if (!focused.text.isEmpty()) {
                  focused.text = focused.text.substring(0, focused.text.offsetByCodePoints(focused.text.length(), -1));
               }
            }
            case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_TAB -> focused = null;
            default -> {
            }
         }
         return true;
      }
      return super.keyPressed(e);
   }

   // ---- helpers ----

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

   private static Component styled(String s, FontDescription f) {
      return Component.literal(s).withStyle(st -> st.withFont(f));
   }

   private String fit(String s, int maxWidth) {
      if (font.width(styled(s, REG)) <= maxWidth) {
         return s;
      }
      while (!s.isEmpty() && font.width(styled(s + "...", REG)) > maxWidth) {
         s = s.substring(0, s.length() - 1);
      }
      return s + "...";
   }

   private String fitTail(String s, int maxWidth) {
      while (!s.isEmpty() && font.width(styled(s, REG)) > maxWidth) {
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
