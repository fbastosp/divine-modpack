// Sides.java - which mods in a folder run on a dedicated server, and which are client-only.
//
// Usage:  java tools/Sides.java <modsDir> <outDir> [--offline]
// Output: <outDir>/sides.json (one record per jar) and <outDir>/sides.md (human readable)
//
// Evidence, strongest first (the first one that decides wins):
//   1. tools/sides-rules.txt   curated overrides:  <modId or jar-name glob>  <client|server|both>  # reason
//   2. fabric.mod.json         "environment": "client" (Fabric mods running through Sinytra Connector)
//   3. Modrinth                project side flags, looked up by the jar's SHA-1 (server_side = unsupported)
//   4. heuristic               no data/ folder, no registries, and most classes use net/minecraft/client
//   5. default                 both
// Then a dependency pass: a client-only verdict is reverted when a server-side mod hard-depends on that mod.
// The boot test (tools\balance.ps1) is the final judge: a mod that crashes the server by loading client
// classes is excluded there and recorded with that reason.

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public class Sides {

    static final class Jar {
        String file, sha1, side = "both", reason = "default (no client-only evidence)", evidence = "default";
        long size;
        List<String> modIds = new ArrayList<>(), names = new ArrayList<>();
        String displayTest, fabricEnv, loader = "?";
        boolean hasData, hasRegistries, hasMixins;
        int classes, clientClasses;
        Map<String, List<String>> requires = new LinkedHashMap<>(); // own modId -> mandatory deps
        String mrSlug, mrClient, mrServer;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) { System.err.println("usage: java Sides.java <modsDir> <outDir> [--offline]"); System.exit(2); }
        Path modsDir = Paths.get(args[0]), outDir = Paths.get(args[1]);
        boolean offline = Arrays.asList(args).contains("--offline");
        Files.createDirectories(outDir);
        Path rulesFile = findUp("tools/sides-rules.txt");
        List<String[]> rules = readRules(rulesFile);

        List<Jar> jars = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(modsDir, "*.jar")) {
            for (Path p : ds) if (Files.isRegularFile(p)) jars.add(scan(p));
        }
        jars.sort(Comparator.comparing(j -> j.file.toLowerCase(Locale.ROOT)));
        System.out.println("scanned " + jars.size() + " jars");

        if (!offline) {
            try { modrinth(jars); } catch (Exception e) { System.out.println("modrinth lookup skipped: " + e); }
        }

        // ---- decide
        for (Jar j : jars) {
            String[] rule = matchRule(rules, j);
            if (rule != null) { j.side = rule[1]; j.reason = rule[2].isEmpty() ? "curated rule" : rule[2]; j.evidence = "rule"; continue; }
            boolean hasForge = j.loader.contains("forge");
            if ("client".equals(j.fabricEnv) && !hasForge) { j.side = "client"; j.reason = "fabric.mod.json environment = client"; j.evidence = "metadata"; continue; }
            if ("unsupported".equals(j.mrServer)) { j.side = "client"; j.reason = "Modrinth: server side unsupported (" + j.mrSlug + ")"; j.evidence = "modrinth"; continue; }
            if ("unsupported".equals(j.mrClient) && "required".equals(j.mrServer)) { j.side = "server"; j.reason = "Modrinth: client side unsupported (" + j.mrSlug + ")"; j.evidence = "modrinth"; continue; }
            if (hasForge && !j.hasData && !j.hasRegistries && j.classes >= 3 && j.clientClasses * 10 >= j.classes * 6) {
                j.side = "client"; j.reason = String.format("heuristic: no data or registries, %d of %d classes use client code", j.clientClasses, j.classes); j.evidence = "heuristic"; continue;
            }
            if (j.mrServer != null) { j.reason = "Modrinth: server " + j.mrServer + ", client " + j.mrClient + " (" + j.mrSlug + ")"; j.evidence = "modrinth"; }
        }
        // ---- dependency pass: never drop something a server-side mod hard-requires
        Map<String, Jar> byMod = new HashMap<>();
        for (Jar j : jars) for (String id : j.modIds) byMod.putIfAbsent(id, j);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Jar j : jars) {
                if (j.side.equals("client")) continue;
                for (List<String> deps : j.requires.values()) for (String d : deps) {
                    Jar t = byMod.get(d);
                    if (t != null && t.side.equals("client") && !t.evidence.equals("rule")) {
                        t.side = "both"; t.reason = "required by server-side mod " + j.modIds + " (was: " + t.reason + ")"; t.evidence = "dependency"; changed = true;
                    }
                }
            }
        }
        write(jars, outDir, rulesFile);
        long client = jars.stream().filter(j -> j.side.equals("client")).count();
        System.out.println("client-only: " + client + " | server-side: " + (jars.size() - client) + " -> " + outDir.resolve("sides.md"));
    }

    static Path findUp(String rel) {
        Path p = Paths.get("").toAbsolutePath();
        for (int i = 0; i < 6 && p != null; i++, p = p.getParent()) { Path c = p.resolve(rel); if (Files.exists(c)) return c; }
        return null;
    }

    static List<String[]> readRules(Path f) throws IOException {
        List<String[]> out = new ArrayList<>();
        if (f == null) return out;
        for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
            String reason = "";
            int h = line.indexOf('#');
            if (h >= 0) { reason = line.substring(h + 1).trim(); line = line.substring(0, h); }
            String[] p = line.trim().split("\\s+");
            if (p.length >= 2 && !p[0].isEmpty()) out.add(new String[]{p[0].toLowerCase(Locale.ROOT), p[1].toLowerCase(Locale.ROOT), reason});
        }
        return out;
    }

    static String[] matchRule(List<String[]> rules, Jar j) {
        for (String[] r : rules) {
            if (j.modIds.contains(r[0])) return r;
            if (r[0].contains("*") && j.file.toLowerCase(Locale.ROOT).matches(r[0].replace(".", "\\.").replace("*", ".*"))) return r;
        }
        return null;
    }

    // ------------------------------------------------------------------ jar scan
    static Jar scan(Path p) throws Exception {
        Jar j = new Jar();
        j.file = p.getFileName().toString();
        j.size = Files.size(p);
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        try (InputStream in = Files.newInputStream(p)) { byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) md.update(b, 0, n); }
        StringBuilder sb = new StringBuilder(); for (byte b : md.digest()) sb.append(String.format("%02x", b)); j.sha1 = sb.toString();
        Set<String> loaders = new TreeSet<>();
        try (ZipFile zf = new ZipFile(p.toFile())) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry ze = en.nextElement();
                String n = ze.getName();
                if (ze.isDirectory()) continue;
                if (n.startsWith("data/")) j.hasData = true;
                if (n.endsWith(".mixins.json") || n.contains("mixins") && n.endsWith(".json") && !n.contains("/")) j.hasMixins = true;
                if (n.equals("META-INF/mods.toml")) { loaders.add("forge"); parseToml(new String(zf.getInputStream(ze).readAllBytes(), StandardCharsets.UTF_8), j); }
                else if (n.equals("fabric.mod.json")) { loaders.add("fabric"); parseFabric(new String(zf.getInputStream(ze).readAllBytes(), StandardCharsets.UTF_8), j); }
                else if (n.endsWith(".class") && !n.startsWith("META-INF/")) {
                    j.classes++;
                    byte[] b = zf.getInputStream(ze).readAllBytes();
                    int r = classRefs(b);
                    if ((r & 1) != 0) j.clientClasses++;
                    if ((r & 2) != 0) j.hasRegistries = true;
                }
            }
        }
        j.loader = loaders.isEmpty() ? "none" : String.join("+", loaders);
        return j;
    }

    /** bit 1: references net/minecraft/client; bit 2: registers content (DeferredRegister / RegisterEvent / Registry.register). */
    static int classRefs(byte[] b) {
        int r = 0;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            if (in.readInt() != 0xCAFEBABE) return 0;
            in.readUnsignedShort(); in.readUnsignedShort();
            int n = in.readUnsignedShort();
            for (int i = 1; i < n; i++) {
                int tag = in.readUnsignedByte();
                switch (tag) {
                    case 1: {
                        String u = in.readUTF();
                        if (u.contains("net/minecraft/client/")) r |= 1;
                        if (u.contains("net/minecraftforge/registries/DeferredRegister") || u.contains("net/minecraftforge/registries/RegisterEvent")
                                || u.contains("net/fabricmc/fabric/api/object/builder") || u.equals("net/minecraft/core/Registry")) r |= 2;
                        break;
                    }
                    case 3: case 4: in.readInt(); break;
                    case 5: case 6: in.readLong(); i++; break;
                    case 7: case 8: case 16: case 19: case 20: in.readUnsignedShort(); break;
                    case 9: case 10: case 11: case 12: case 17: case 18: in.readInt(); break;
                    case 15: in.readUnsignedByte(); in.readUnsignedShort(); break;
                    default: return r;
                }
            }
        } catch (IOException ignored) { }
        return r;
    }

    static String tomlVal(String block, String key) {
        Matcher m = Pattern.compile("(?m)^\\s*" + key + "\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").matcher(block);
        if (!m.find()) return null;
        return m.group(2) != null ? m.group(2) : m.group(3);
    }

    static void parseToml(String t, Jar j) {
        String[] sections = t.split("(?m)^\\s*\\[\\[");
        String rootDisplay = tomlVal(sections[0], "displayTest");
        for (String s : sections) {
            if (s.startsWith("mods]")) {
                String id = tomlVal(s, "modId");
                if (id != null) { j.modIds.add(id); String dn = tomlVal(s, "displayName"); j.names.add(dn == null ? id : dn); }
                String dt = tomlVal(s, "displayTest");
                if (dt != null) j.displayTest = dt;
            } else if (s.startsWith("dependencies.")) {
                String owner = s.substring("dependencies.".length(), s.indexOf(']')).trim();
                String dep = tomlVal(s, "modId");
                Matcher mand = Pattern.compile("(?m)^\\s*mandatory\\s*=\\s*(true|false)").matcher(s);
                String type = tomlVal(s, "type");
                String side = tomlVal(s, "side");
                boolean required = (mand.find() && mand.group(1).equals("true")) || "required".equalsIgnoreCase(type);
                if (dep != null && required && !"CLIENT".equalsIgnoreCase(side) && !dep.equals("forge") && !dep.equals("minecraft") && !dep.equals("neoforge"))
                    j.requires.computeIfAbsent(owner, x -> new ArrayList<>()).add(dep);
            }
        }
        if (j.displayTest == null) j.displayTest = rootDisplay;
    }

    static void parseFabric(String t, Jar j) {
        try {
            Object o = Json.parse(t);
            if (!(o instanceof Map)) return;
            Map<?, ?> m = (Map<?, ?>) o;
            String id = String.valueOf(m.get("id"));
            if (!j.modIds.contains(id)) { j.modIds.add(id); j.names.add(m.get("name") == null ? id : String.valueOf(m.get("name"))); }
            if (m.get("environment") != null) j.fabricEnv = String.valueOf(m.get("environment"));
            if (m.get("depends") instanceof Map) for (Object k : ((Map<?, ?>) m.get("depends")).keySet()) {
                String d = String.valueOf(k);
                if (!d.equals("minecraft") && !d.equals("fabricloader") && !d.equals("java") && !d.startsWith("fabric"))
                    j.requires.computeIfAbsent(id, x -> new ArrayList<>()).add(d);
            }
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------ Modrinth (side flags by file hash; cached)
    static void modrinth(List<Jar> jars) throws Exception {
        Path cacheFile = findUp(".cache");
        cacheFile = cacheFile == null ? null : cacheFile.resolve("sides-modrinth-cache.json");
        Map<String, Object> cache = new LinkedHashMap<>();
        if (cacheFile != null && Files.exists(cacheFile)) {
            Object o = Json.parse(Files.readString(cacheFile));
            if (o instanceof Map) for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) cache.put(String.valueOf(e.getKey()), e.getValue());
        }
        List<String> missing = new ArrayList<>();
        for (Jar j : jars) if (!cache.containsKey(j.sha1)) missing.add(j.sha1);
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
        String ua = "modpack-balance-toolkit/1.0";
        if (!missing.isEmpty()) {
            StringBuilder body = new StringBuilder("{\"algorithm\":\"sha1\",\"hashes\":[");
            for (int i = 0; i < missing.size(); i++) body.append(i == 0 ? "" : ",").append('"').append(missing.get(i)).append('"');
            body.append("]}");
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("https://api.modrinth.com/v2/version_files"))
                    .header("User-Agent", ua).header("Content-Type", "application/json").timeout(Duration.ofSeconds(60))
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw new IOException("modrinth version_files HTTP " + r.statusCode());
            Map<?, ?> versions = (Map<?, ?>) Json.parse(r.body());
            Map<String, String> hashToProject = new HashMap<>();
            for (Map.Entry<?, ?> e : versions.entrySet()) hashToProject.put(String.valueOf(e.getKey()), String.valueOf(((Map<?, ?>) e.getValue()).get("project_id")));
            Map<String, Map<?, ?>> projects = new HashMap<>();
            List<String> ids = new ArrayList<>(new TreeSet<>(hashToProject.values()));
            for (int s = 0; s < ids.size(); s += 80) {
                List<String> chunk = ids.subList(s, Math.min(ids.size(), s + 80));
                StringBuilder q = new StringBuilder("[");
                for (int i = 0; i < chunk.size(); i++) q.append(i == 0 ? "" : ",").append('"').append(chunk.get(i)).append('"');
                q.append(']');
                String url = "https://api.modrinth.com/v2/projects?ids=" + java.net.URLEncoder.encode(q.toString(), StandardCharsets.UTF_8);
                HttpResponse<String> pr = http.send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", ua).timeout(Duration.ofSeconds(60)).GET().build(), HttpResponse.BodyHandlers.ofString());
                if (pr.statusCode() != 200) throw new IOException("modrinth projects HTTP " + pr.statusCode());
                for (Object o : (List<?>) Json.parse(pr.body())) { Map<?, ?> pm = (Map<?, ?>) o; projects.put(String.valueOf(pm.get("id")), pm); }
            }
            for (String h : missing) {
                Map<String, Object> rec = new LinkedHashMap<>();
                String pid = hashToProject.get(h);
                Map<?, ?> pm = pid == null ? null : projects.get(pid);
                if (pm != null) {
                    rec.put("slug", String.valueOf(pm.get("slug")));
                    rec.put("client_side", String.valueOf(pm.get("client_side")));
                    rec.put("server_side", String.valueOf(pm.get("server_side")));
                }
                cache.put(h, rec);
            }
            if (cacheFile != null) Files.writeString(cacheFile, toJson(cache, ""));
        }
        int found = 0;
        for (Jar j : jars) {
            Object o = cache.get(j.sha1);
            if (o instanceof Map && ((Map<?, ?>) o).get("slug") != null) {
                Map<?, ?> m = (Map<?, ?>) o;
                j.mrSlug = String.valueOf(m.get("slug")); j.mrClient = String.valueOf(m.get("client_side")); j.mrServer = String.valueOf(m.get("server_side"));
                found++;
            }
        }
        System.out.println("modrinth: " + found + "/" + jars.size() + " jars identified");
    }

    // ------------------------------------------------------------------ output
    static void write(List<Jar> jars, Path outDir, Path rulesFile) throws IOException {
        List<Object> list = new ArrayList<>();
        for (Jar j : jars) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("file", j.file); m.put("side", j.side); m.put("reason", j.reason); m.put("evidence", j.evidence);
            m.put("modIds", j.modIds); m.put("names", j.names); m.put("loader", j.loader); m.put("sha1", j.sha1);
            m.put("displayTest", j.displayTest); m.put("fabricEnvironment", j.fabricEnv);
            m.put("modrinth", j.mrSlug == null ? null : Map.of("slug", j.mrSlug, "client_side", j.mrClient, "server_side", j.mrServer));
            m.put("hasData", j.hasData); m.put("registersContent", j.hasRegistries); m.put("classes", j.classes); m.put("clientClasses", j.clientClasses);
            m.put("requires", j.requires);
            list.add(m);
        }
        Files.writeString(outDir.resolve("sides.json"), toJson(list, ""));
        StringBuilder md = new StringBuilder();
        long client = jars.stream().filter(j -> j.side.equals("client")).count();
        md.append("# Mod sides (generated by tools/Sides.java)\n\n");
        md.append(String.format("%d jars: **%d client-only** (left off the server), %d run on the server.%n%n", jars.size(), client, jars.size() - client));
        md.append("Evidence order: curated rule (`tools/sides-rules.txt`) > fabric.mod.json environment > Modrinth side flags > class heuristic > default. ");
        md.append("The server boot test has the last word: a mod that crashes the server by loading client classes is excluded there.\n\n");
        md.append("## Client-only\n| Jar | Mod ids | Why |\n|---|---|---|\n");
        for (Jar j : jars) if (j.side.equals("client")) md.append("| ").append(j.file).append(" | ").append(String.join(", ", j.modIds)).append(" | ").append(j.reason).append(" |\n");
        md.append("\n## Server side\n| Jar | Mod ids | Side | Why |\n|---|---|---|---|\n");
        for (Jar j : jars) if (!j.side.equals("client")) md.append("| ").append(j.file).append(" | ").append(String.join(", ", j.modIds)).append(" | ").append(j.side).append(" | ").append(j.reason).append(" |\n");
        Files.writeString(outDir.resolve("sides.md"), md.toString());
    }

    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    static String toJson(Object o, String ind) {
        if (o == null) return "null";
        if (o instanceof String) return q((String) o);
        if (o instanceof Number || o instanceof Boolean) return String.valueOf(o);
        if (o instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) o;
            if (m.isEmpty()) return "{}";
            StringBuilder b = new StringBuilder("{\n");
            int i = 0;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                b.append(ind).append("  ").append(q(String.valueOf(e.getKey()))).append(": ").append(toJson(e.getValue(), ind + "  "));
                b.append(++i < m.size() ? ",\n" : "\n");
            }
            return b.append(ind).append('}').toString();
        }
        if (o instanceof Collection) {
            Collection<?> c = (Collection<?>) o;
            if (c.isEmpty()) return "[]";
            boolean simple = c.stream().noneMatch(x -> x instanceof Map || x instanceof Collection);
            StringBuilder b = new StringBuilder(simple ? "[" : "[\n");
            int i = 0;
            for (Object x : c) {
                if (simple) b.append(toJson(x, ind)).append(++i < c.size() ? ", " : "");
                else b.append(ind).append("  ").append(toJson(x, ind + "  ")).append(++i < c.size() ? ",\n" : "\n");
            }
            return b.append(simple ? "]" : ind + "]").toString();
        }
        return q(String.valueOf(o));
    }

    // ------------------------------------------------------------------ minimal JSON reader
    static final class Json {
        final String s; int i;
        Json(String s) { this.s = s; }
        static Object parse(String s) { if (s.startsWith("\uFEFF")) s = s.substring(1); return new Json(s).val(); }
        void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++;
                else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') { while (i < s.length() && s.charAt(i) != '\n') i++; }
                else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') { int e = s.indexOf("*/", i + 2); i = e < 0 ? s.length() : e + 2; }
                else break;
            }
        }
        Object val() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                i++; LinkedHashMap<String, Object> m = new LinkedHashMap<>(); ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws(); String k = str(); ws();
                    if (s.charAt(i) != ':') throw new RuntimeException("expected : at " + i);
                    i++; m.put(k, val()); ws();
                    char d = s.charAt(i++);
                    if (d == '}') return m;
                    if (d != ',') throw new RuntimeException("expected , or } at " + i);
                    ws(); if (s.charAt(i) == '}') { i++; return m; }
                }
            }
            if (c == '[') {
                i++; ArrayList<Object> a = new ArrayList<>(); ws();
                if (s.charAt(i) == ']') { i++; return a; }
                while (true) {
                    a.add(val()); ws();
                    char d = s.charAt(i++);
                    if (d == ']') return a;
                    if (d != ',') throw new RuntimeException("expected , or ] at " + i);
                    ws(); if (s.charAt(i) == ']') { i++; return a; }
                }
            }
            if (c == '"') return str();
            int st = i;
            while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
            String t = s.substring(st, i);
            if (t.equals("true")) return Boolean.TRUE;
            if (t.equals("false")) return Boolean.FALSE;
            if (t.equals("null")) return null;
            try { return Double.parseDouble(t); } catch (Exception e) { return t; }
        }
        String str() {
            if (s.charAt(i) != '"') throw new RuntimeException("expected string at " + i);
            i++; StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break; case 't': b.append('\t'); break; case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break; case 'f': b.append('\f'); break;
                        case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
        }
    }
}
