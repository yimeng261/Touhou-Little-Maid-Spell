package com.github.yimeng261.maidspell.client;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.network.NetworkHandler;
import com.github.yimeng261.maidspell.network.message.RetreatTransitionAckMessage;
import com.github.yimeng261.maidspell.network.message.RetreatTransitionMessage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = MaidSpellMod.MOD_ID, value = Dist.CLIENT)
public final class RetreatTransitionClient {
    private static final int COVER_AFTER_MS = 2200;
    private static final int HOLD_MS = 500;
    private static final int REVEAL_MS = 800;
    private static final int CHUNK_COMPILED_FALLBACK_MS = 2500;
    private static final int MAX_COVER_MS = 35000;
    private static Playback active;

    private RetreatTransitionClient() {
    }

    private static final class Playback {
        private final UUID token;
        private final ResourceLocation target;
        private final long startedAt = Util.getMillis();
        private long coveredAt = -1;
        private long revealedAt = -1;
        private boolean reportedReady;
        private boolean mayReveal;

        private Playback(UUID token, ResourceLocation target) {
            this.token = token;
            this.target = target;
        }
    }

    public static void receive(RetreatTransitionMessage message) {
        if (message.stage() == RetreatTransitionMessage.Stage.BEGIN && message.target() != null) {
            active = new Playback(message.token(), message.target());
        } else if (active != null && active.token.equals(message.token())) {
            if (message.stage() == RetreatTransitionMessage.Stage.REVEAL) {
                active.mayReveal = true;
            } else if (message.stage() == RetreatTransitionMessage.Stage.CANCEL) {
                active = null;
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        active = null;
    }

    // Render after the HUD and the current screen, including the vanilla terrain-loading screen.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        Playback playback = active;
        if (event.phase != TickEvent.Phase.END || playback == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        ResourceLocation dimension = minecraft.level.dimension().location();
        if (!dimension.equals(Level.OVERWORLD.location()) && !dimension.equals(playback.target)) {
            active = null;
            return;
        }

        long now = Util.getMillis();
        if (playback.coveredAt < 0 && now - playback.startedAt < COVER_AFTER_MS && !dimension.equals(playback.target)) {
            draw(minecraft, (now - playback.startedAt) / 1000.0);
            return;
        }
        if (playback.coveredAt < 0) {
            draw(minecraft, COVER_AFTER_MS / 1000.0);
            playback.coveredAt = now;
            acknowledge(playback, RetreatTransitionAckMessage.Stage.COVERED);
            return;
        }

        long coveredFor = now - playback.coveredAt;
        if (playback.revealedAt < 0 && coveredFor >= HOLD_MS) {
            if (coveredFor >= MAX_COVER_MS) {
                active = null;
                return;
            }
            if (dimension.equals(playback.target) && terrainReady(minecraft, coveredFor)) {
                if (playback.mayReveal) {
                    playback.revealedAt = now;
                } else if (!playback.reportedReady) {
                    playback.reportedReady = true;
                    acknowledge(playback, RetreatTransitionAckMessage.Stage.TERRAIN_READY);
                }
            }
        }
        if (playback.revealedAt < 0) {
            // Hold the final opaque frame while terrain is still streaming in.
            draw(minecraft, (COVER_AFTER_MS + Math.min(coveredFor, HOLD_MS)) / 1000.0);
        } else {
            long revealedFor = now - playback.revealedAt;
            if (revealedFor >= REVEAL_MS) {
                active = null;
            } else {
                draw(minecraft, (COVER_AFTER_MS + HOLD_MS + revealedFor) / 1000.0);
            }
        }
    }

    private static void acknowledge(Playback playback, RetreatTransitionAckMessage.Stage stage) {
        NetworkHandler.CHANNEL.sendToServer(new RetreatTransitionAckMessage(playback.token, stage));
    }

    private static boolean terrainReady(Minecraft minecraft, long coveredFor) {
        if (minecraft.screen instanceof ReceivingLevelScreen) {
            return false;
        }
        BlockPos position = minecraft.player.blockPosition();
        if (minecraft.level.isOutsideBuildHeight(position.getY())) {
            return true;
        }
        if (minecraft.levelRenderer.isChunkCompiled(position)) {
            return true;
        }
        // Sodium/Embeddium may bypass vanilla LevelRenderer#isChunkCompiled; once the destination
        // chunk has arrived on the client, avoid stalling on a black screen for MAX_COVER_MS.
        return coveredFor >= CHUNK_COMPILED_FALLBACK_MS
                && minecraft.level.getChunkSource().hasChunk(position.getX() >> 4, position.getZ() >> 4);
    }

    private static void draw(Minecraft minecraft, double time) {
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        // Cover any aspect ratio with a centered crop, keeping the pixel art in proportion.
        float scale = Math.max((float) width / RetreatTransitionArt.WIDTH, (float) height / RetreatTransitionArt.HEIGHT);
        GuiGraphics graphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());

        var shader = RenderSystem.getShader();
        int texture0 = RenderSystem.getShaderTexture(0);
        int texture1 = RenderSystem.getShaderTexture(1);
        int texture2 = RenderSystem.getShaderTexture(2);
        int texture3 = RenderSystem.getShaderTexture(3);
        float[] shaderColor = RenderSystem.getShaderColor().clone();
        boolean blending = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
        boolean depthTest = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
        PoseStack modelView = RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        modelView.pushPose();
        try {
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, width, height, 0, -1, 1), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.setIdentity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            graphics.pose().translate((width - RetreatTransitionArt.WIDTH * scale) / 2,
                    (height - RetreatTransitionArt.HEIGHT * scale) / 2, 0);
            graphics.pose().scale(scale, scale, 1);
            RetreatTransitionArt.draw(graphics, time);
        } finally {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, texture0);
            RenderSystem.setShaderTexture(1, texture1);
            RenderSystem.setShaderTexture(2, texture2);
            RenderSystem.setShaderTexture(3, texture3);
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
            if (!blending) {
                RenderSystem.disableBlend();
            }
            if (depthTest) {
                RenderSystem.enableDepthTest();
            }
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
        }
    }
}
