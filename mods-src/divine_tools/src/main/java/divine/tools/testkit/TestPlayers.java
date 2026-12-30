package divine.tools.testkit;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Test players: real players with nobody behind them. A test player is the game's own player object, joined to
 * the server the way a person's is, so everything that happens for a player happens for it: advancements,
 * kill credit, inventory, chunks loading around it, spawning near it. Its network connection goes nowhere (what the
 * server sends is thrown away), so it needs no client and no window.
 * <p>
 * Forge's own "fake player" can't do this: it never joins, and the game refuses it advancements.
 */
public final class TestPlayers {
    private static final Map<String, ServerPlayer> PLAYERS = new ConcurrentHashMap<>();

    private TestPlayers() { }

    /** The test player of this name, or null. */
    public static ServerPlayer get(String name) {
        ServerPlayer p = PLAYERS.get(name);
        if (p != null && (p.hasDisconnected() || p.isRemoved() && p.getServer().getPlayerList().getPlayer(p.getUUID()) == null)) { PLAYERS.remove(name); return null; }
        return p;
    }

    /** Any player to act for: the named test player, else the first player online (the person, in a client test). */
    public static ServerPlayer resolve(MinecraftServer server, String name) {
        if (name != null && !name.isEmpty()) {
            ServerPlayer p = get(name);
            return p != null ? p : server.getPlayerList().getPlayerByName(name);
        }
        List<ServerPlayer> online = server.getPlayerList().getPlayers();
        return online.isEmpty() ? null : online.get(0);
    }

