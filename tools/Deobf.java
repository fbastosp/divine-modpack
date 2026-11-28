// Deobf.java - make decompiled Forge 1.20.1 mod code readable.
//
// Forge production jars reference Minecraft members by SRG ids (m_6097_, f_19853_). SRG ids are globally
// unique in 1.17+, so a flat "srg id -> official Mojang name" table is enough to translate any decompiled source.
//
//   java tools/Deobf.java build-map <mcp_config.zip> <client_mappings.txt> <out.tsv>
//       Joins MCPConfig joined.tsrg (obf -> srg) with Mojang's ProGuard mappings (official -> obf).
//   java tools/Deobf.java apply <map.tsv> <sourceDir>
//       Rewrites every .java file under sourceDir in place, replacing m_N_/f_N_ tokens (code and strings).

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;
import java.util.zip.*;

public class Deobf {
    public static void main(String[] a) throws Exception {
        if (a.length >= 4 && a[0].equals("build-map")) buildMap(Paths.get(a[1]), Paths.get(a[2]), Paths.get(a[3]));
        else if (a.length >= 3 && a[0].equals("apply")) apply(Paths.get(a[1]), Paths.get(a[2]));
        else System.err.println("usage: build-map <mcp_config.zip> <client.txt> <out.tsv> | apply <map.tsv> <dir>");
    }

    // ---------------------------------------------------------------- build-map
    static void buildMap(Path mcpZip, Path mojang, Path out) throws IOException {
        // 1) Mojang: official class -> obf class, and per obf class: fields (obf -> official), methods (obf+obfDesc -> official)
        Map<String, String> offToObf = new HashMap<>();
        List<String> lines = Files.readAllLines(mojang, StandardCharsets.UTF_8);
        for (String l : lines) {
            if (l.startsWith("#") || l.startsWith(" ") || l.isBlank()) continue;
            int arrow = l.indexOf(" -> ");
            offToObf.put(l.substring(0, arrow).trim(), l.substring(arrow + 4, l.length() - 1).trim());
        }
        Pattern method = Pattern.compile("^\\s+(?:\\d+:\\d+:)?(\\S+) ([^\\s(]+)\\(([^)]*)\\)(?::\\d+(?::\\d+)?)? -> (\\S+)$");
        Pattern field = Pattern.compile("^\\s+(\\S+) (\\S+) -> (\\S+)$");
        Map<String, String> fieldOff = new HashMap<>();   // obfClass.obfField -> official
        Map<String, String> methodOff = new HashMap<>();  // obfClass.obfName.obfDesc -> official
        String curObf = null;
        for (String l : lines) {
            if (l.startsWith("#") || l.isBlank()) continue;
            if (!l.startsWith(" ")) { curObf = l.substring(l.indexOf(" -> ") + 4, l.length() - 1).trim(); continue; }
            Matcher m = method.matcher(l);
            if (m.matches()) {
                String name = m.group(2);
                if (name.equals("<init>") || name.equals("<clinit>")) continue;
                StringBuilder d = new StringBuilder("(");
                if (!m.group(3).isEmpty()) for (String p : m.group(3).split(",")) d.append(desc(p.trim(), offToObf));
                d.append(')').append(desc(m.group(1), offToObf));
                methodOff.put(curObf + "." + m.group(4) + "." + d, name);
                continue;
            }
            Matcher f = field.matcher(l);
            if (f.matches()) fieldOff.put(curObf + "." + f.group(3), f.group(2));
        }
        // 2) MCPConfig joined.tsrg (TSRG2: obf srg id)
        List<String> tsrg = null;
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(mcpZip))) {
            ZipEntry ze;
            while ((ze = zin.getNextEntry()) != null) {
                if (ze.getName().equals("config/joined.tsrg")) {
                    tsrg = new BufferedReader(new InputStreamReader(zin, StandardCharsets.UTF_8)).lines().collect(Collectors.toList());
                    break;
                }
            }
        }
        if (tsrg == null) throw new IOException("config/joined.tsrg not found in " + mcpZip);
        TreeMap<String, String> map = new TreeMap<>();
        int misses = 0;
        String cls = null;
        for (String l : tsrg) {
            if (l.startsWith("tsrg2") || l.isBlank()) continue;
            if (l.startsWith("\t\t")) continue;                // params / static markers
            String[] p = l.trim().split(" ");
            if (!l.startsWith("\t")) { cls = p[0]; continue; } // class line: obf srg
            if (p.length == 3 && p[1].startsWith("f_")) {       // field: obf srg id
                String off = fieldOff.get(cls + "." + p[0]);
                if (off != null) map.put(p[1], off); else misses++;
            } else if (p.length == 4 && p[2].startsWith("m_")) { // method: obf desc srg id
                String off = methodOff.get(cls + "." + p[0] + "." + p[1]);
                if (off != null) map.putIfAbsent(p[2], off); else misses++;
            }
        }
        try (BufferedWriter w = Files.newBufferedWriter(out, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> e : map.entrySet()) w.write(e.getKey() + "\t" + e.getValue() + "\n");
        }
        System.out.println("srg->official entries: " + map.size() + " (unmatched: " + misses + ") -> " + out);
    }

    static String desc(String t, Map<String, String> offToObf) {
        int dims = 0;
        while (t.endsWith("[]")) { dims++; t = t.substring(0, t.length() - 2); }
        String base;
        switch (t) {
            case "void": base = "V"; break;
            case "boolean": base = "Z"; break;
            case "byte": base = "B"; break;
            case "char": base = "C"; break;
            case "short": base = "S"; break;
            case "int": base = "I"; break;
            case "long": base = "J"; break;
            case "float": base = "F"; break;
            case "double": base = "D"; break;
            default: base = "L" + offToObf.getOrDefault(t, t).replace('.', '/') + ";";
        }
        return "[".repeat(dims) + base;
    }

    // ---------------------------------------------------------------- apply
    static void apply(Path mapFile, Path dir) throws IOException {
        Map<String, String> map = new HashMap<>();
        for (String l : Files.readAllLines(mapFile, StandardCharsets.UTF_8)) {
            int t = l.indexOf('\t');
            if (t > 0) map.put(l.substring(0, t), l.substring(t + 1));
        }
        Pattern tok = Pattern.compile("\\b[mf]_\\d+_\\b");
        int[] files = {0}, repl = {0};
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) s.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String src = Files.readString(p, StandardCharsets.UTF_8);
                Matcher m = tok.matcher(src);
                StringBuilder sb = new StringBuilder();
                boolean changed = false;
                while (m.find()) {
                    String r = map.get(m.group());
                    if (r != null) { m.appendReplacement(sb, Matcher.quoteReplacement(r)); repl[0]++; changed = true; }
                }
                if (changed) { m.appendTail(sb); Files.writeString(p, sb.toString(), StandardCharsets.UTF_8); files[0]++; }
            }
        }
        System.out.println("rewrote " + files[0] + " files, " + repl[0] + " names");
    }
}
