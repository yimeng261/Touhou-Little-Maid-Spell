package com.github.yimeng261.maidspell.compat.irons_spellbooks.client.renderer.entity;

import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.render.built.GeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.render.built.GeoModel;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.client.animation.PalmBlackHoleReleasePose;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.client.animation.PalmBlackHoleRippleAlignment;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.PalmBlackHoleLocatorPose;
import com.google.gson.JsonParser;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PalmBlackHoleRenderingFixTest {
    @Test
    void clippedDiskQuadsHaveNoZeroLengthEdgesAndPreserveUvMapping() throws Exception {
        Path modelPath = Path.of(System.getProperty("maidspell.projectDir"),
                "src/main/resources/assets/touhou_little_maid_spell/geo/supernova_black_hole.geo.json");
        Model raw = JsonUtil.GEO_GSON.fromJson(
                JsonParser.parseString(Files.readString(modelPath, StandardCharsets.UTF_8)), Model.class);
        BakedGeoModel model = BakedModelFactory.getForNamespace("touhou_little_maid_spell")
                .constructGeoModel(GeometryTree.fromModel(raw));

        var diskBones = new ArrayList<software.bernie.geckolib.cache.object.GeoBone>();
        collect(model.getBone("blackholeclaub").orElseThrow(), diskBones);
        int clippedTiles = 0;
        for (var bone : diskBones) {
            for (var cube : bone.getCubes()) {
                clippedTiles++;
                var clipped = SupernovaBlackHoleDiskMesh.clip(cube,
                        bone.getPivotX() / 16, bone.getPivotZ() / 16);
                assertTrue(clipped.quads().length > 0, bone.getName());
                for (GeoQuad quad : clipped.quads()) {
                    GeoVertex[] verts = quad.vertices();
                    assertEquals(4, verts.length);
                    for (int i = 0; i < 4; i++) {
                        float edgeLen = verts[i].position().distance(verts[(i + 1) % 4].position());
                        assertTrue(edgeLen > 1.0E-5F, bone.getName() + " degenerate edge " + i);
                    }
                    GeoVertex[] source = cube.quads()[quad.direction() == Direction.UP ? 4 : 5].vertices();
                    Vector3f edgeU = new Vector3f(source[1].position()).sub(source[0].position());
                    Vector3f edgeV = new Vector3f(source[3].position()).sub(source[0].position());
                    for (GeoVertex vertex : verts) {
                        Vector3f offset = new Vector3f(vertex.position()).sub(source[0].position());
                        float u = offset.dot(edgeU) / edgeU.lengthSquared();
                        float v = offset.dot(edgeV) / edgeV.lengthSquared();
                        assertEquals(source[0].texU() + u * (source[1].texU() - source[0].texU())
                                + v * (source[3].texU() - source[0].texU()), vertex.texU(), 1.0E-5F);
                        assertEquals(source[0].texV() + u * (source[1].texV() - source[0].texV())
                                + v * (source[3].texV() - source[0].texV()), vertex.texV(), 1.0E-5F);
                    }
                }
            }
        }
        assertEquals(64, clippedTiles);
    }

    @Test
    void releasePoseRejectsUndersizedLaggingOrOvershotScaleSnapshots() {
        float expected = PalmBlackHoleLocatorPose.expectedTopWorldScale();
        assertEquals(1.4F, expected, 1.0E-4F);
        assertTrue(new PalmBlackHoleReleasePose(259.5F, new Vector3d(), new Matrix4f().scale(expected))
                .isNearRelease(expected));
        assertFalse(new PalmBlackHoleReleasePose(259.5F, new Vector3d(), new Matrix4f().scale(0.5F))
                .isNearRelease(expected));
        assertFalse(new PalmBlackHoleReleasePose(259.5F, new Vector3d(), new Matrix4f().scale(expected * 1.5F))
                .isNearRelease(expected));
    }

    @Test
    void rippleAlignmentTracksAllThreeAxesThroughReleaseTail() {
        GeoBone locator = new GeoBone(List.of(), "Blackhole", new Vector3f(), new Vector3f(), null,
                false, null, false, false);
        GeoBone hand = new GeoBone(List.of(locator), "LeftHand", new Vector3f(), new Vector3f(), null,
                false, null, false, false);
        locator.setParent(hand);
        GeoBone r1 = new GeoBone(List.of(), "heobo-z", new Vector3f(1.45F, 18.8F, 2.05F), new Vector3f(), null,
                false, null, false, false);
        GeoBone r2 = new GeoBone(List.of(), "heobo-z2", new Vector3f(1.45F, 18.8F, 2.05F), new Vector3f(), null,
                false, null, false, false);
        AnimatedGeoModel model = new AnimatedGeoModel(new GeoModel(List.of(hand, r1, r2), null));
        model.bones().get("LeftHand").setPosition(-4.0F, 180.0F, -6.0F);

        // At age 275 (during 13.0s-13.83s ripple tail), alignment must remain active across X, Y and Z.
        PalmBlackHoleRippleAlignment.align(model, 275.0F);
        for (String name : List.of("heobo-z", "heobo-z2")) {
            var ripple = model.bones().get(name);
            // TLM applies -positionX + pivotX for X, +positionY + pivotY for Y, +positionZ + pivotZ for Z.
            assertEquals(4.0F, -ripple.getPositionX() + ripple.getPivotX(), 1.0E-4F);
            assertEquals(180.0F, ripple.getPositionY() + ripple.getPivotY(), 1.0E-4F);
            assertEquals(-6.0F, ripple.getPositionZ() + ripple.getPivotZ(), 1.0E-4F);
        }
    }

    private static void collect(software.bernie.geckolib.cache.object.GeoBone bone,
                                List<software.bernie.geckolib.cache.object.GeoBone> out) {
        out.add(bone);
        for (var child : bone.getChildBones()) {
            collect(child, out);
        }
    }
}
