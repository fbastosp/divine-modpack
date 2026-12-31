import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Floating blocks in saved land: is a Nether as vanilla makes it? Reads region files (never writes), so it also judges a
 * game without any mod of ours, and a world somebody plays.
 *
 *   java tools/Floating.java seed <world folder>                 the world's seed
 *   java tools/Floating.java chunks <region dir>                 how many whole chunks, and where
 *   java tools/Floating.java count <region dir> [<region dir>]   pieces of up to 12 solid blocks hanging in the air (or in lava), each chunk
 *                                                                looked at away from its edges; with two folders, only in the chunks both have
 */
public class Floating {
    public static void main(String[] a) throws Exception {
        if (a[0].equals("seed")) { Map<?, ?> r = nbt(new GZIPInputStream(new FileInputStream(a[1] + "/level.dat"))); System.out.println(((Map<?, ?>) ((Map<?, ?>) r.get("Data")).get("WorldGenSettings")).get("seed")); return; }
        List<Map<Long, byte[]>> sets = new ArrayList<>();
        for (int i = 1; i < a.length; i++) sets.add(load(Path.of(a[i])));
        Set<Long> common = new TreeSet<>(sets.get(0).keySet());
        for (var s : sets) common.retainAll(s.keySet());
        if (a[0].equals("chunks")) { int x0 = 9999, x1 = -9999, z0 = 9999, z1 = -9999; for (long k : common) { int x = (int) k, z = (int) (k >> 32); x0 = Math.min(x0, x); x1 = Math.max(x1, x); z0 = Math.min(z0, z); z1 = Math.max(z1, z); } System.out.println(common.size() + " whole chunks, x " + x0 + ".." + x1 + ", z " + z0 + ".." + z1); return; }
        List<Map<Long, Integer>> per = new ArrayList<>();
        for (int i = 0; i < sets.size(); i++) {
            Map<String, Integer> kinds = new TreeMap<>(), biomes = new TreeMap<>(); int[] sizes = new int[13]; long solid = 0; Map<Long, Integer> mine = new HashMap<>();
            for (long k : common) { int before = Arrays.stream(sizes).sum(); solid += look(nbt(new ByteArrayInputStream(sets.get(i).get(k))), kinds, sizes); mine.put(k, Arrays.stream(sizes).sum() - before); }
            per.add(mine); int all = Arrays.stream(sizes).sum();
            System.out.printf(Locale.ROOT, "%s%n  %d chunks, %d solid blocks; floating pieces %d (%.2f a chunk), single blocks %d, 2 to 12 blocks %d%n  made of: %s%n", a[i + 1], common.size(), solid, all, all / (double) common.size(), sizes[1], all - sizes[1],
                    kinds.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(9).map(e -> e.getKey() + " " + e.getValue()).toList());
        }
        if (per.size() == 2) { int same = 0; for (long k : common) if (per.get(0).get(k).equals(per.get(1).get(k))) same++; System.out.println("chunks with the very same number: " + same + " of " + common.size()); }
    }

    /** Every whole chunk of a folder, unpacked, by x and z. */
    static Map<Long, byte[]> load(Path dir) throws IOException {
        Map<Long, byte[]> out = new HashMap<>();
        try (var files = Files.list(dir)) { for (Path f : files.filter(p -> p.toString().endsWith(".mca")).toList()) {
            byte[] d = Files.readAllBytes(f); if (d.length < 8192) continue;
            for (int i = 0; i < 1024; i++) {
                int at = ((d[i * 4] & 255) << 16 | (d[i * 4 + 1] & 255) << 8 | d[i * 4 + 2] & 255) * 4096; if (at == 0 || at + 5 > d.length) continue;
                int len = (d[at] & 255) << 24 | (d[at + 1] & 255) << 16 | (d[at + 2] & 255) << 8 | d[at + 3] & 255; if (d[at + 4] != 2 || at + 4 + len > d.length) continue;
                byte[] raw = new InflaterInputStream(new ByteArrayInputStream(d, at + 5, len - 1)).readAllBytes();
                Map<?, ?> c = nbt(new ByteArrayInputStream(raw));
                if (String.valueOf(c.get("Status")).endsWith("full")) out.put((long) (Integer) c.get("zPos") << 32 | (Integer) c.get("xPos") & 0xffffffffL, raw);
            } } }
        return out;
    }

