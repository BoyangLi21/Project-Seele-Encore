package com.projectseele.world;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Baked, stationary furnishings. The range opens the furnace fitted into the floor below it. */
public final class ResidentialFixture extends HorizontalDirectionalBlock {
    public enum Kind implements StringRepresentable {
        STUCCO, SALMON, CONCRETE, TATAMI, WARD_WALL, WARD_FLOOR, WARD_SHADE, WARD_SUN, WARD_CEILING,
        WARD_DIAG0, WARD_DIAG1, WARD_DIAG2, RAKE0, RAKE1, RAKE2, BLADE, BALCONY, SLIDER, PAPER_SCREEN, BALCONY_POT, SUN_LOUNGER,
        DINING_CHAIR, DINING_LEFT, DINING_RIGHT, LOW_TABLE, SINK, HOB, RICE_COUNTER, DISHES,
        REI_SINK, REI_HOB, CUPBOARD, PLATE_RACK, FRIDGE, FREEZER_TOP, PEN_CABIN, TV, SIDEBOARD,
        WASHSTAND, TUB, WC, DESK, WARDROBE, FUTON_HEAD, FUTON_FOOT, CARTONS, CLUTTER, SHOES,
        WARD_BEDRAIL, WARD_STOOL, WARD_LAMP, WARD_OUTLETS, GLASSES, MEDICINE, REI_CHAIR, CURTAIN,
        REI_RAIL, BED_LAMP, BANDAGES, HANGER, TERRACE_EDGE, REI_PILLOW, REI_DUVET, WARD_PILLOW, WARD_DUVET,
        KITCHEN_TILES, HOOD, FLOOR_CUSHIONS, CLOSET_RAIL, VANITY, VANITY_CHAIR, FLAT_LAMP, WARD_SERVICE, VISITOR_SEAT, UTENSILS, DINING_VINYL, LOUNGE_CARPET, SLAB_FLOOR, WARD_LINING, DRESSER, LAB_BANDAGES, WARD_CORNER, WARD_DIFFUSER, WARD_LIGHT_WALL, WARD_COVE, WARD_PANEL, WARD_PANEL_SEAM, WARD_PANEL_CROSS, WARD_LOCKER, WARD_JUG_TABLE;
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    /** The ward 102 visitor seat model stands this far back from its cell centre (joinery.py, owner 12-10). */
    public static final double VISITOR_SEAT_BACK = 0.375;
    private final VoxelShape[][] shapes = new VoxelShape[Kind.values().length][4];

