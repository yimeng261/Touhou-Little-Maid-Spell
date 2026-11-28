package com.github.yimeng261.maidspell.compat.touhou_little_maid;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TouhouLittleMaidModelPackInstallerTest {
    private static Path bundledPackDir() {
        return Path.of(System.getProperty("maidspell.projectDir"),
                "src/main/resources/assets/touhou_little_maid_spell/tlm_custom_pack",
                TouhouLittleMaidModelPackInstaller.PACK_NAME);
    }

    @Test
    void packManifestMatchesBundledResourcesExactly() throws IOException {
        Path packDir = bundledPackDir();
        assertTrue(Files.isDirectory(packDir), "Missing bundled pack dir: " + packDir);

        Set<String> onDisk = new TreeSet<>();
        try (Stream<Path> stream = Files.walk(packDir)) {
            stream.filter(Files::isRegularFile).forEach(file ->
                    onDisk.add(packDir.relativize(file).toString().replace('\\', '/')));
        }

        Set<String> inManifest = new TreeSet<>(TouhouLittleMaidModelPackInstaller.PACK_FILES);
        assertEquals(TouhouLittleMaidModelPackInstaller.PACK_FILES.size(), inManifest.size(),
                "Duplicate entries in PACK_FILES");
        assertEquals(onDisk, inManifest, "PACK_FILES must match bundled directory contents");

        for (String relativePath : TouhouLittleMaidModelPackInstaller.PACK_FILES) {
            String resourcePath = TouhouLittleMaidModelPackInstaller.RESOURCE_ROOT + relativePath;
            assertNotNull(TouhouLittleMaidModelPackInstaller.class.getResource(resourcePath),
                    "Missing classpath resource: " + resourcePath);
        }
    }

    @Test
    void bundledPackJsonAndReferencedAssetsAreValid() throws IOException {
        Path packDir = bundledPackDir();
        for (String relativePath : TouhouLittleMaidModelPackInstaller.PACK_FILES) {
            if (relativePath.endsWith(".json") || relativePath.endsWith(".mcmeta")) {
                try (Reader reader = Files.newBufferedReader(packDir.resolve(relativePath), StandardCharsets.UTF_8)) {
                    assertTrue(JsonParser.parseReader(reader).isJsonObject(), "Invalid JSON object: " + relativePath);
                }
            }
        }

        JsonObject maidModel;
        try (Reader reader = Files.newBufferedReader(
                packDir.resolve("assets/touhou_little_maid_spell/maid_model.json"), StandardCharsets.UTF_8)) {
            maidModel = JsonParser.parseReader(reader).getAsJsonObject();
        }
        assertEquals("1.1.0", maidModel.get("version").getAsString());
        assertTrue(Files.isRegularFile(resolveResourceLocation(packDir, maidModel.get("icon").getAsString())));

        Set<String> modelIds = new HashSet<>();
        for (JsonElement element : maidModel.getAsJsonArray("model_list")) {
            JsonObject entry = element.getAsJsonObject();
            String modelId = entry.get("model_id").getAsString();
            modelIds.add(modelId);
            String[] parts = modelId.split(":", 2);
            String namespace = parts[0];
            String path = parts[1];

            String modelRef = entry.has("model")
                    ? entry.get("model").getAsString()
                    : namespace + ":models/entity/" + path + ".json";
            String textureRef = entry.has("texture")
                    ? entry.get("texture").getAsString()
                    : namespace + ":textures/entity/" + path + ".png";
            assertTrue(Files.isRegularFile(resolveResourceLocation(packDir, modelRef)),
                    "Missing model file for " + modelId + ": " + modelRef);
            assertTrue(Files.isRegularFile(resolveResourceLocation(packDir, textureRef)),
                    "Missing texture file for " + modelId + ": " + textureRef);

            for (JsonElement anim : entry.getAsJsonArray("animation")) {
                String animRef = anim.getAsString();
                assertTrue(Files.isRegularFile(resolveResourceLocation(packDir, animRef)),
                        "Missing animation file for " + modelId + ": " + animRef);
            }
        }
        assertEquals(Set.of(
                "touhou_little_maid_spell:stellar_witch",
                "touhou_little_maid_spell:little_star_fox"), modelIds);
    }

    @Test
    void installExtractsAllFilesAndCleansObsoleteVersion(@TempDir Path gameDir) throws IOException {
        Path customPackRoot = gameDir.resolve("tlm_custom_pack");
        Path obsoletePack = customPackRoot.resolve("star_witch_winefox-1.0.0");
        Files.createDirectories(obsoletePack.resolve("assets/touhou_little_maid_spell"));
        Files.writeString(obsoletePack.resolve("pack.mcmeta"), "{}", StandardCharsets.UTF_8);

        Path unrelatedPack = customPackRoot.resolve("user_custom_pack");
        Files.createDirectories(unrelatedPack);
        Files.writeString(unrelatedPack.resolve("pack.mcmeta"), "{}", StandardCharsets.UTF_8);

        Path installedRoot = TouhouLittleMaidModelPackInstaller.installTo(gameDir);

        assertEquals(customPackRoot.resolve(TouhouLittleMaidModelPackInstaller.PACK_NAME), installedRoot);
        for (String relativePath : TouhouLittleMaidModelPackInstaller.PACK_FILES) {
            assertTrue(Files.isRegularFile(installedRoot.resolve(relativePath)),
                    "Missing extracted file: " + relativePath);
        }
        assertFalse(Files.exists(obsoletePack), "Obsolete 1.0.0 pack should be removed");
        assertTrue(Files.isRegularFile(unrelatedPack.resolve("pack.mcmeta")),
                "Unrelated custom pack must not be touched");
    }

    private static Path resolveResourceLocation(Path packDir, String resourceLocation) {
        String[] parts = resourceLocation.split(":", 2);
        return packDir.resolve("assets").resolve(parts[0]).resolve(parts[1]);
    }
}
