package com.github.yimeng261.maidspell.compat.irons_spellbooks.client.renderer.entity;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 星之魔女法术特效共用的双面柔光与半透明发光渲染类型。
 * 用 LIGHTNING_TRANSPARENCY (SRC_ALPHA, ONE) 而不是 ADDITIVE_TRANSPARENCY (ONE, ONE)，
 * 这样贴图透明度和顶点透明度都能正确压低亮度，不会叠成一片白。
 */
final class AstralSpellRenderTypes extends RenderType {
    private static final Map<ResourceLocation, RenderType> SOFT_GLOW_CACHE = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, RenderType> TRANSLUCENT_CACHE = new ConcurrentHashMap<>();

    private AstralSpellRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode,
                                   int bufferSize, boolean affectsCrumbling, boolean sortOnUpload,
                                   Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }

    /** 按透明度加权的柔和叠加发光 (SRC_ALPHA, ONE)，遵从贴图与顶点透明度。 */
    static RenderType additiveGlow(ResourceLocation texture) {
        return SOFT_GLOW_CACHE.computeIfAbsent(texture, tex -> create(
                "maidspell_astral_soft_glow_" + tex.getPath().replace('/', '_'),
                DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new TextureStateShard(tex, false, false))
                        .setTransparencyState(LIGHTNING_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .createCompositeState(false)));
    }

    /** 法阵用的清晰双面半透明发光层 (SRC_ALPHA, ONE_MINUS_SRC_ALPHA)。 */
    static RenderType translucentEmissiveNoCull(ResourceLocation texture) {
        return TRANSLUCENT_CACHE.computeIfAbsent(texture, tex -> create(
                "maidspell_astral_translucent_" + tex.getPath().replace('/', '_'),
                DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new TextureStateShard(tex, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .createCompositeState(false)));
    }
}
