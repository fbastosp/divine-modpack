import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Do two worlds hold the same biomes? Reads the biomes stored in the chunks of two dimension folders (each holding
 * region/), and compares, cell by cell (4 x 4 x 4 blocks), every chunk fully generated in both. Biomes are compared by
 * name, so two palettes in another order still match. Exit 0: every cell the same; 1: some differ; 2: nothing to compare
 * or a file couldn't be read.
 *
 * Usage: java tools/BiomeCompare.java <dimension folder A> <dimension folder B> [examples=5]
 *   (a dimension folder: the world folder itself for the overworld, world/DIM-1 for the Nether, world/dimensions/NS/ID for others)
 *
 * Made 2026-12-18 to prove that biome values switched off leave every biome as a world without our mods has it (D-066).
 * Pure ASCII on purpose: Java 17 reads single-file sources as Windows-1252.
 */
public class BiomeCompare {
    public static void main(String[] a) throws Exception {
        if (a.length < 2) { System.err.println("usage: java tools/BiomeCompare.java <dimension folder A> <dimension folder B> [examples]"); System.exit(2); }
        Path ra = Paths.get(a[0]).resolve("region"), rb = Paths.get(a[1]).resolve("region");
        int examples = a.length > 2 ? Integer.parseInt(a[2]) : 5;
        if (!Files.isDirectory(ra) || !Files.isDirectory(rb)) { System.err.println("no region folder in " + (Files.isDirectory(ra) ? rb : ra)); System.exit(2); }
        long chunks = 0, same = 0, cells = 0, diffCells = 0, onlyOne = 0;
        List<String> shown = new ArrayList<>();
        Map<String, Integer> pairs = new TreeMap<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(ra, "r.*.mca")) {
            for (Path fa : ds) {
                Path fb = rb.resolve(fa.getFileName().toString());
                if (!Files.exists(fb)) continue;
                String[] p = fa.getFileName().toString().split("\\.");
                int rx = Integer.parseInt(p[1]), rz = Integer.parseInt(p[2]);
                byte[] da = Files.readAllBytes(fa), db = Files.readAllBytes(fb);
                for (int i = 0; i < 1024; i++) {
                    Map<String, Object> ca = chunk(da, i, fa), cb = chunk(db, i, fb);
                    boolean fullA = ca != null && "minecraft:full".equals(ca.get("Status")), fullB = cb != null && "minecraft:full".equals(cb.get("Status"));
                    if (fullA != fullB) { if (fullA || fullB) onlyOne++; continue; }
                    if (!fullA) continue;
                    chunks++;
                    Map<Integer, String[]> ba = biomes(ca), bb = biomes(cb);
                    boolean equal = true;
                    for (Map.Entry<Integer, String[]> e : ba.entrySet()) {
                        String[] x = e.getValue(), y = bb.get(e.getKey());
                        for (int c = 0; c < 64; c++) {
                            cells++;
                            String yb = y == null ? "(none)" : y[c];
                            if (x[c].equals(yb)) continue;
                            diffCells++;
                            equal = false;
                            pairs.merge(x[c] + " -> " + yb, 1, Integer::sum);
                            if (shown.size() < examples) {
                                int cx = rx * 32 + (i & 31), cz = rz * 32 + (i >> 5);
                                shown.add("chunk " + cx + " " + cz + " (blocks " + (cx * 16 + (c & 3) * 4) + " " + (e.getKey() * 16 + (c >> 4) * 4) + " " + (cz * 16 + ((c >> 2) & 3) * 4) + "): " + x[c] + " / " + yb);
                            }
                        }
                    }
                    if (equal) same++;
                }
            }
        }
        System.out.println("chunks fully made in both: " + chunks + "; the same biomes in every cell: " + same + "; cells compared: " + cells + "; cells that differ: " + diffCells + "; chunks full in one world only: " + onlyOne);
        if (!pairs.isEmpty()) {
            System.out.println("most common differences (first world -> second):");
            pairs.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(10).forEach(e -> System.out.println("  " + e.getValue() + " cells: " + e.getKey()));
        }
        for (String s : shown) System.out.println("  e.g. " + s);
        System.exit(chunks == 0 ? 2 : diffCells == 0 ? 0 : 1);
    }

    /** One chunk of a region file, or null when it isn't stored there. */
    static Map<String, Object> chunk(byte[] f, int idx, Path where) throws IOException {
        int off = ((f[idx * 4] & 255) << 16) | ((f[idx * 4 + 1] & 255) << 8) | (f[idx * 4 + 2] & 255);
        if (off == 0) return null;
        int pos = off * 4096;
        if (pos + 5 > f.length) return null;
        int len = ((f[pos] & 255) << 24) | ((f[pos + 1] & 255) << 16) | ((f[pos + 2] & 255) << 8) | (f[pos + 3] & 255);
        int type = f[pos + 4];
        if ((type & 128) != 0) { System.err.println("note: a chunk stored outside its region file in " + where + " is left out"); return null; }
        InputStream in = new ByteArrayInputStream(f, pos + 5, len - 1);
        in = type == 2 ? new InflaterInputStream(in) : type == 1 ? new GZIPInputStream(in) : in;
        DataInputStream d = new DataInputStream(new BufferedInputStream(in));
        d.readByte();
        d.readUTF();
        return compound(d);
    }

    /** Each section's 64 biome cells by name (index: (y * 4 + z) * 4 + x), keyed by the section's Y. */
    @SuppressWarnings("unchecked")
    static Map<Integer, String[]> biomes(Map<String, Object> chunk) {
        Map<Integer, String[]> out = new TreeMap<>();
        Object secs = chunk.get("sections");
        if (!(secs instanceof List)) return out;
        for (Object so : (List<Object>) secs) {
            Map<String, Object> s = (Map<String, Object>) so;
            Object bo = s.get("biomes");
            if (!(bo instanceof Map)) continue;
            Map<String, Object> b = (Map<String, Object>) bo;
            List<Object> pal = (List<Object>) b.get("palette");
            long[] data = (long[]) b.get("data");
            String[] cells = new String[64];
            if (pal.size() == 1 || data == null) Arrays.fill(cells, (String) pal.get(0));
            else {
                int bits = Math.max(1, 32 - Integer.numberOfLeadingZeros(pal.size() - 1));
                int per = 64 / bits;
                for (int i = 0; i < 64; i++) {
                    long word = data[i / per];
                    int v = (int) ((word >>> ((i % per) * bits)) & ((1L << bits) - 1));
                    cells[i] = v < pal.size() ? (String) pal.get(v) : "(bad index " + v + ")";
                }
            }
            out.put(((Number) s.get("Y")).intValue(), cells);
        }
        return out;
    }

    static Object tag(DataInputStream d, int t) throws IOException {
        switch (t) {
            case 1: return d.readByte();
            case 2: return d.readShort();
            case 3: return d.readInt();
            case 4: return d.readLong();
            case 5: return d.readFloat();
            case 6: return d.readDouble();
            case 7: { byte[] b = new byte[d.readInt()]; d.readFully(b); return b; }
            case 8: return d.readUTF();
            case 9: { int et = d.readByte(); int n = d.readInt(); List<Object> l = new ArrayList<>(); for (int i = 0; i < n; i++) l.add(tag(d, et)); return l; }
            case 10: return compound(d);
            case 11: { int[] b = new int[d.readInt()]; for (int i = 0; i < b.length; i++) b[i] = d.readInt(); return b; }
            case 12: { long[] b = new long[d.readInt()]; for (int i = 0; i < b.length; i++) b[i] = d.readLong(); return b; }
            default: throw new IOException("tag " + t);
        }
    }

    static Map<String, Object> compound(DataInputStream d) throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        while (true) {
            int t = d.readByte();
            if (t == 0) return m;
            m.put(d.readUTF(), tag(d, t));
        }
    }
}
