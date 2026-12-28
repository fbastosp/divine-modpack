package divine.tools.testkit.customportalapi;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import divine.tools.testkit.DivineTestkit;
import net.minecraft.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * Where Custom Portal API Reforged puts the portal a trip comes out of (/testkit arrivals NAME PLACES FRAME, in the
 * dimension of whoever asks): its own method, called as its trip calls it, for places picked at random at the height of a
 * portal built on the ground (y 70). Each arrival is then looked at: open sky in front of the portal or a cave, water
 * around it or dry land, and how long the server stood still while it was made.
 * <p>
 * Written for 1.0.2, by reflection (PortalPlacer.createDestinationPortal); without the library the command says so. Server
 * thread: it makes land and portals, in a test world only. Writes divine_testkit/arrivals-NAME.json.
 */
public final class Arrivals {
    private Arrivals() { }

    public static String measure(ServerLevel level, String name, int places, ResourceLocation frameId) {
        Method create;
        try {
            create = Class.forName("net.kyrptonaught.customportalapi.portal.PortalPlacer")
                    .getMethod("createDestinationPortal", ServerLevel.class, BlockPos.class, BlockState.class, Direction.Axis.class);
        } catch (ReflectiveOperationException | LinkageError ex) {
            return "the portal library isn't here, or isn't the version this was written for: " + ex;
        }
        Block frame = ForgeRegistries.BLOCKS.getValue(frameId);
        Random dice = new Random(20261228L);
        int dry = 0, water = 0, cave = 0;
        List<Double> times = new ArrayList<>();
        JsonArray list = new JsonArray();
        for (int i = 0; i < places; i++) {
            BlockPos from = new BlockPos(dice.nextInt(20001) - 10000, 70, dice.nextInt(20001) - 10000);
            long t0 = System.nanoTime();
            BlockPos corner;
            try {
                Optional<?> made = (Optional<?>) create.invoke(null, level, from, frame.defaultBlockState(), Direction.Axis.X);
                if (made.isEmpty()) { list.add(from.toShortString() + ": no portal"); continue; }
                corner = ((BlockUtil.FoundRectangle) made.get()).minCorner;
            } catch (ReflectiveOperationException ex) {
                return "the library's method failed: " + ex.getCause();
            }
            double ms = (System.nanoTime() - t0) / 1e6;
            times.add(ms);
            // two blocks out of the portal, on either side: does either see the sky; and the land around
            boolean sky = false;
            for (int side : new int[] { -2, 2 }) {
                BlockPos out = corner.offset(0, 0, side);
                if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, out.getX(), out.getZ()) <= out.getY() + 1) sky = true;
            }
            int wet = 0;
            for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
                int x = corner.getX() + dx, z = corner.getZ() + dz;
                if (!level.getBlockState(new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z)).getFluidState().isEmpty()) wet++;
            }
            String what;
            if (!sky) { what = "underground"; cave++; }
            else if (wet > 289 / 2) { what = "in the water"; water++; }
            else { what = "dry"; dry++; }
            list.add(String.format(Locale.ROOT, "from %s to %s: %s (water on %d of 289 columns around, %.1f s)", from.toShortString(), corner.toShortString(), what, wet, ms / 1000));
        }
        times.sort(null);
        JsonObject out = new JsonObject();
        out.addProperty("dimension", level.dimension().location().toString());
        out.add("arrivals", list);
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve(DivineTestkit.NAME);
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("arrivals-" + name + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(out), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return "could not write the arrivals: " + ex;
        }
        return String.format(Locale.ROOT, "%d arrivals in %s: %d on dry land under the sky, %d in the water, %d underground; the server stood still for %.1f s each time (median), %.1f at the longest",
                times.size(), level.dimension().location(), dry, water, cave, times.isEmpty() ? 0 : times.get(times.size() / 2) / 1000, times.isEmpty() ? 0 : times.get(times.size() - 1) / 1000);
    }
}
