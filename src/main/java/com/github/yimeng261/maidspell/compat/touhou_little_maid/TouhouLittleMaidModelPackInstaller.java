package com.github.yimeng261.maidspell.compat.touhou_little_maid;

import com.github.tartaricacid.touhoulittlemaid.entity.info.ServerCustomPackLoader;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.MaidSpellMod;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;

/**
 * 将内置模型包解压到 TLM 的 {@code tlm_custom_pack} 目录。
 * TLM 1.5.x 的客户端和服务端加载器都从该目录读取模型包。
 */
public final class TouhouLittleMaidModelPackInstaller {
    private static final String TLM_MOD_ID = "touhou_little_maid";
    private static final String CUSTOM_PACK_DIR = "tlm_custom_pack";
    public static final String PACK_NAME = "star_witch_winefox-1.1.0";
    public static final String RESOURCE_ROOT =
            "/assets/" + MaidSpellMod.MOD_ID + "/" + CUSTOM_PACK_DIR + "/" + PACK_NAME + "/";

    /** 旧版本内置模型包目录名；自动安装新版时一并清理，避免 TLM 加载重复包。 */
    static final List<String> OBSOLETE_PACK_NAMES = List.of(
            "star_witch_winefox-1.0.0");

    /** 相对包根目录的文件清单，与 {@link #RESOURCE_ROOT} 下的实际内容一一对应。 */
    static final List<String> PACK_FILES = List.of(
            "pack.mcmeta",
            "assets/touhou_little_maid_spell/maid_model.json",
            "assets/touhou_little_maid_spell/models/entity/stellar_witch.json",
            "assets/touhou_little_maid_spell/models/entity/little_star_fox.json",
            "assets/touhou_little_maid_spell/textures/entity/stellar_witch.png",
            "assets/touhou_little_maid_spell/textures/entity/little_star_fox.png",
            "assets/touhou_little_maid_spell/textures/maid_icon.png",
            "assets/touhou_little_maid_spell/lang/zh_cn.lang",
            "assets/touhou_little_maid_spell/lang/en_us.lang",
            "assets/touhou_little_maid_spell/animation/touhou_little_maid_spell.stellar_witch.main.animation.json",
            "assets/touhou_little_maid_spell/animation/touhou_little_maid_spell.stellar_witch.arm.animation.json",
            "assets/touhou_little_maid_spell/animation/touhou_little_maid_spell.stellar_witch.tlm.animation.json",
            "assets/touhou_little_maid_spell/animation/touhou_little_maid_spell.stellar_witch.iss.animation.json",
            "assets/touhou_little_maid_spell/animation/touhou_little_maid_spell.little_star_fox.main.animation.json",
            "assets/touhou_little_maid_spell/animation/touhou_little_maid_spell.little_star_fox.arm.animation.json",
            "assets/touhou_little_maid_spell/animation/touhou_little_maid_spell.little_star_fox.tlm.animation.json",
            "assets/touhou_little_maid_spell/animation/touhou_little_maid_spell.little_star_fox.iss.animation.json");

    private TouhouLittleMaidModelPackInstaller() {
    }

    public static boolean installIfNeeded() {
        if (!ModList.get().isLoaded(TLM_MOD_ID)) {
            return false;
        }
        if (!Config.autoInstallTlmModelPack) {
            MaidSpellMod.LOGGER.info("Skipped Touhou Little Maid model pack installation (autoInstallTlmModelPack=false)");
            return false;
        }

        try {
            Path packRoot = installTo(FMLPaths.GAMEDIR.get());
            MaidSpellMod.LOGGER.info("Installed Touhou Little Maid model pack at {}", packRoot);
            return true;
        } catch (IOException e) {
            MaidSpellMod.LOGGER.error("Failed to install Touhou Little Maid model pack", e);
            return false;
        }
    }

    static Path installTo(Path gameDirectory) throws IOException {
        Path customPackRoot = gameDirectory.toAbsolutePath().normalize().resolve(CUSTOM_PACK_DIR);
        Path packRoot = customPackRoot.resolve(PACK_NAME);
        Files.createDirectories(packRoot);
        for (String relativePath : PACK_FILES) {
            copyBundledResource(relativePath, packRoot.resolve(relativePath));
        }
        cleanupObsoletePacks(customPackRoot);
        return packRoot;
    }

    private static void cleanupObsoletePacks(Path customPackRoot) {
        for (String obsoletePackName : OBSOLETE_PACK_NAMES) {
            Path obsoletePack = customPackRoot.resolve(obsoletePackName).normalize();
            if (!obsoletePack.startsWith(customPackRoot) || !Files.exists(obsoletePack)) {
                continue;
            }
            try {
                deleteRecursively(obsoletePack);
                MaidSpellMod.LOGGER.info("Removed obsolete Touhou Little Maid model pack at {}", obsoletePack);
            } catch (IOException e) {
                MaidSpellMod.LOGGER.warn("Failed to remove obsolete Touhou Little Maid model pack at {}", obsoletePack, e);
            }
        }
    }

    private static void deleteRecursively(Path target) throws IOException {
        Files.walkFileTree(target, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException exception) throws IOException {
                if (exception != null) {
                    throw exception;
                }
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /**
     * 装完之后强制刷一次服务端的包列表。只在 {@link #installIfNeeded()} 返回 true 之后调用。
     *
     * <p>TLM 的服务端读包挂在它自己的 {@code FMLCommonSetupEvent} 上，和我们这边谁先谁后
     * 没有保证；无条件重载一次，两种顺序都对。客户端不用管，它的首次
     * {@code CustomPackLoader.reloadPacks()} 发生在初次资源重载，晚于 setup。
     */
    public static void reloadServerPacks() {
        ServerCustomPackLoader.reloadPacks();
    }

    private static void copyBundledResource(String relativePath, Path destination) throws IOException {
        Path parent = destination.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        try (InputStream stream = TouhouLittleMaidModelPackInstaller.class.getResourceAsStream(RESOURCE_ROOT + relativePath)) {
            if (stream == null) {
                throw new IOException("Missing bundled resource: " + RESOURCE_ROOT + relativePath);
            }
            Files.copy(stream, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
