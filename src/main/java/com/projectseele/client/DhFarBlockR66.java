package com.projectseele.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TallFlowerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;

/** How Distant Horizons draws a few kinds of block, so the far view matches the real chunks beside it. */
public interface DhFarBlockR66
{
    /** Whether the block stands in the far view as a block of its own. */
    boolean projectSeele$solidFromAfar();

    int projectSeele$opacityFromAfar();

    /**
     * Layers of a few pixels: DH draws whatever has a collision box as a full block, which put a white wall one block high
     * along every road (the pavement is a two-pixel slope on top of it). It colours the block below instead, as with grass.
     */
    static boolean thin(BlockState state)
    {
        var block = state.getBlock();
        if (!(block instanceof CarpetBlock || block instanceof SnowLayerBlock))
        {
            var id = ForgeRegistries.BLOCKS.getKey(block);
            if (id == null || !id.getNamespace().equals("trafficcraft") || !id.getPath().contains("slope")) return false;
        }
        var shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) <= 0.26;
    }

    /** DH's colour for the block (ARGB), changed where its first texture alone gives another one than the block shows. */
    static int color(BlockState state, int color)
    {
        var block = state.getBlock();
        // Between the stalks one sees the shade under them; DH spreads the stalks' colour over the whole field.
        if (block instanceof CropBlock) return mix(color, color & 0xff000000, 0.2F);
        // A flower is a few pixels over the grass; DH gave it the whole block, a field of them blue squares.
        if (block instanceof FlowerBlock || block instanceof TallFlowerBlock) return mix(color, 0x72864a, 0.75F);
        var id = ForgeRegistries.BLOCKS.getKey(block);
        if (id == null || !id.getNamespace().equals("trafficcraft") || !id.getPath().contains("_pattern_")) return color;
        // A painted road is the asphalt's texture with the paint as a second, tinted one over it (zebra crossings, lines).
        var minecraft = Minecraft.getInstance();
        var model = minecraft.getBlockRenderer().getBlockModel(state);
        for (Direction side : new Direction[] {Direction.UP, null})
            for (BakedQuad quad : model.getQuads(state, side, RandomSource.create(0), ModelData.EMPTY, null))
            {
                if (!quad.isTinted() || quad.getDirection() != Direction.UP) continue;
                int tint = minecraft.getBlockColors().getColor(state, null, null, quad.getTintIndex());
                // The paint's colour is in the block entity, which DH does not keep: white, as most of it is.
                return paint(quad.getSprite(), tint == -1 || tint == 0 ? 0xffffff : tint, color);
            }
        return color;
    }

    private static int paint(TextureAtlasSprite sprite, int tint, int color)
    {
        int width = sprite.contents().width(), height = sprite.contents().height();
        double red = 0, green = 0, blue = 0, cover = 0;
        for (int v = 0; v < height; v++)
            for (int u = 0; u < width; u++)
            {
                int pixel = sprite.getPixelRGBA(0, u, v), alpha = pixel >>> 24;
                if (alpha < 26) continue;  // the cutout the road is drawn with
                red += linear(pixel & 255);
                green += linear(pixel >> 8 & 255);
                blue += linear(pixel >> 16 & 255);
                cover++;
            }
        if (cover == 0) return color;
        int paint = 0xff000000
                | srgb(red / cover * linear(tint >> 16 & 255)) << 16
                | srgb(green / cover * linear(tint >> 8 & 255)) << 8
                | srgb(blue / cover * linear(tint & 255));
        // From afar the real road's cutout mipmaps fill the gaps between the stripes.
        return mix(color, paint, (float)Math.min(1, 1.6 * cover / (width * height)));
    }

    /** {@code part} of the second colour in the first, in linear light; the first one's alpha stays. */
    private static int mix(int color, int other, float part)
    {
        int mixed = color & 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8)
            mixed |= srgb(linear(color >> shift & 255) * (1 - part) + linear(other >> shift & 255) * part) << shift;
        return mixed;
    }

    private static double linear(int channel)
    {
        return Math.pow(channel / 255.0, 2.2);
    }

    private static int srgb(double light)
    {
        return (int)Math.round(Math.pow(Math.min(1, Math.max(0, light)), 1 / 2.2) * 255);
    }
}
