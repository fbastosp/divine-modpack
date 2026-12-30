package divine.tools.testkit;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Single cases of divine_scaling (step 5) that no fight or try shows, most of them found by the second reader (2026-12-30): what
 * comes back from whoever is struck, what follows from something already changed, who is behind a hit that names nobody, a
 * creature older than the design, another thread. Each is made here of the game's own pieces, with a thing that carries a
 * number where one is needed (the mark the mod under test saves), and said in a line, with what it came to.
 * tools\StrengthTest.java knows what each should be. Server thread.
 */
final class StrengthCases {
    private static final String MARK = "divine_scaling";

    private StrengthCases() { }

    /** All of them, a line each: "name: what it came to". The player is a test player in survival, there for three seconds at least. */
    static String all(ServerPlayer p) {
        ServerLevel in = p.getServer().overworld();
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Function<ServerLevel, String>> c : List.<Map.Entry<String, Function<ServerLevel, String>>>of(
                Map.entry("threads", StrengthCases::threads), Map.entry("totem", l -> totem(l, p)), Map.entry("chain", StrengthCases::chain),
                Map.entry("answer", StrengthCases::answer), Map.entry("item", l -> item(l, p)), Map.entry("holding", StrengthCases::holding), Map.entry("older", StrengthCases::older))) {
            String said;
            try { said = c.getValue().apply(in); }
            catch (RuntimeException | LinkageError ex) {
                DivineTestkit.LOG.error("divine_testkit: the case {} failed", c.getKey(), ex);
                said = "FAILED by itself: " + ex;
            }
            out.add(c.getKey() + ": " + said);
        }
        return String.join("\n", out);
    }

    // ------------------------------------------------------------------ the pieces
    /** Numbers of the design, twice as much of each, as the mod saves them. */
    private static CompoundTag twice(String... deeds) {
        CompoundTag mark = new CompoundTag();
        for (String deed : deeds) {
            CompoundTag number = new CompoundTag();
            number.putDouble("times", 2);
            mark.put(deed, number);
        }
        return mark;
    }

    /** Something that does this when its turn comes. */
    private static Entity thing(ServerLevel in, Runnable does) {
        Entity thing = new Marker(EntityType.MARKER, in) {
            @Override
            public void tick() { does.run(); }
        };
        thing.setPos(at(in));
        return thing;
    }

    /** What happens in the turn of a thing that carries these numbers. */
    private static void turn(ServerLevel in, CompoundTag mark, Runnable does) {
        Entity thing = thing(in, does);
        thing.getPersistentData().put(MARK, mark);
        in.tickNonPassenger(thing);
    }

    private static <T extends LivingEntity> T creature(ServerLevel in, T e) {
        e.setPos(at(in));
        return e;
    }

    private static Vec3 at(ServerLevel in) {
        BlockPos s = in.getSharedSpawnPos();
        return new Vec3(s.getX(), 250, s.getZ());
    }

    private static int lasts(LivingEntity on, MobEffect e) { return on.hasEffect(e) ? on.getEffect(e).getDuration() : 0; }

    /** What a hit takes from a creature, whatever hit it a moment before. */
    private static float takes(LivingEntity on, Runnable hit) {
        on.invulnerableTime = 0;
        float before = on.getHealth();
        hit.run();
        return Math.round((before - on.getHealth()) * 1000) / 1000F;
    }

    // ------------------------------------------------------------------ the cases
    /**
     * Whose turn it is counts on the server's own thread only: creatures are made on the threads that make land too, and some
     * give themselves an effect there. In the turn of a thing with twice as much of each: an effect of 100 ticks, 3 seconds of
     * fire and a healing of 1, by that thing itself, and by another thread meanwhile.
     */
    private static String threads(ServerLevel in) {
        LivingEntity[] on = { creature(in, new Pig(EntityType.PIG, in)), creature(in, new Pig(EntityType.PIG, in)) };
        float[] healed = new float[2];
        java.util.function.IntConsumer deeds = i -> {
            on[i].setHealth(5);
            on[i].addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100), null);
            on[i].setSecondsOnFire(3);
            on[i].heal(1);
            healed[i] = on[i].getHealth() - 5;
        };
        turn(in, twice("effects", "healing"), () -> {
            deeds.accept(0);
            Thread other = new Thread(() -> deeds.accept(1), "divine_testkit: another thread");
            other.start();
            try { other.join(5000); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        });
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 2; i++)
            out.append(i == 0 ? "in its turn" : "; from another thread").append(" effect ").append(lasts(on[i], MobEffects.WEAKNESS)).append(", burning ").append(on[i].getRemainingFireTicks()).append(", healed ").append(healed[i]);
        return out.toString();
    }

    /**
     * A player is struck dead in the turn of something with twice as long effects and twice the healing, with a totem in the
     * other hand: what the totem gives them, and what heals them then, is theirs; the weakness that the same turn leaves on
     * them is the striker's.
     */
    private static String totem(ServerLevel in, ServerPlayer p) {
        List<MobEffectInstance> had = new ArrayList<>();
        p.getActiveEffects().forEach(e -> had.add(new MobEffectInstance(e)));
        ItemStack other = p.getOffhandItem().copy();
        float[] healed = new float[1];
        p.removeAllEffects();
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        p.invulnerableTime = 0;
        turn(in, twice("effects", "healing"), () -> {
            p.hurt(p.damageSources().generic(), 10_000);
            float before = p.getHealth();
            p.heal(4);
            healed[0] = p.getHealth() - before;
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100));
        });
        String said = "regeneration " + lasts(p, MobEffects.REGENERATION) + ", absorption " + lasts(p, MobEffects.ABSORPTION) + ", fire resistance " + lasts(p, MobEffects.FIRE_RESISTANCE)
                + ", healed " + healed[0] + ", the striker's weakness " + lasts(p, MobEffects.WEAKNESS) + (p.isDeadOrDying() ? ", and died" : "");
        p.removeAllEffects();
        had.forEach(p::addEffect);
        p.setItemInHand(InteractionHand.OFF_HAND, other);
        p.setHealth(p.getMaxHealth());
        return said;
    }

    /** Something with twice as long effects gives one that, as it takes hold, gives two more: one for as long as itself has left, one for a time of its own. */
    private static String chain(ServerLevel in) {
        MobEffect first = MobEffects.MOVEMENT_SLOWDOWN;
        LivingEntity on = creature(in, new Pig(EntityType.PIG, in) {
            @Override
            protected void onEffectAdded(MobEffectInstance e, Entity by) {
                super.onEffectAdded(e, by);
                if (e.getEffect() != first) return;
                addEffect(new MobEffectInstance(MobEffects.WITHER, getEffect(first).getDuration()));
                addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40));
            }
        });
        turn(in, twice("effects"), () -> on.addEffect(new MobEffectInstance(first, 100)));
        return "the first " + lasts(on, first) + ", the one made as long " + lasts(on, MobEffects.WITHER) + ", the one with a time of its own " + lasts(on, MobEffects.WEAKNESS);
    }

    /** An arrow of a bow with twice the power and twice as long effects strikes one that strikes back: thorns, and an effect, on the archer. */
    private static String answer(ServerLevel in) {
        LivingEntity archer = creature(in, new Pig(EntityType.PIG, in)), struck = creature(in, new Pig(EntityType.PIG, in));
        float[] took = new float[2];
        Arrow arrow = new Arrow(in, archer) {
            @Override
            public void tick() {
                took[0] = takes(struck, () -> struck.hurt(damageSources().arrow(this, archer), 3));
                took[1] = takes(archer, () -> archer.hurt(damageSources().thorns(struck), 2));
                archer.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100), struck);
                struck.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100), archer);
            }
        };
        CompoundTag mark = new CompoundTag();
        mark.put("item", twice("power", "effects"));
        arrow.getPersistentData().put(MARK, mark);
        in.tickNonPassenger(arrow);
        return "the arrow takes " + took[0] + " and leaves an effect of " + lasts(struck, MobEffects.WEAKNESS) + "; what strikes back takes " + took[1] + " and leaves one of " + lasts(archer, MobEffects.WEAKNESS);
    }

    /**
     * A player uses an item (a name tag) on a creature, and the item's code hurts it by 3 without saying who does it; then
     * something that this code brought into the world does the same, by 2, in its own turn; to that creature, and to the player.
     */
    private static String item(ServerLevel in, ServerPlayer p) {
        float[] took = new float[3];
        Entity[] brought = new Entity[1];
        MobEffectInstance safe = p.getEffect(MobEffects.DAMAGE_RESISTANCE);
        p.removeEffect(MobEffects.DAMAGE_RESISTANCE);
        Pig named = creature(in, new Pig(EntityType.PIG, in) {
            @Override
            public void setCustomName(Component name) { // the item's code calls this
                took[0] = takes(this, () -> hurt(damageSources().generic(), 3));
                brought[0] = thing(in, () -> {
                    took[1] = takes(this, () -> hurt(damageSources().generic(), 2));
                    took[2] = takes(p, () -> p.hurt(damageSources().generic(), 2));
                });
                in.addFreshEntity(brought[0]);
            }
        });
        new ItemStack(Items.NAME_TAG).setHoverName(Component.literal("case")).interactLivingEntity(p, named, InteractionHand.MAIN_HAND);
        if (brought[0] == null) return "the item's code never ran";
        p.setHealth(p.getMaxHealth());
        in.tickNonPassenger(brought[0]);
        p.setHealth(p.getMaxHealth());
        brought[0].discard();
        if (safe != null) p.addEffect(new MobEffectInstance(safe));
        return "3 became " + took[0] + ", 2 by what it brought became " + took[1] + ", 2 on whoever used it " + took[2];
    }

    /**
     * A creature with twice as long effects and twice the healing holds another, as Cataclysm's Ignis holds what it has caught: as
     * it sees to where it sits, it gives it an effect and heals itself. The game has that done in the held one's turn.
     */
    private static String holding(ServerLevel in) {
        LivingEntity holder = creature(in, new Pig(EntityType.PIG, in) {
            @Override
            protected void positionRider(Entity held, MoveFunction how) {
                if (!(held instanceof LivingEntity it)) return;
                it.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100));
                heal(1);
            }
        });
        LivingEntity held = creature(in, new Pig(EntityType.PIG, in) {
            @Override
            public void tick() { getVehicle().positionRider(this); }
        });
        holder.getPersistentData().put(MARK, twice("effects", "healing"));
        holder.setHealth(5);
        if (!held.startRiding(holder, true)) return "it couldn't be held";
        held.removeAllEffects();
        holder.setHealth(5);
        in.tickNonPassenger(held);
        return "what it holds has an effect of " + lasts(held, MobEffects.WEAKNESS) + ", it healed by " + (holder.getHealth() - 5);
    }

    /** A zombie that was in the world before the design named its kind: read from disk without a mark of the mod; then through a portal. */
    private static String older(ServerLevel in) {
        Mob old = creature(in, EntityType.ZOMBIE.create(in));
        old.setNoAi(true);
        old.setNoGravity(true);
        in.addLegacyChunkEntities(Stream.of(old));
        float here = old.getMaxHealth();
        ServerLevel nether = in.getServer().getLevel(Level.NETHER);
        nether.getChunk(0, 0);
        Entity there = old.changeDimension(nether, new ITeleporter() {
            @Override
            public PortalInfo getPortalInfo(Entity e, ServerLevel to, Function<ServerLevel, PortalInfo> usual) { return new PortalInfo(new Vec3(8.5, 100, 8.5), Vec3.ZERO, 0, 0); }

            @Override
            public Entity placeEntity(Entity e, ServerLevel from, ServerLevel to, float yaw, Function<Boolean, Entity> put) { return put.apply(false); }
        });
        if (!(there instanceof LivingEntity beyond)) return "it didn't cross";
        String said = here + " health, " + beyond.getMaxHealth() + " beyond a portal";
        there.discard();
        return said;
    }

    // ------------------------------------------------------------------ as the world starts
    private static String ready = "not looked at";

    /** The server has started: for how many of its dimensions the mod under test has its table of creatures, before anything asks for it. */
    static void started(net.minecraft.server.MinecraftServer server) {
        try {
            java.lang.reflect.Field field = Class.forName("divine.scaling.Mobs").getDeclaredField("tables");
            field.setAccessible(true);
            Map<?, ?> tables = (Map<?, ?>) field.get(null);
            int has = 0, all = 0;
            for (var dim : server.levelKeys()) { all++; if (tables.containsKey(dim)) has++; }
            ready = has + " of " + all + " dimensions";
        } catch (ReflectiveOperationException | RuntimeException ex) { ready = "can't be read: " + ex; }
    }

    static String ready() { return "ready as the world started: " + ready; }
}