    /** Joins a new test player to the server at the world spawn. Returns what happened. */
    public static String spawn(MinecraftServer server, String name) {
        if (get(name) != null) return name + " is already here";
        if (server.getPlayerList().getPlayerByName(name) != null) return "a player called " + name + " is already online";
        GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), profile);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // a channel that leads nowhere: what the server sends is released on the spot, so nothing piles up; what it says of
        // advancements is noted first, as the player's own game would take it (AdvancementLook)
        AdvancementLook.Seen seen = AdvancementLook.begin(server, name);
        EmbeddedChannel channel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
                try { seen.received(msg); }
                catch (RuntimeException ex) { DivineTestkit.LOG.warn("divine_testkit: could not note what {} was sent", name, ex); }
                ReferenceCountUtil.release(msg);
                promise.setSuccess();
            }
        });
        ObfuscationReflectionHelper.setPrivateValue(Connection.class, connection, channel, "f_129468_"); // channel
        ObfuscationReflectionHelper.setPrivateValue(Connection.class, connection, new InetSocketAddress("127.0.0.1", 0), "f_129469_"); // address
        server.getPlayerList().placeNewPlayer(connection, player);
        player.setGameMode(GameType.SURVIVAL);
        PLAYERS.put(name, player);
        BlockPos at = player.blockPosition();
        return name + " joined at " + at.getX() + " " + at.getY() + " " + at.getZ() + " in " + player.level().dimension().location();
    }

    public static String remove(MinecraftServer server, String name) {
        ServerPlayer p = PLAYERS.remove(name);
        if (p == null) return "no test player called " + name;
        p.disconnect(); // as the game does when a person's connection ends, before it takes the player off the list: "has disconnected" is then true
        server.getPlayerList().remove(p);
        return name + " left";
    }

    /** Every server tick: what the network would do for a person (movement, picking items up); no keep-alive, which would time the player out. */
    static void tick() {
        for (ServerPlayer p : List.copyOf(PLAYERS.values())) {
            if (p.hasDisconnected()) { PLAYERS.values().remove(p); continue; }
            try { p.doTick(); }
            catch (RuntimeException | LinkageError ex) { DivineTestkit.LOG.warn("divine_testkit: test player {} could not tick", p.getGameProfile().getName(), ex); }
        }
    }

    static void forgetAll() { PLAYERS.clear(); }

    // ------------------------------------------------------------------ what a player does

    /** The player kills a mob of this type, made next to them: the game credits the kill to the player. */
    public static String kill(ServerPlayer player, EntityType<?> type) { return kill(player, type, false); }

    /**
     * `natural`: the mob is first made ready the way the game does when one spawns in the world (finalizeSpawn: its
     * equipment, its variant, a rider), so what it wears and holds is what a player would meet.
     */
    /**
     * Where the last mob `kill` made was put, and where it was when it died. Some mobs move themselves while they are
     * made ready (Alex's Mobs' enderiophage drops to the ground below it), so what they leave is where they died.
     */
    static net.minecraft.world.phys.Vec3 lastPutAt, lastDiedAt;

    public static String kill(ServerPlayer player, EntityType<?> type, boolean natural) {
        ServerLevel level = player.serverLevel();
        lastPutAt = null;
        lastDiedAt = null;
        Entity entity = type.create(level);
        if (entity == null) return "that mob can't be made here";
        entity.moveTo(player.getX() + 2, player.getY(), player.getZ(), 0, 0);
        lastPutAt = entity.position();
        if (natural && entity instanceof Mob mob) {
            try { mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), net.minecraft.world.entity.MobSpawnType.NATURAL, null, null); }
            catch (RuntimeException ex) { DivineTestkit.LOG.warn("divine_testkit: {} could not be made ready as in a natural spawn", EntityType.getKey(type), ex); }
        }
        if (entity instanceof Mob mob) mob.setNoAi(true);
        if (!level.addFreshEntity(entity)) return EntityType.getKey(type) + " was not let into the world (a rule kept it out)";
        if (!(entity instanceof LivingEntity living)) { entity.discard(); return "not a living thing"; }
        living.invulnerableTime = 0;
        lastDiedAt = living.position();
        living.hurt(level.damageSources().playerAttack(player), Float.MAX_VALUE);
        if (living.isAlive()) { // something refused the blow (a boss's phase, armour): end it the way a kill would
            living.setHealth(0);
            living.die(level.damageSources().playerAttack(player));
        }
        return player.getGameProfile().getName() + " killed " + EntityType.getKey(type) + (living.isAlive() ? " (it is still alive)" : "");
    }

    /** The player dies and comes back, the way the game does it when a person presses Respawn: a new player object. */
    public static String dies(ServerPlayer player) {
        String name = player.getGameProfile().getName();
        player.setHealth(0);
        player.die(player.damageSources().generic());
        ServerPlayer again = player.getServer().getPlayerList().respawn(player, false);
        again.connection.player = again;
        PLAYERS.put(name, again);
        return name + " died and came back with " + again.getHealth() + " of " + again.getMaxHealth();
    }

    /** Steps into the End's exit portal: the game makes a new player, with everything the old one had. */
    static String leavesTheEnd(ServerPlayer player) {
        String name = player.getGameProfile().getName();
        ServerPlayer again = player.getServer().getPlayerList().respawn(player, true);
        again.connection.player = again;
        PLAYERS.put(name, again);
        return name + " came back from the End with " + again.getHealth() + " of " + again.getMaxHealth();
    }

    /** This test player as they are, or brought back to life if they died for good. */
    static ServerPlayer alive(ServerPlayer player) {
        if (!player.isRemoved() && !player.isDeadOrDying()) return player;
        ServerPlayer back = player.server.getPlayerList().respawn(player, false);
        back.connection.player = back;
        PLAYERS.put(back.getGameProfile().getName(), back);
        return back;
    }

    public static String give(ServerPlayer player, ItemStack stack) {
        ItemStack copy = stack.copy();
        boolean all = player.getInventory().add(copy);
        player.inventoryMenu.broadcastChanges();
        return player.getGameProfile().getName() + " got " + stack.getCount() + " " + net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()) + (all ? "" : " (inventory full: " + copy.getCount() + " left over)");
    }

    public static String teleport(ServerPlayer player, ServerLevel level, double x, double y, double z) {
        player.teleportTo(level, x, y, z, player.getYRot(), player.getXRot());
        return player.getGameProfile().getName() + " is at " + (int) x + " " + (int) y + " " + (int) z + " in " + level.dimension().location();
    }

    /** The advancements the player has earned whose id starts with this (a namespace, or a namespace and path). */
    public static String advancements(ServerPlayer player, String prefix) {
        List<String> done = new ArrayList<>();
        for (Advancement adv : player.getServer().getAdvancements().getAllAdvancements()) {
            ResourceLocation id = adv.getId();
            if (!id.toString().startsWith(prefix) && !id.getNamespace().equals(prefix)) continue;
            if (id.getPath().startsWith("recipes/")) continue;
            if (player.getAdvancements().getOrStartProgress(adv).isDone()) done.add(id.toString());
        }
        done.sort(null);
        return player.getGameProfile().getName() + " has " + done.size() + " advancement(s) of " + prefix + ": " + done;
    }

    /**
     * The player right-clicks the block at this place the real way (Forge's event, then the block's own answer: a chest,
     * a barrel or a hopper opens its screen), from where it stands, with what it holds; says which screen is open after.
     * The background search test meets Async Locator's stand-in maps this way (asynclocator_stand_ins).
     */
    public static String open(ServerPlayer player, BlockPos pos) {
        player.closeContainer();
        net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos),
                net.minecraft.core.Direction.UP, pos, false);
        net.minecraft.world.InteractionResult r = player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(),
                net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        return player.getGameProfile().getName() + " right-clicked " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " (" + r + "): "
                + player.containerMenu.getClass().getSimpleName() + " open";
    }

    /** The player right-clicks the villager (or wandering trader) nearest this place, within 4 blocks, the real way: its trading screen opens. */
    public static String trade(ServerPlayer player, double x, double y, double z) {
        player.closeContainer();
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(x - 4, y - 4, z - 4, x + 4, y + 4, z + 4);
        net.minecraft.world.entity.npc.AbstractVillager trader = null;
        double best = Double.MAX_VALUE;
        for (net.minecraft.world.entity.npc.AbstractVillager v : player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.npc.AbstractVillager.class, box)) {
            double d = v.distanceToSqr(x, y, z);
            if (d < best) { best = d; trader = v; }
        }
        if (trader == null) return "no villager within 4 blocks of " + (int) x + " " + (int) y + " " + (int) z;
        net.minecraft.world.InteractionResult r = player.interactOn(trader, net.minecraft.world.InteractionHand.MAIN_HAND);
        return player.getGameProfile().getName() + " right-clicked " + EntityType.getKey(trader.getType()) + " (" + r + "): "
                + player.containerMenu.getClass().getSimpleName() + " open";
    }

    /**
     * The player uses what it holds in its main hand the real way (a right-click in the air: an eye of ender is thrown, or
     * not; a compass mod's item gathers its list and sends it), and how long the server's side of that took.
     */
    public static String use(ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        String what = held.isEmpty() ? "nothing" : held.getCount() + " " + net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(held.getItem());
        long t0 = System.nanoTime();
        net.minecraft.world.InteractionResult r = player.gameMode.useItem(player, player.serverLevel(), held, net.minecraft.world.InteractionHand.MAIN_HAND);
        return player.getGameProfile().getName() + " used " + what + " (" + r + ") in " + String.format(java.util.Locale.ROOT, "%.1f", (System.nanoTime() - t0) / 1e6) + " ms";
    }

    /** The player closes whatever screen is open. */
    public static String close(ServerPlayer player) {
        player.closeContainer();
        return player.getGameProfile().getName() + " closed the screen";
    }

    /** What the player carries, by item. */
    public static String inventory(ServerPlayer player) {
        Map<String, Integer> items = new TreeMap<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (!s.isEmpty()) items.merge(String.valueOf(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem())), s.getCount(), Integer::sum);
        }
        return player.getGameProfile().getName() + " carries " + items;
    }
}
