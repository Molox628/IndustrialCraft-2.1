package ic2.port.client;

import dev.architectury.event.events.client.ClientGuiEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import net.minecraft.client.gui.components.Button;
import net.minecraft.resources.Identifier;
import ic2.port.assets.LegacyAssets;
import ic2.port.assets.GameData;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.contents.TranslatableContents;
import ic2.port.assets.LegacyAssets.Result;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;

public final class ClientAssets {
    private static final String ID = "ic2/classic";
    private static final System.Logger LOG = System.getLogger("ic2.resources");
    private static LegacyAssets assets;
    private static Result status = Result.MISSING;
    private static CompletableFuture<Result> importTask;
    private static CompletableFuture<Void> reload;
    private static boolean started, dismissed, active;
    private static Button shortcut;

    private ClientAssets() {}

    public static void register() {
        ClientTickEvent.CLIENT_POST.register(ClientAssets::tick);
        ClientGuiEvent.INIT_POST.register((screen, access) -> {
            if (screen instanceof TitleScreen && !active && status != Result.READY) {
                for (var widget : screen.children()) {
                    if (widget instanceof Button button && button.getMessage().getContents() instanceof TranslatableContents label) {
                        switch (label.getKey()) {
                            case "menu.singleplayer", "menu.playdemo", "menu.multiplayer", "menu.online" -> {
                                button.active = false;
                                button.setTooltip(Tooltip.create(Component.translatable("ic2.setup.later_hint")));
                            }
                        }
                    }
                }
                shortcut = access.addRenderableWidget(Button.builder(Component.literal("IC²"), button -> dismissed = false)
                        .bounds(6, 6, 32, 18).tooltip(Component.translatable("ic2.setup.title")).build());
            }
        });
    }

    private static Pack pending() throws IOException {
        return PendingResources.create(assets.spritePaths()
                .map(path -> Identifier.fromNamespaceAndPath("ic2", path))
                .collect(java.util.stream.Collectors.toUnmodifiableSet()), assets.placeholderLanguages());
    }

    public static void discover(Consumer<Pack> output) {
        try {
            if (assets == null) assets = new LegacyAssets(Minecraft.getInstance().gameDirectory.toPath());
            if (!started) {
                started = true;
                // Cache and local file can join the initial load. Network I/O must never block it.
                status = assets.prepare(null);
                if (status == Result.MISSING && CurseForgeSource.configured() != null) retry();
                if (status != Result.READY) {
                    output.accept(pending());
                    return;
                }
            } else if (!assets.validPack()) {
                if (active) {
                    status = Result.MISSING;
                    active = false;
                    dismissed = false;
                }
                output.accept(pending());
                return;
            }
            var pack = Pack.readMetaAndCreate(
                    new PackLocationInfo(ID, Component.literal("IC² Classic"), PackSource.BUILT_IN, Optional.empty()),
                    new FilePackResources.FileResourcesSupplier(assets.pack),
                    PackType.CLIENT_RESOURCES, new PackSelectionConfig(true, Pack.Position.BOTTOM, true));
            if (pack == null || !pack.getCompatibility().isCompatible()) {
                status = Result.DISK_ERROR;
                return;
            }
            GameData.activate(assets);
            output.accept(pack);
            status = Result.READY;
        } catch (IOException | RuntimeException e) {
            status = Result.DISK_ERROR;
            LOG.log(System.Logger.Level.WARNING, "Cannot read IC2 resources", e);
        }
    }

    static boolean busy() { return importTask != null || reload != null; }

    static Component message() {
        String key = reload != null ? "loading" : importTask != null ? "checking" :
                status.name().toLowerCase(java.util.Locale.ROOT);
        return Component.translatable("ic2.setup." + key);
    }

    static void later() { dismissed = true; }

    static void folder() {
        try {
            if (assets == null) assets = new LegacyAssets(Minecraft.getInstance().gameDirectory.toPath());
            assets.createFolder();
            com.mojang.blaze3d.Blaze3D.openPath(assets.folder.toAbsolutePath());
        } catch (IOException | RuntimeException e) {
            status = Result.DISK_ERROR;
        }
    }

    static void retry() {
        if (busy()) return;
        if (assets == null) {
            status = Result.DISK_ERROR;
            return;
        }
        var task = new CompletableFuture<Result>();
        importTask = task;
        Thread.startVirtualThread(() -> {
            try {
                task.complete(assets.prepare(CurseForgeSource.configured()));
            } catch (RuntimeException e) {
                task.complete(Result.UNAVAILABLE);
            }
        });
    }

    private static boolean mounted(Minecraft mc) {
        return mc.getResourceManager().listPacks().anyMatch(pack -> ID.equals(pack.packId()));
    }

    private static void tick(Minecraft mc) {
        if (active || mc.gui == null || mc.gui.overlay() != null) return;
        var current = mc.gui.screen();
        if (!(current instanceof TitleScreen || current instanceof AssetSetupScreen)) return;
        if (reload != null) {
            if (!reload.isDone()) return;
            status = !reload.isCompletedExceptionally() && mounted(mc) ? Result.READY : Result.DISK_ERROR;
            reload = null;
        }
        if (importTask != null && importTask.isDone()) {
            status = importTask.join();
            importTask = null;
            if (status == Result.READY && !mounted(mc)) {
                LOG.log(System.Logger.Level.INFO, "Applying imported IC2 resources");
                try {
                    reload = mc.reloadResourcePacks();
                    return;
                } catch (RuntimeException failure) {
                    LOG.log(System.Logger.Level.WARNING, "IC2 resource reload failed", failure);
                    status = Result.DISK_ERROR;
                }
            }
        }
        if (status == Result.READY && mounted(mc)) {
            active = true;
            if (shortcut != null) {
                shortcut.setVisible(false);
                shortcut = null;
            }
            LOG.log(System.Logger.Level.INFO, "IC2 classic resources ready");
            if (current instanceof AssetSetupScreen setup) setup.finish();
            return;
        }
        if (!dismissed && current instanceof TitleScreen menu) {
            if (status == Result.READY) status = Result.DISK_ERROR;
            mc.gui.setScreen(new AssetSetupScreen(menu));
        }
    }
}
