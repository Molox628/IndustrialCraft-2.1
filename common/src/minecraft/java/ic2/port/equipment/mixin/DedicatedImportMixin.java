package ic2.port.equipment.mixin;

import dev.architectury.platform.Platform;
import ic2.port.assets.GameData;
import ic2.port.assets.LegacyAssets;
import ic2.port.client.CurseForgeSource;
import java.io.IOException;
import java.nio.file.StandardWatchEventKinds;
import net.minecraft.server.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Main.class)
abstract class DedicatedImportMixin {
    // Past EULA and --initSettings, before the server even opens the level directory.
    @Inject(method = "main", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/storage/LevelStorageSource;createDefault(Ljava/nio/file/Path;)Lnet/minecraft/world/level/storage/LevelStorageSource;"),
            cancellable = true)
    private static void ic2$prepare(CallbackInfo ci) {
        var logger = System.getLogger("ic2.import");
        var root = Platform.getGameFolder();
        try {
            var assets = LegacyAssets.server(root);
            var result = assets.prepare(CurseForgeSource.configured());
            if (result != LegacyAssets.Result.READY && result != LegacyAssets.Result.DISK_ERROR) {
                // The loader expects a live server after main returns. Wait before opening any save,
                // with the directory subscribed before checking again to avoid missed file copies.
                try (var changes = assets.folder.getFileSystem().newWatchService()) {
                    assets.folder.register(changes, StandardWatchEventKinds.ENTRY_CREATE,
                            StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE);
                    logger.log(System.Logger.Level.WARNING, "ic2.1 waiting before world load (" + result + "). Copy "
                            + LegacyAssets.FILENAME + " to " + assets.folder.toAbsolutePath()
                            + " to continue automatically. " + CurseForgeSource.PAGE);
                    while ((result = assets.prepare(null)) != LegacyAssets.Result.READY) {
                        if (result == LegacyAssets.Result.DISK_ERROR) break;
                        if (result == LegacyAssets.Result.WRONG_FILE)
                            logger.log(System.Logger.Level.WARNING, "ic2.1 requires the original " + LegacyAssets.FILENAME);
                        var changed = changes.take();
                        changed.pollEvents();
                        if (!changed.reset()) throw new IOException("IC2 import directory was removed");
                    }
                }
            }
            if (result == LegacyAssets.Result.READY) {
                GameData.activate(assets);
                logger.log(System.Logger.Level.INFO, "ic2.1 recipes and layouts ready");
                return;
            }
            logger.log(System.Logger.Level.ERROR, "ic2.1 data unavailable: " + result);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException ex) {
            logger.log(System.Logger.Level.ERROR, "ic2.1 import failed", ex);
        }
        logger.log(System.Logger.Level.ERROR, "ic2.1 stopped before world load. Copy " + LegacyAssets.FILENAME
                + " to " + root.resolve("ic2/import").toAbsolutePath() + " and restart. " + CurseForgeSource.PAGE);
        ci.cancel();
    }
}