    /** What nothing can stand on or hang from: air, liquids, fire, plants. */
    static final Map<String, Boolean> OPEN = new HashMap<>();
    static boolean open(String b) { return OPEN.computeIfAbsent(b, n -> n.matches(".*(air|lava|water|fire|vines.*|roots|fungus|sprouts|mushroom|portal|bramble|_vine)$")); }

    static long look(Map<?, ?> chunk, Map<String, Integer> kinds, int[] sizes) {
        String[] b = new String[256 * 128]; long solid = 0; // y 0 to 127, the Nether's own height
        for (Object o : (List<?>) chunk.get("sections")) {
            Map<?, ?> s = (Map<?, ?>) o; int sy = ((Number) s.get("Y")).intValue(); if (sy < 0 || sy > 7 || !(s.get("block_states") instanceof Map<?, ?> bs)) continue;
            List<?> palette = (List<?>) bs.get("palette"); long[] data = (long[]) bs.get("data"); int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1)), each = 64 / bits;
            for (int i = 0; i < 4096; i++) { int v = data == null ? 0 : (int) (data[i / each] >>> (i % each * bits) & (1L << bits) - 1); b[sy * 4096 + i] = (String) ((Map<?, ?>) palette.get(v)).get("Name"); }
        }
        boolean[] is = new boolean[b.length], seen = new boolean[b.length];
        for (int i = 0; i < b.length; i++) if (b[i] != null && !open(b[i])) { is[i] = true; solid++; }
        for (int i = 0; i < b.length; i++) {
            if (!is[i] || seen[i]) continue;
            ArrayDeque<Integer> todo = new ArrayDeque<>(List.of(i)); List<Integer> piece = new ArrayList<>(); seen[i] = true; boolean whole = true;
            while (!todo.isEmpty()) { int p = todo.poll(), x = p & 15, z = p >> 4 & 15, y = p >> 8; piece.add(p); if (x == 0 || x == 15 || z == 0 || z == 15 || y == 0 || y == 127) whole = false;
                if (x > 0) step(p - 1, is, seen, todo); if (x < 15) step(p + 1, is, seen, todo); if (z > 0) step(p - 16, is, seen, todo); if (z < 15) step(p + 16, is, seen, todo); if (y > 0) step(p - 256, is, seen, todo); if (y < 127) step(p + 256, is, seen, todo); }
            if (whole && piece.size() <= 12) { sizes[piece.size()]++; kinds.merge(b[i], 1, Integer::sum); }
        }
        return solid;
    }

    static void step(int p, boolean[] is, boolean[] seen, Deque<Integer> todo) { if (is[p] && !seen[p]) { seen[p] = true; todo.add(p); } }

    static Map<?, ?> nbt(InputStream in) throws IOException { DataInputStream d = new DataInputStream(new BufferedInputStream(in)); d.readByte(); d.readUTF(); return (Map<?, ?>) tag(d, 10); }

    static Object tag(DataInputStream d, int t) throws IOException {
        switch (t) {
            case 1: return d.readByte(); case 2: return d.readShort(); case 3: return d.readInt(); case 4: return d.readLong(); case 5: return d.readFloat(); case 6: return d.readDouble(); case 8: return d.readUTF();
            case 7: return d.readNBytes(d.readInt());
            case 9: { int k = d.readByte(), n = d.readInt(); List<Object> l = new ArrayList<>(); for (int i = 0; i < n; i++) l.add(tag(d, k)); return l; }
            case 10: { Map<String, Object> m = new HashMap<>(); for (int k; (k = d.readByte()) != 0; ) { String name = d.readUTF(); m.put(name, tag(d, k)); } return m; }
            case 11: { int[] v = new int[d.readInt()]; for (int i = 0; i < v.length; i++) v[i] = d.readInt(); return v; }
            case 12: { long[] v = new long[d.readInt()]; for (int i = 0; i < v.length; i++) v[i] = d.readLong(); return v; }
            default: throw new IOException("tag " + t);
        }
    }
}
