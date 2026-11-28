package com.github.yimeng261.maidspell.compat.irons_spellbooks.client.renderer.entity;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** Cutout opaque surface plus Z-offset additive glow avoids translucent sorting and Z-fighting. */
final class SupernovaBlackHoleRenderType extends RenderType {
    private static final ResourceLocation TEXTURE = new ResourceLocation(MaidSpellMod.MOD_ID,
            "textures/entity/companion_black_hole/supernova.png");
    static final RenderType SURFACE = RenderType.entityCutout(TEXTURE);
    static final RenderType GLOW = create("maidspell_supernova_black_hole_glow",
            DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_EYES_SHADER)
                    .setTextureState(new TextureStateShard(TEXTURE, false, false))
                    .setTransparencyState(ADDITIVE_TRANSPARENCY)
                    .setCullState(CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .createCompositeState(false));

    private SupernovaBlackHoleRenderType(String name, VertexFormat format, VertexFormat.Mode mode,
                                         int bufferSize, boolean affectsCrumbling, boolean sortOnUpload,
                                         Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }
}
