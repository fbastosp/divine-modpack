package divine.worldgen.portal;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.Portals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * What fills the frame of a copy's portal (D-092): the nether portal's block again, one for every copy. It holds nothing of
 * its own: which copy it leads to and its colour follow from the block its frame is made of (Portals), so copies can come
 * and go with the settings without a block of theirs in the world.
 * <p>
 * It behaves as the nether portal does: it goes out when its frame is broken, can't be pushed or picked, no water flows
 * into it (vanilla names its own portal in the water's code; a block that says it takes no liquid gets the same), and it
 * takes nobody who rides or is ridden. Standing in it is a trip (Trips) on the server; on a player's own game it is the client's part,
 * reached only through {@link OnClient}, which no dedicated server ever sets (C-01).
 */
public final class CopyPortalBlock extends Block implements LiquidBlockContainer {
    /** This mod's blocks (C-11): the one every copy's portal is made of. */
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, DivineWorldgen.MOD_ID);
    public static final RegistryObject<CopyPortalBlock> BLOCK = BLOCKS.register("copy_portal", CopyPortalBlock::new);

    /** The game's own property for a portal's direction, so vanilla's portal code reads this block too. */
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    private static final VoxelShape ALONG_X = Block.box(0, 0, 6, 16, 16, 10), ALONG_Z = Block.box(6, 0, 0, 10, 16, 16);

    /** What a player's own game does with the portal. */
    public interface OnClient {
        /** Something stands in the portal, seen from this player's game. */
        void inside(Entity entity, BlockPos pos);

        /** A speck drifts at this place, this fast. */
        void speck(Level level, BlockPos pos, double x, double y, double z, double dx, double dy, double dz);
    }

    private static volatile OnClient client;

    /** Set once at start-up by a player's game (client/PortalClient). */
    public static void onClient(OnClient c) { client = c; }

    public CopyPortalBlock() {
        super(BlockBehaviour.Properties.of().noCollission().strength(-1.0F).sound(SoundType.GLASS).lightLevel(s -> 11).pushReaction(PushReaction.BLOCK).noLootTable());
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X));
    }

    static BlockState state(Direction.Axis axis) { return BLOCK.get().defaultBlockState().setValue(AXIS, axis); }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS); }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(AXIS) == Direction.Axis.Z ? ALONG_Z : ALONG_X;
    }

    /** Goes out when its frame no longer stands. Asked only when something beside it in the frame's plane changed, as in vanilla. */
    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos at) {
        Direction.Axis axis = state.getValue(AXIS);
        boolean beside = side.getAxis().isVertical() || side.getAxis() == axis;
        if (!beside || neighbour.is(this)) return state;
        Portals.Kind kind = Portals.around(level, pos, axis);
        Opening o = kind == null ? null : Opening.at(level, pos, axis, kind.frame());
        return o != null && o.whole() ? state : Blocks.AIR.defaultBlockState();
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!entity.canChangeDimensions()) return; // riding or ridden: as at the nether portal
        if (level instanceof ServerLevel server) { Trips.inside(server, pos, state.getValue(AXIS), entity); return; }
        OnClient c = client;
        if (c != null) c.inside(entity, pos);
    }

    /** The hum and the specks of the nether portal (only ever called on a player's game). */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(100) == 0)
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.PORTAL_AMBIENT, SoundSource.BLOCKS, 0.5F, random.nextFloat() * 0.4F + 0.8F, false);
        OnClient c = client;
        if (c == null) return;
        boolean alongX = state.getValue(AXIS) == Direction.Axis.X;
        for (int i = 0; i < 4; i++) {
            int side = random.nextInt(2) * 2 - 1;
            double along = random.nextDouble(), out = 0.5 + 0.25 * side, up = random.nextDouble();
            double dAlong = (random.nextFloat() - 0.5) * 0.5, dUp = (random.nextFloat() - 0.5) * 0.5, dOut = random.nextFloat() * 2.0F * side;
            c.speck(level, pos, pos.getX() + (alongX ? along : out), pos.getY() + up, pos.getZ() + (alongX ? out : along),
                    alongX ? dAlong : dOut, dUp, alongX ? dOut : dAlong);
        }
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) { return ItemStack.EMPTY; }

    @Override
    public BlockState rotate(BlockState state, Rotation turn) {
        if (turn != Rotation.CLOCKWISE_90 && turn != Rotation.COUNTERCLOCKWISE_90) return state;
        return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
    }

    // no liquid flows into it
    @Override
    public boolean canPlaceLiquid(BlockGetter level, BlockPos pos, BlockState state, Fluid fluid) { return false; }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) { return false; }
}
