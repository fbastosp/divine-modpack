/*
 * Pictures of two biome maps read by /divineworldgen biomes map (the .grid files), side by side: the first, the
 * second, and where they differ. Each mod has a colour family (vanilla is grey), each biome a shade of its mod's.
 * Under the maps: each mod's share of the points in both, and the biomes whose share moved most.
 *
 *   java tools/BiomeGridPng.java <first.grid> <second.grid> <out.png> [title] [--labels "first|second"] [--focus id,id,...]
 *
 * --labels: what the two maps are (default: before, the pack as it is; after, with the shares). --focus: biomes drawn
 * in bright colours of their own, every other biome dimmed, and listed first under the maps (to see a few biomes move).
 *
 * Pure ASCII (Java 17 reads single-file sources as Windows-1252).
 */
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import javax.imageio.ImageIO;

public class BiomeGridPng {
    static final class Grid {
        int side;
        String[] names;
        short[] cells;
    }

    static Grid read(String file) throws Exception {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(file)))) {
            Grid g = new Grid();
            g.side = in.readInt();
            g.names = new String[in.readInt()];
            for (int i = 0; i < g.names.length; i++) g.names[i] = in.readUTF();
            g.cells = new short[g.side * g.side];
            for (int i = 0; i < g.cells.length; i++) g.cells[i] = in.readShort();
            return g;
        }
    }

    static String mod(String biome) { return biome.contains(":") ? biome.substring(0, biome.indexOf(':')) : "?"; }

    static float unit(String s, int salt) {
        int h = s.hashCode() * 0x9E3779B1 + salt * 0x85EBCA6B;
        h ^= h >>> 15; h *= 0x2C1B3C6D; h ^= h >>> 12; h *= 0x297A2D39; h ^= h >>> 15;
        return (h >>> 8) / (float) (1 << 24);
    }

    static final Map<String, Float> HUES = new HashMap<>();

    /** Mods get hues spread apart in the order they are first met; vanilla none. */
    static float hue(String mod) {
        Float h = HUES.get(mod);
        if (h == null) { h = (0.02F + HUES.size() * 0.381966F) % 1F; HUES.put(mod, h); }
        return h;
    }

    static int colour(String biome) {
        String m = mod(biome);
        float shade = unit(biome, 7);
        if (m.equals("minecraft")) return Color.HSBtoRGB(0.3F, 0.06F, 0.38F + 0.5F * shade);
        return Color.HSBtoRGB((hue(m) + 0.035F * (unit(biome, 3) - 0.5F) + 1F) % 1F, 0.55F + 0.4F * unit(biome, 5), 0.6F + 0.4F * shade);
    }

    static int modColour(String m) { return m.equals("minecraft") ? Color.HSBtoRGB(0.3F, 0.06F, 0.65F) : Color.HSBtoRGB(hue(m), 0.8F, 0.9F); }

    /** Bright colours for the biomes in focus, in the order they are named. */
    static final int[] FOCUS = {0xFF40E0, 0xFF9800, 0x00E5FF, 0xFFEB3B, 0xFF1744, 0x76FF03, 0x2979FF, 0xFFFFFF};
    static final Map<String, Integer> FOCUSED = new java.util.LinkedHashMap<>();

    /** A biome's colour on the maps: its own bright one if it is in focus; dimmed when others are. */
    static int paint(String biome) {
        Integer f = FOCUSED.get(biome);
        if (f != null) return f;
        int c = colour(biome);
        if (FOCUSED.isEmpty()) return c;
        int r = (c >> 16) & 255, gr = (c >> 8) & 255, b = c & 255, grey = (r + gr + b) / 3;
        return (grey * 2 / 5 + 18) << 16 | (grey * 2 / 5 + 18) << 8 | (grey * 2 / 5 + 22);
    }

    public static void main(String[] args) throws Exception {
        List<String> a = new ArrayList<>();
        String[] labels = {"Before (the pack as it is)", "After (with the shares)"};
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--labels") && i + 1 < args.length) { String[] l = args[++i].split("\\|", 2); if (l.length == 2) labels = l; }
            else if (args[i].equals("--focus") && i + 1 < args.length) { for (String b : args[++i].split(",")) if (!b.isBlank()) FOCUSED.put(b.trim(), FOCUS[FOCUSED.size() % FOCUS.length]); }
            else a.add(args[i]);
        }
        if (a.size() < 3) { System.err.println("usage: java tools/BiomeGridPng.java <first.grid> <second.grid> <out.png> [title] [--labels \"first|second\"] [--focus id,id,...]"); System.exit(2); }
        Grid g1 = read(a.get(0)), g2 = read(a.get(1));
        if (g1.side != g2.side) { System.err.println("the two maps aren't the same size"); System.exit(2); }
        String title = a.size() > 3 ? a.get(3) : "";
        int side = g1.side, n = side * side;
        Map<String, int[]> mods = new TreeMap<>(), biomes = new TreeMap<>();
        for (int i = 0; i < n; i++) {
            String b1 = g1.names[g1.cells[i]], b2 = g2.names[g2.cells[i]];
            mods.computeIfAbsent(mod(b1), k -> new int[2])[0]++;
            mods.computeIfAbsent(mod(b2), k -> new int[2])[1]++;
            biomes.computeIfAbsent(b1, k -> new int[2])[0]++;
            biomes.computeIfAbsent(b2, k -> new int[2])[1]++;
        }
        List<String> modOrder = new ArrayList<>(mods.keySet());
        modOrder.sort((x, y) -> mods.get(y)[0] + mods.get(y)[1] - mods.get(x)[0] - mods.get(x)[1]);
        for (String m : modOrder) hue(m.equals("minecraft") ? "minecraft" : m);
        List<String> moved = new ArrayList<>(biomes.keySet());
        moved.sort((x, y) -> Math.abs(biomes.get(y)[1] - biomes.get(y)[0]) - Math.abs(biomes.get(x)[1] - biomes.get(x)[0]));
        List<String> focus = new ArrayList<>(FOCUSED.keySet());
        for (int i = focus.size() - 1; i >= 0; i--) { String f = focus.get(i); moved.remove(f); moved.add(0, f); biomes.computeIfAbsent(f, k -> new int[2]); } // the biomes in focus first
        int shown = Math.min(14, moved.size());

        int gap = 12, top = 46, line = 18;
        int rows = Math.max(modOrder.size(), shown) + 2;
        int w = 3 * side + 4 * gap, h = top + side + gap + rows * line + gap;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(24, 24, 28));
        g.fillRect(0, 0, w, h);
        int changed = 0;
        for (int i = 0; i < n; i++) {
            int x = i % side, y = i / side;
            String b1 = g1.names[g1.cells[i]], b2 = g2.names[g2.cells[i]];
            img.setRGB(gap + x, top + y, paint(b1));
            img.setRGB(2 * gap + side + x, top + y, paint(b2));
            boolean diff = !b1.equals(b2);
            if (diff) changed++;
            img.setRGB(3 * gap + 2 * side + x, top + y, diff ? (FOCUSED.isEmpty() || FOCUSED.containsKey(b2) ? paint(b2) : FOCUSED.containsKey(b1) ? 0x9E9E9E : 0x505058) : 0x303036);
        }
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        g.drawString(title, gap, 18);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        g.drawString(labels[0], gap, 38);
        g.drawString(labels[1], 2 * gap + side, 38);
        g.drawString(String.format("What changed: %.1f%% of the map (shown in its new colour)", 100.0 * changed / n), 3 * gap + 2 * side, 38);
        int y0 = top + side + gap + line;
        g.drawString("Each mod's share of the map, before and after:", gap, y0);
        g.drawString("Biomes that moved most, before and after:", 2 * gap + side, y0);
        for (int i = 0; i < modOrder.size(); i++) {
            String m = modOrder.get(i);
            int y = y0 + (i + 1) * line;
            g.setColor(new Color(modColour(m)));
            g.fillRect(gap, y - 11, 12, 12);
            g.setColor(Color.WHITE);
            g.drawString(String.format("%s: %.1f%% -> %.1f%%", m, 100.0 * mods.get(m)[0] / n, 100.0 * mods.get(m)[1] / n), gap + 18, y);
        }
        for (int i = 0; i < shown; i++) {
            String b = moved.get(i);
            int y = y0 + (i + 1) * line;
            g.setColor(new Color(FOCUSED.isEmpty() ? colour(b) : paint(b)));
            g.fillRect(2 * gap + side, y - 11, 12, 12);
            g.setColor(Color.WHITE);
            g.drawString(String.format("%s: %.1f%% -> %.1f%%", b, 100.0 * biomes.get(b)[0] / n, 100.0 * biomes.get(b)[1] / n), 2 * gap + side + 18, y);
        }
        g.dispose();
        File out = new File(a.get(2));
        if (out.getParentFile() != null) out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        System.out.println("wrote " + out + ": " + side + " x " + side + " points a map, " + String.format("%.1f", 100.0 * changed / n) + "% changed");
        for (String m : modOrder) System.out.println(String.format("  %s: %.1f%% -> %.1f%%", m, 100.0 * mods.get(m)[0] / n, 100.0 * mods.get(m)[1] / n));
        for (int i = 0; i < shown; i++) { String b = moved.get(i); System.out.println(String.format("  %s: %.2f%% -> %.2f%%", b, 100.0 * biomes.get(b)[0] / n, 100.0 * biomes.get(b)[1] / n)); }
    }
}
