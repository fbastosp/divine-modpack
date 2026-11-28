# Mod Idea - Server Architecture

**The network you're building**

Five or more server instances, each running independently:

- 26.x vanilla (Paper/Spigot with plugins)
- 1.21 vanilla (Paper/Spigot with plugins)
- 1.20.1 Forge modpack
- 1.12.2 Forge modpack
- Hytale server

Each one is a separate process with its own world, its own player data, its own event system. The megaserver sits above all of them and unifies the experience.

---

**Component 1 — The proxy layer**

For the vanilla-to-vanilla connections, Velocity sits in front as a standard proxy. ViaVersion + ViaBackwards handle protocol translation so a 26.x client can soft-hop to the 1.21 server without restarting. This is well-trodden ground — large networks do this routinely.

For the Forge servers you can't proxy through Velocity in the same way. The Forge servers sit outside the Velocity graph and are reached through hard swaps instead. Each Forge server still needs Proxy Compatible Forge installed for forwarding player identity when the megaserver directs a connection to it.

---

**Component 2 — The megaserver broker**

A standalone application (Java or Kotlin makes sense given both game ecosystems are JVM-based) that runs alongside everything. It connects to every server instance and provides three things:

First, a **unified event bus**. Each server instance runs a mod or plugin (depending on whether it's Forge or Paper) that forwards events to the broker over a local connection — WebSocket, TCP socket, or Redis pub/sub. The broker normalises every event into a common format: `{serverId, gameType, playerId, eventType, payload, timestamp}`. Chat messages, advancements, deaths, joins, disconnects — all become the same shape. The broker then rebroadcasts relevant events to the other servers. Chat goes everywhere. Advancement announcements go everywhere. Death messages go everywhere. Server-specific events like mod-specific triggers stay local unless you explicitly configure them to bridge.

Second, a **portal request handler**. When a player enters a portal block on any server, the server-side mod/plugin sends a portal request to the broker: "player X wants to go to server Y." The broker checks the player's identity, determines whether this is a soft hop or a hard swap, and orchestrates accordingly.

Third, a **session registry**. A real-time map of every player: which server they're on, what client profile they're using, their linked identity across all systems, their current state (playing, in transit, disconnected). Every component queries this to know where a player is.

---

**Component 3 — The identity service**

A database and API that maps all of a player's identities together. One internal UUID ties together their Microsoft account (for all Minecraft versions), their Hytale account, and any platform-specific metadata. Players register once through a web portal or in-game command where they authenticate against each system and the service stores the linkage.

When a player connects to any server, the server-side mod/plugin checks with the identity service: "is this Microsoft account linked?" If yes, the megaserver knows who they are across every server. If not, they can only play on that one server until they link.

---

**Component 4 — The transition controller**

This is the piece that actually handles moving players between servers. It has two modes:

**Soft hop** — vanilla to vanilla through the Velocity proxy. The player stays on their current client. Velocity handles the server switch internally, ViaVersion translates protocol if the versions differ. The player sees a brief loading screen, same as any BungeeCord/Velocity network. The transition controller just tells Velocity "send player X to server Y" via the Velocity plugin API.

**Hard swap** — anything involving a Forge modpack change or Hytale. The player's current client cannot connect to the target server. The sequence is: the server-side mod shows a transition screen (fade to black, portal animation), the megaserver signals a **launcher agent** running on the player's machine to prepare the target client profile, the current client disconnects and closes, the launcher agent starts the target client (correct Forge version with correct mods, or Hytale), the new client auto-connects to the target server. The player reappears on the other side.

The **launcher agent** is a small application that every player installs once. It sits in the system tray and listens for commands from the megaserver. It manages Minecraft launcher profiles and the Hytale client. When it receives a swap command, it knows which profile to launch, waits for it to be ready, and reports back to the megaserver. Without this agent, hard swaps can't be automated — the player would have to manually close their game and launch the right profile.

---

**Component 5 — The inventory vault**

A persistent store that holds player inventories during transitions. When a player enters a portal, the server-side mod serialises their inventory and sends it to the vault. The vault applies a translation table that maps items between server contexts:

Between Minecraft versions, vanilla items map fairly cleanly — a diamond sword is a diamond sword. Modded items that don't exist on the target server get stored in the vault and returned when the player comes back.

Between Minecraft and Hytale, a curated conversion table handles natural equivalents (wood, stone, food, basic tools). Everything else goes to the vault.

The vault is per-player and versioned — it remembers what was stored from which server so items can be returned accurately.

---

**Component 6 — The server-side mods/plugins**

Every server instance needs a small mod or plugin installed that acts as the megaserver's agent on that server. For Paper/Spigot servers this is a plugin. For Forge servers this is a Forge mod. For Hytale this is a Hytale server plugin.

Each one does the same four things: forward events to the broker, receive bridged events from the broker and display them (cross-server chat appearing in local chat), handle portal blocks that trigger transition requests, and serialise/deserialise player inventory for the vault.

The code is different for each platform but the behaviour is identical. You'd likely build a shared library with the common logic and write thin platform adapters for each server type.

---

**What ties it all together**

Redis is the glue. The event bus, session registry, portal requests, and launcher agent commands all flow through Redis pub/sub channels. Redis is fast enough for real-time chat and lightweight enough to not need a full message queue system like Kafka. The identity service and inventory vault back onto a proper database — PostgreSQL or SQLite depending on scale.

The megaserver broker itself is stateless — it reads from Redis and the database, processes events, and writes back. You could run multiple instances if you ever needed redundancy, though for a private network one instance is fine.

---

**The hard parts, ranked**

The launcher agent is the hardest piece by far. Automating client profile switching across Forge versions and Hytale on a player's machine, reliably, across different OS configurations, is a real engineering challenge. Everything else is middleware plumbing — significant work, but well-understood patterns.

Second hardest is the inventory translation between Minecraft and Hytale, because the item systems are fundamentally different and the mapping requires manual curation for every item pair you want to support.

Third is the Forge-behind-proxy setup, which as the search results show is a known pain point with workarounds but not a smooth plug-and-play experience.

Everything else — the event bus, identity linking, session tracking, chat bridging — is standard distributed systems work.

---

---

# ROADMAP

**Phase 0 — Foundations (weeks 1-2)**

Set up your development environment and hosting. This is pure infrastructure, no game code yet.

**What you do:**

- Rent a Hetzner dedicated server (AX41 or equivalent, ~€51/month). Install Ubuntu Server 24.04 LTS.
- Install Java 21 (for modern Minecraft versions and Velocity), Java 17 (for Forge 1.20.1), and Java 8 (for Forge 1.12.2). Use SDKMAN to manage multiple Java versions side by side.
- Install Redis — `apt install redis-server`. This is your message bus from day one.
- Install PostgreSQL — `apt install postgresql`. This holds identity data and inventory vault.
- Set up a directory structure: one folder per server instance, a folder for the megaserver broker, a folder for Velocity.
- Set up basic firewall rules with `ufw` — only expose the Velocity proxy port (25565) and SSH to the outside. All game server ports stay internal.
- Set up a Git repository for all your custom code.

**Tools:**

- SDKMAN (Java version management)
- Redis 7.x
- PostgreSQL 16
- Ubuntu Server 24.04
- Git
- IntelliJ IDEA Community (your IDE, already installed on Arch)

---

**Phase 1 — Vanilla network with Velocity (weeks 2-4)**

Get the simplest version of the network running first: two vanilla Paper servers behind Velocity, with players able to move between them.

**What you do:**

- Download and configure Velocity. Set up `velocity.toml` with two backend servers defined.
- Set up a Paper 26.1 server and a Paper 1.21 server. Configure both for Velocity modern forwarding (copy the forwarding secret, set `online-mode=false` on the backend servers since Velocity handles authentication).
- Install ViaVersion + ViaBackwards on the Velocity proxy so a 26.x client can connect to the 1.21 server.
- Test: connect with a 26.x client, verify you can `/server` switch between both backends through the proxy.
- Write a simple Velocity plugin that logs server switches and player connections. This is your first contact with the Velocity plugin API and confirms your dev environment works.

**Tools:**

- Velocity 3.x (proxy)
- Paper 26.1.x and Paper 1.21.x (vanilla servers)
- ViaVersion + ViaBackwards (protocol translation, installed on the proxy)
- Gradle (build system for Velocity plugins)
- velocity-api dependency in your project

**Deliverable:** Two vanilla servers, seamless soft-hop between them, cross-version protocol translation working.

---

**Phase 2 — The megaserver broker (weeks 4-8)**

Build the central brain of the network as a standalone Java application.

**What you do:**

- Create a Java/Kotlin project for the megaserver broker. Use Gradle as the build system.
- Add Jedis (Java Redis client) as a dependency. The broker subscribes to Redis channels and publishes events.
- Define your normalised event format. A simple JSON schema: `{"serverId": "vanilla-26", "gameType": "minecraft", "playerId": "uuid", "eventType": "chat|death|advancement|join|leave|portal_request", "payload": {}, "timestamp": 0}`.
- Build a Velocity plugin that captures player events (chat, join, leave) and publishes them to Redis.
- Build a Paper plugin that captures server-side events (advancements, deaths) and publishes them to Redis.
- Build the broker's event router: subscribe to all event channels, apply routing rules (chat goes to all servers, advancements go to all servers, portal requests go to the portal controller).
- Build the consumer side: a Paper plugin that listens on Redis for incoming bridged events and displays them in-game (cross-server chat messages appearing in local chat).
- Test: send a chat message on server A, see it appear on server B.

**Tools:**

- Java 21 or Kotlin (broker application)
- Jedis (Redis client for Java)
- Gson or Jackson (JSON serialization)
- Gradle
- Paper API (for the server-side plugin)
- Velocity API (for the proxy-side plugin)

**Deliverable:** Cross-server chat and event bridging working across both vanilla servers.

---

**Phase 3 — Identity service and database (weeks 6-8, overlapping with Phase 2)**

Build the player identity layer.

**What you do:**

- Design the database schema. Core tables: `players` (internal UUID, display name, created_at), `linked_accounts` (player_id, platform enum [minecraft/hytale], platform_id, linked_at), `sessions` (player_id, current_server, connected_at, state enum [playing/in_transit/offline]).
- Use JDBC with HikariCP connection pool to connect to PostgreSQL from the broker.
- When a player connects to any server, the server-side plugin sends their Microsoft UUID to the broker. The broker checks PostgreSQL: does this UUID exist in `linked_accounts`? If yes, load their internal identity. If not, create a new entry.
- Build an in-game command (`/link`) that generates a one-time code. The player uses this code on a simple web page (or through another game's client) to link a second account. For now, just link Minecraft accounts — Hytale linking comes later.
- Update the session registry: the broker writes to the `sessions` table whenever a player joins, leaves, or changes server. This is also cached in Redis for fast lookups.

**Tools:**

- PostgreSQL 16
- HikariCP (JDBC connection pool)
- Flyway (database migration management — keeps your schema versioned)
- Javalin or a simple embedded HTTP server (for the account linking web endpoint, optional)

**Deliverable:** Players have a persistent identity across the network. The broker knows who is where at all times.

---

**Phase 4 — Server lifecycle management (weeks 8-10)**

Implement on-demand server start/stop.

**What you do:**

- Write a shell script per server instance that starts the correct Java version with the right flags and working directory. For example: `start-forge-1201.sh` runs `java17 -Xmx6G -jar forge-server.jar`.
- Build a `ServerManager` class in the broker that can launch, monitor, and stop server processes using `ProcessBuilder`.
- Define health check logic: the broker pings each server's query port to confirm it's online and accepting connections. Only after the health check passes does the broker mark a server as "ready."
- When the last player leaves a server, start a 60-second grace timer. If no one joins within that window, shut the server down gracefully (send `/stop` via the process stdin, or use RCON).
- When a portal request targets an offline server, the broker starts it and holds the player's transition until the health check passes.
- Store server state in Redis: `server:{id}` → `{status: online|starting|offline, pid, port, lastActivity}`.

**Tools:**

- Java `ProcessBuilder` (process management)
- RCON client library (for sending commands to Minecraft servers programmatically — rkon-core or similar)
- Shell scripts (one per server instance)

**Deliverable:** Servers spin up when needed and shut down when empty. The broker manages the full lifecycle.

---

**Phase 5 — Forge servers behind the proxy (weeks 10-14)**

Add the 1.20.1 and 1.12.2 Forge servers to the network. This is where things get complicated.

**What you do:**

- Set up a Forge 1.20.1 server with your modpack. Install Proxy Compatible Forge for Velocity forwarding.
- Set up a Forge 1.12.2 server. For 1.12.2 you'll likely need BungeeForge or a legacy forwarding shim since PCF doesn't support that version. Alternatively, for 1.12.2 you handle authentication at the broker level rather than relying on proxy forwarding.
- Port your server-side event plugin to Forge. This is a Forge mod, not a Paper plugin — it uses `MinecraftForge.EVENT_BUS` instead of Bukkit's event system. The mod subscribes to `ServerChatEvent`, `PlayerEvent.PlayerLoggedInEvent`, `AdvancementEvent`, etc., and publishes to Redis using Jedis (which you shade into the mod jar).
- Build the portal block: a custom block or structure in Forge that, when a player walks into it, sends a `portal_request` event to the broker via Redis. The portal block should show which server it leads to and its current status (online/offline/player count).
- Register the Forge servers in Velocity's config, but understand that soft-hops to them won't work — the broker must handle these as hard swaps.

**Tools:**

- Forge MDK 1.20.1 (for the 1.20.1 mod)
- Forge MDK 1.12.2 (for the 1.12.2 mod)
- Proxy Compatible Forge (Velocity forwarding for Forge 1.20.1)
- Jedis (shaded into the Forge mod jar)
- Gradle (Forge mod build system)
- ForgeGradle or NeoGradle (depending on the Forge version)

**Deliverable:** Forge servers are part of the network, receive bridged events, and can send portal requests.

---

**Phase 6 — The hard swap mechanism (weeks 14-20)**

Build the launcher agent and client transition system. This is the hardest phase.

**What you do:**

- Build the launcher agent as a lightweight Java or Kotlin desktop application. It runs on each player's machine, sits in the system tray, and connects to the megaserver broker via WebSocket.
- The agent's core function: receive a `swap_command` from the broker containing a target Minecraft profile name (or "hytale"), close the current Minecraft instance, launch the target profile, and report back when the new client is connected.
- For Minecraft profile switching: the agent interacts with the Minecraft launcher's `launcher_profiles.json` to identify available profiles. Each modpack has a pre-configured profile with the right Forge version and mods. The agent launches the correct profile using the Minecraft launcher CLI or by directly invoking `java` with the right classpath (more reliable but more complex).
- On the game side: when the broker processes a portal request that requires a hard swap, it tells the current server-side mod to show a fullscreen transition effect to the player. While the animation plays, the broker signals the launcher agent on that player's machine. The agent starts the new client in the background. Once the new client connects to the target server (the broker sees the join event), the broker signals the old server to kick the player (which closes the old client).
- Build a simple installer/updater for the launcher agent. Players download it once. It auto-updates when you push a new version.

**Tools:**

- Java/Kotlin with JavaFX or Compose for Desktop (system tray application)
- Java WebSocket client (Tyrus or java-websocket)
- Undertow or Netty (WebSocket server in the broker)
- Launch4j or jpackage (package the agent as a native executable for Windows/Linux/Mac)

**Deliverable:** Players can walk into a portal on a Forge 1.20.1 server and seamlessly appear on a Forge 1.12.2 server or a vanilla server, with the client swap handled automatically.

---

**Phase 7 — Inventory vault (weeks 16-20, overlapping with Phase 6)**

Build the inventory translation and storage system.

**What you do:**

- Define the item serialisation format: when a player enters a portal, the server-side mod serialises their entire inventory to JSON (item ID, count, NBT/component data, slot position).
- Build the translation table for Minecraft-to-Minecraft cross-version: map item IDs between versions. Between 1.12.2 and 1.20.1 there are significant ID changes (the 1.13 flattening renamed everything). Between 1.20.1 and 1.21/26.x, vanilla items are mostly stable. You'll need a mapping file for each version pair.
- Implement the vault logic: items that translate cleanly get placed in the player's inventory on the target server. Items that don't translate (modded items, version-specific items) get stored in the `inventory_vault` table in PostgreSQL, tagged with the source server. When the player returns, those items are restored.
- Build an in-game command (`/vault`) that lets players see what's stored in their vault for each server.

**Tools:**

- NBT library for Java (Querz NBT or similar, for serializing Minecraft item data)
- PostgreSQL (storage)
- A hand-curated JSON mapping file per version pair

**Deliverable:** Players keep relevant items when moving between servers. Modded items are safely stored and returned.

---

**Phase 8 — Hytale integration (weeks 20-26)**

Add Hytale as a server node. This depends heavily on the state of Hytale's server API at the time.

**What you do:**

- Set up a Hytale server. Write a Hytale server plugin (Java) that does the same thing your Forge/Paper plugins do: forward events to Redis, receive bridged events, handle portal requests.
- Add Hytale account linking to the identity service. Players link their Hytale account through the same `/link` flow.
- Build the Hytale item translation table for the inventory vault.
- Extend the launcher agent to handle Hytale client launches — detect the Hytale installation path, launch it with the correct server connection parameters.
- Test the full loop: Minecraft portal → launcher agent closes Minecraft → Hytale client opens → player appears in Hytale.

**Tools:**

- Hytale Server API (Java-based plugin system)
- Same Redis/Jedis/PostgreSQL stack as everything else

**Deliverable:** The full network is live — vanilla Minecraft, modded Minecraft across versions, and Hytale, all connected through the megaserver.

---

**Phase 9 — Polish and hardening (weeks 26-30)**

- Error recovery: what happens when a hard swap fails halfway? The broker needs rollback logic — if the new client doesn't connect within 30 seconds, alert the player and restore their session on the original server.
- Reconnection handling: if a player disconnects mid-transit, the session manager should know where to put them when they come back.
- Monitoring: set up Prometheus + Grafana to track server health, player counts, transition times, Redis throughput.
- Backups: automated daily backup of PostgreSQL and all world folders to Hetzner's backup storage.
- The web portal: a simple page where players can register, link accounts, see their vault contents, and check server status.

**Tools:**

- Prometheus + Grafana (monitoring)
- Nginx (reverse proxy for the web portal)
- A simple frontend framework for the web portal (plain HTML + HTMX would be enough, or React if you prefer)

---

**Total timeline: roughly 6-8 months** working part-time, assuming you're learning some of these tools as you go. The first playable version (Phase 1-4, vanilla network with cross-server chat and on-demand servers) could be ready in about **2 months**. The hard swap system (Phase 6) is the biggest single chunk of work and the highest risk component.