package com.github.yimeng261.maidspell.compat.irons_spellbooks.client.renderer.entity;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared double-sided soft-glow and translucent-emissive render types for Star Witch spell VFX.
 * Uses LIGHTNING_TRANSPARENCY (SRC_ALPHA, ONE) instead of ADDITIVE_TRANSPARENCY (ONE, ONE)
 * so both texture alpha and vertex alpha properly attenuate brightness without blowing out to white.
 */
final class AstralSpellRenderTypes extends RenderType {
    private static final Map<ResourceLocation, RenderType> SOFT_GLOW_CACHE = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, RenderType> TRANSLUCENT_CACHE = new ConcurrentHashMap<>();

    private AstralSpellRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode,
                                   int bufferSize, boolean affectsCrumbling, boolean sortOnUpload,
                                   Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }

    /** Soft alpha-weighted additive glow (SRC_ALPHA, ONE) that respects texture and vertex alpha. */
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

    /** Crisp double-sided translucent emissive layer (SRC_ALPHA, ONE_MINUS_SRC_ALPHA) for magic seals. */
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
