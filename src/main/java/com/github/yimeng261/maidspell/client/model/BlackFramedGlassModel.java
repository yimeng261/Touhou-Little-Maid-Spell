package com.github.yimeng261.maidspell.client.model;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.block.MaidSpellBlocks;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = MaidSpellMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BlackFramedGlassModel extends BakedModelWrapper<BakedModel> {
    private static final Direction[] FACES = Direction.values();
    private static final int EDGE_COUNT = 4;
    private static final int CORNER_COUNT = 4;
    private static final ModelProperty<int[]> FRAME_MASKS = new ModelProperty<>();

    // Sprite coordinates. Edges run clockwise from the top; each corner follows its edge.
    private static final Rect[] FRAME_PARTS = {
        new Rect(1, 0, 15, 1), new Rect(15, 1, 16, 15),
        new Rect(1, 15, 15, 16), new Rect(0, 1, 1, 15),
        new Rect(15, 0, 16, 1), new Rect(15, 15, 16, 16),
        new Rect(0, 15, 1, 16), new Rect(0, 0, 1, 1)
    };

    private final Map<Direction, List<List<BakedQuad>>> quadsByFace = new EnumMap<>(Direction.class);

    private BlackFramedGlassModel(BakedModel original, ModelResourceLocation location) {
        super(original);
        FaceBakery bakery = new FaceBakery();
        TextureAtlasSprite sprite = original.getParticleIcon();
        for (Direction face : FACES) {
            FaceAxes axes = FaceAxes.forFace(face);
            List<BakedQuad> parts = new ArrayList<>(FRAME_PARTS.length);
            for (Rect rect : FRAME_PARTS) {
                parts.add(rect.bake(bakery, sprite, face, axes, location));
            }

            List<List<BakedQuad>> variants = new ArrayList<>(1 << FRAME_PARTS.length);
            for (int mask = 0; mask < 1 << FRAME_PARTS.length; mask++) {
                List<BakedQuad> quads = new ArrayList<>(FRAME_PARTS.length);
                for (int part = 0; part < FRAME_PARTS.length; part++) {
                    if ((mask & (1 << part)) != 0) {
                        quads.add(parts.get(part));
                    }
                }
                variants.add(List.copyOf(quads));
            }
            quadsByFace.put(face, List.copyOf(variants));
        }
    }

    @SubscribeEvent
    public static void onModelBake(ModelEvent.ModifyBakingResult event) {
        ModelResourceLocation location = BlockModelShaper.stateToModelLocation(
            MaidSpellBlocks.BLACK_FRAMED_GLASS.get().defaultBlockState());
        event.getModels().computeIfPresent(location, (id, original) -> new BlackFramedGlassModel(original, location));
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos,
                                           @NotNull BlockState state, @NotNull ModelData data) {
        Block glass = state.getBlock();
        int[] masks = new int[FACES.length];
        for (Direction face : FACES) {
            if (!level.getBlockState(pos.relative(face)).is(glass)) {
                masks[face.ordinal()] = frameMask(level, pos, glass, face);
            }
        }
        return super.getModelData(level, pos, state, data).derive().with(FRAME_MASKS, masks).build();
    }

    private static int frameMask(BlockAndTintGetter level, BlockPos pos, Block glass, Direction face) {
        FaceAxes axes = FaceAxes.forFace(face);
        int mask = 0;
        for (int edge = 0; edge < EDGE_COUNT; edge++) {
            if (!hasExposedGlass(level, pos.relative(axes.edge(edge)), glass, face)) {
                mask |= 1 << edge;
            }
        }
        for (int corner = 0; corner < CORNER_COUNT; corner++) {
            int next = (corner + 1) % EDGE_COUNT;
            // A corner fills the end of a visible edge or outlines a missing diagonal in an otherwise joined face.
            if ((mask & ((1 << corner) | (1 << next))) != 0
                || !hasExposedGlass(level, pos.relative(axes.edge(corner)).relative(axes.edge(next)), glass, face)) {
                mask |= 1 << (EDGE_COUNT + corner);
            }
        }
        return mask;
    }

    private static boolean hasExposedGlass(BlockAndTintGetter level, BlockPos pos, Block glass, Direction face) {
        return level.getBlockState(pos).is(glass) && !level.getBlockState(pos.relative(face)).is(glass);
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
                                            @NotNull RandomSource random, @NotNull ModelData data,
                                            @Nullable RenderType renderType) {
        int[] masks = data.get(FRAME_MASKS);
        if (masks == null || side == null) {
            return super.getQuads(state, side, random, data, renderType);
        }
        return quadsByFace.get(side).get(masks[side.ordinal()]);
    }

    private record FaceAxes(Direction right, Direction down) {
        // Match BlockElement's vanilla UV orientation on each side of the cube.
        private static final Map<Direction, FaceAxes> BY_FACE = Map.of(
            Direction.DOWN, new FaceAxes(Direction.EAST, Direction.NORTH),
            Direction.UP, new FaceAxes(Direction.EAST, Direction.SOUTH),
            Direction.NORTH, new FaceAxes(Direction.WEST, Direction.DOWN),
            Direction.SOUTH, new FaceAxes(Direction.EAST, Direction.DOWN),
            Direction.WEST, new FaceAxes(Direction.SOUTH, Direction.DOWN),
            Direction.EAST, new FaceAxes(Direction.NORTH, Direction.DOWN)
        );

        private static FaceAxes forFace(Direction face) {
            return BY_FACE.get(face);
        }

        private Direction edge(int index) {
            return switch (index) {
                case 0 -> down.getOpposite();
                case 1 -> right;
                case 2 -> down;
                case 3 -> right.getOpposite();
                default -> throw new IllegalArgumentException("Invalid edge index " + index);
            };
        }
    }

    private record Rect(int left, int top, int right, int bottom) {
        private BakedQuad bake(FaceBakery bakery, TextureAtlasSprite sprite, Direction face,
                               FaceAxes axes, ModelResourceLocation location) {
            Vector3f from = new Vector3f();
            Vector3f to = new Vector3f(16);
            setBounds(from, to, axes.right(), left, right);
            setBounds(from, to, axes.down(), top, bottom);
            BlockFaceUV uv = new BlockFaceUV(new float[]{left, top, right, bottom}, 0);
            BlockElementFace elementFace = new BlockElementFace(face, -1, "#all", uv);
            return bakery.bakeQuad(from, to, elementFace, sprite, face, BlockModelRotation.X0_Y0, null, true, location);
        }

        private static void setBounds(Vector3f from, Vector3f to, Direction axis, int min, int max) {
            int component = axis.getAxis().ordinal();
            boolean forward = axis.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            from.setComponent(component, forward ? min : 16 - max);
            to.setComponent(component, forward ? max : 16 - min);
        }
    }
}
