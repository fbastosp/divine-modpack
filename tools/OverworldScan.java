import java.io.*; import java.nio.file.*; import java.util.*; import java.util.stream.*; import java.util.zip.*;
/**
 * What a mod ties to the overworld: the classes of each jar (and of the jars inside it) that name Level.OVERWORLD, and
 * its data files that ask for that dimension. "asks": the class also asks which dimension it is in, so probably a
 * behaviour; "names": probably where it keeps saved data; both to be read, since this is only where to look. It does not
 * see settings, scripts, or code that goes by the kind of dimension. For the mod intake (D-093); 4 s for 173 jars.
 * Run: java tools/OverworldScan.java FOLDER_OF_JARS
 * Exit code 0 when it could read the folder.
 */
public class OverworldScan {
    static String one(Path jar) {
        StringBuilder out = new StringBuilder(); List<String> cmp = new ArrayList<>(), other = new ArrayList<>(), data = new ArrayList<>();
        try { read(new ZipInputStream(new BufferedInputStream(Files.newInputStream(jar))), cmp, other, data); } catch (Exception e) { return jar.getFileName() + " ERROR " + e; }
        if (cmp.isEmpty() && other.isEmpty() && data.isEmpty()) return null;
        out.append("## ").append(jar.getFileName());
        if (!cmp.isEmpty()) out.append("\n  asks: ").append(String.join(" ", new TreeSet<>(cmp)));
        if (!other.isEmpty()) out.append("\n  names: ").append(String.join(" ", new TreeSet<>(other)));
        if (!data.isEmpty()) out.append("\n  data(").append(data.size()).append("): ").append(data.stream().limit(6).collect(Collectors.joining(" ")));
        return out.toString();
    }
    static void read(ZipInputStream z, List<String> cmp, List<String> other, List<String> data) throws IOException {
        for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
            String n = e.getName();
            if (n.endsWith(".jar")) { read(new ZipInputStream(new ByteArrayInputStream(z.readAllBytes())), cmp, other, data); continue; }
            if (n.endsWith(".class")) {
                String s = new String(z.readAllBytes(), "ISO-8859-1");
                boolean field = s.contains("f_46428_") || s.contains("field_25179");
                boolean asks = s.contains("m_46472_") || s.contains("method_27983");
                if (field) (asks ? cmp : other).add(n.substring(n.lastIndexOf('/') + 1, n.length() - 6));
            } else if (n.startsWith("data/") && n.endsWith(".json") && !n.contains("/worldgen/") && !n.contains("/dimension")) {
                if (new String(z.readAllBytes(), "UTF-8").replaceAll("\\s", "").contains("\"dimension\":\"minecraft:overworld\"")) data.add(n);
            }
        }
    }
    public static void main(String[] a) throws Exception {
        List<Path> jars; try (Stream<Path> s = Files.list(Path.of(a[0]))) { jars = s.filter(p -> p.toString().endsWith(".jar")).sorted().toList(); }
        List<String> r = jars.parallelStream().map(OverworldScan::one).filter(Objects::nonNull).sorted().toList();
        System.out.println(jars.size() + " jars, " + r.size() + " name the overworld"); r.forEach(System.out::println);
    }
}
