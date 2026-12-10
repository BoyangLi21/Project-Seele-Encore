package com.projectseele.world;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Static architecture. Chunk meshing renders each tile; the same authored walls and steps define collisions. */
public final class Comfort17StructureBlock extends Block {
    public static final IntegerProperty TILE = IntegerProperty.create("tile", 0, 511);

    public Comfort17StructureBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TILE, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TILE);
    }

    @Override public net.minecraft.world.InteractionResult use(BlockState state, net.minecraft.world.level.Level level,
            BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
            net.minecraft.world.phys.BlockHitResult hit) {
        if (level.getBlockState(pos.below()).getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock) {
            if (!level.isClientSide) player.openMenu(level.getBlockState(pos.below()).getMenuProvider(level,pos.below()));
            return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
        }
        return net.minecraft.world.InteractionResult.PASS;
    }

    static VoxelShape shapeAt(BlockPos pos) {
        return Geometry.at(pos);
    }

    @Override public RenderShape getRenderShape(BlockState state) {
        return state.getValue(TILE) == 0 ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Geometry.at(pos);
    }

    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    // Read once on first use. Map coordinates may be negative in X. Quantised extents use 1/32 block.
    private static final class Geometry {
        static final int[] origin = new int[3], size = new int[3];
        static final short[] cells;
        static final VoxelShape[] shapes;
        static {
            var data = Comfort17StructureBlock.class.getResourceAsStream("/data/projectseele/geometry/comfort17.bin.gz");
            if (data == null) throw new IllegalStateException("Missing Comfort 17 geometry");
            try (var in = new DataInputStream(new GZIPInputStream(data))) {
                if (in.readInt() != 0x43313701) throw new IOException("Unknown Comfort 17 format");
                for (int i = 0; i < 3; i++) origin[i] = in.readInt();
                for (int i = 0; i < 3; i++) size[i] = in.readUnsignedByte();
                shapes = new VoxelShape[in.readUnsignedShort()];
                for (int i = 0; i < shapes.length; i++) {
                    var shape = Shapes.empty();
                    for (int j = in.readUnsignedShort(); j > 0; j--) {
                        var box = Shapes.box(in.readUnsignedByte()/32.,in.readUnsignedByte()/32.,in.readUnsignedByte()/32.,
                                in.readUnsignedByte()/32.,in.readUnsignedByte()/32.,in.readUnsignedByte()/32.);
                        shape = Shapes.or(shape, box);
                    }
                    shapes[i] = shape;
                }
                cells = new short[size[0]*size[1]*size[2]];
                for (int n = in.readInt(); n > 0; n--)
                    cells[(in.readUnsignedByte()*size[1]+in.readUnsignedByte())*size[2]+in.readUnsignedByte()] = in.readShort();
            } catch (IOException e) { throw new ExceptionInInitializerError(e); }
        }
        static VoxelShape at(BlockPos pos) {
            int x=pos.getX()-origin[0], y=pos.getY()-origin[1], z=pos.getZ()-origin[2];
            if (x<0 || y<0 || z<0 || x>=size[0] || y>=size[1] || z>=size[2]) return Shapes.empty();
            return shapes[Short.toUnsignedInt(cells[(x*size[1]+y)*size[2]+z])];
        }
    }
}