    public ResidentialFixture(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(KIND, Kind.STUCCO).setValue(FACING, Direction.NORTH));
        for (Kind kind : Kind.values()) {
            VoxelShape shape = geometry(kind);
            for (Direction facing : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                shapes[kind.ordinal()][facing.get2DDataValue()] = shape;
                VoxelShape[] next = {Shapes.empty()};
                shape.forAllBoxes((x,y,z,X,Y,Z) -> next[0] = Shapes.or(next[0], Shapes.box(1-Z,y,x,1-z,Y,X)));
                shape = next[0];
            }
        }
    }
    private static VoxelShape geometry(Kind kind) {
        return switch (kind) {
            case STUCCO, SALMON, CONCRETE, TATAMI, WARD_WALL, WARD_FLOOR, WARD_SHADE, WARD_SUN, WARD_CEILING,
                    WARD_DIAG0, WARD_DIAG1, WARD_DIAG2, TERRACE_EDGE, KITCHEN_TILES, DINING_VINYL, LOUNGE_CARPET, SLAB_FLOOR -> Shapes.block();
            case BLADE, RAKE0, RAKE1, RAKE2 -> box(5.8,0,kind==Kind.RAKE2?10:kind==Kind.RAKE1?5:0,10.2,16,16);
            case BALCONY -> box(0,0,3.6,16,12.6,8.4);
            case SLIDER -> Shapes.or(box(0,0,6,1.2,16,8), box(14.8,0,6,16,16,8), box(0,15,6,16,16,8));
            case PAPER_SCREEN -> box(0,0,6.4,16,16,8);
            case WARD_PANEL, WARD_PANEL_SEAM, WARD_PANEL_CROSS -> Shapes.block();
            case WARD_DIFFUSER -> box(0,12,0,16,16,16);
            case WARD_LOCKER -> box(1,0,3,15,29,15);
            case WARD_JUG_TABLE -> box(8,0,2,16,12.5,14);
            case WARD_LIGHT_WALL, WARD_COVE, WARD_LINING -> box(0,0,14,16,16,16);
            case WARD_CORNER -> Shapes.or(box(0,0,14,16,16,16), box(14,0,0,16,16,14));
            case CURTAIN -> box(0,0,9.4,16,16,12);
            case BED_LAMP, HANGER, REI_PILLOW -> box(4,11,4,13,16,14);
            case REI_DUVET, WARD_PILLOW, WARD_DUVET -> Shapes.empty();
            case WARD_LAMP -> box(0,14.1,0,16,16,16);
            case CUPBOARD, PLATE_RACK, HOOD -> box(0,5.3,3,16,16,16);
            case UTENSILS -> box(2,8,13,14,14,16);
            case CLOSET_RAIL -> box(1,0,5,15,13,16);
            case FLAT_LAMP -> box(4,14.7,4,12,16,12);
            case FLOOR_CUSHIONS -> box(3,0,3,13,1,13);
            case WARD_SERVICE, WARD_OUTLETS -> box(1,7,14.5,15,10,16);
            case REI_RAIL, WARD_BEDRAIL -> box(1,0,12,15,14,14);
            case FUTON_HEAD, FUTON_FOOT, CLUTTER, SHOES, BANDAGES, LAB_BANDAGES -> box(1,0,1,15,2.5,15);
            case VANITY_CHAIR, DINING_CHAIR, REI_CHAIR, WARD_STOOL -> box(3,0,3,13,7.5,13);
            case VISITOR_SEAT -> box(3,0,3+16*VISITOR_SEAT_BACK,13,7.5,16);
            case LOW_TABLE, SUN_LOUNGER, WC, TUB, CARTONS -> box(1,0,1,15,6,15);
            case MEDICINE, FRIDGE, FREEZER_TOP, PEN_CABIN, WARDROBE -> box(.6,0,1,15.4,15.5,16);
            case BALCONY_POT -> box(5,0,5,11,7,11);
            case VANITY, GLASSES, DRESSER, DESK, DINING_LEFT, DINING_RIGHT, SINK, HOB, RICE_COUNTER, DISHES, REI_SINK, REI_HOB,
                    SIDEBOARD, WASHSTAND, TV -> box(.3,0,1,15.7,11.5,15.8);
        };
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING,KIND); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite()); }
    @Override public BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING,r.rotate(s.getValue(FACING))); }
    @Override public BlockState mirror(BlockState s, Mirror m) { return rotate(s,m.getRotation(s.getValue(FACING))); }
    @Override public VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes[s.getValue(KIND).ordinal()][s.getValue(FACING).get2DDataValue()];
    }
    @Override public VoxelShape getOcclusionShape(BlockState s, BlockGetter level, BlockPos pos) {
        VoxelShape shape=shapes[s.getValue(KIND).ordinal()][Direction.NORTH.get2DDataValue()];
        return shape==Shapes.block() ? Shapes.block() : Shapes.empty();
    }
    public static boolean isChair(BlockState state) {
        return state.getBlock() instanceof ResidentialFixture && switch (state.getValue(KIND)) {
            case DINING_CHAIR, VANITY_CHAIR, REI_CHAIR, WARD_STOOL, VISITOR_SEAT -> true;
            default -> false;
        };
    }
    @Override public InteractionResult use(BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        Kind k=s.getValue(KIND);
        if (k==Kind.HOB || k==Kind.REI_HOB) {
            var menu=level.getBlockState(pos.below()).getMenuProvider(level,pos.below());
            if (menu!=null) {
                if (!level.isClientSide) player.openMenu(menu);
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        if (k==Kind.VISITOR_SEAT) {
            Direction back=s.getValue(FACING).getOpposite();
            return NervOfficeChairBlock.sit(level, pos, player, s.getValue(FACING).toYRot(), 0.035,
                    back.getStepX()*VISITOR_SEAT_BACK, back.getStepZ()*VISITOR_SEAT_BACK);
        }
        if (isChair(s)) return NervOfficeChairBlock.sit(level, pos, player, s.getValue(FACING), 0.035);
        return InteractionResult.PASS;
    }
}
