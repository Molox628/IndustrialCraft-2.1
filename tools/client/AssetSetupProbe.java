package ic2probe;

import dev.architectury.event.events.client.ClientTickEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Set;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/** Import and fresh-world audit. Only active in a disposable directory bearing a per-launch token. */
final class AssetSetupProbe {
    private static final String SCREEN = "ic2.port.client.AssetSetupScreen";
    private static final String PACK = "ic2/classic";
    private static final String RETRY = "ic2.setup.retry";
    private static final Set<String> BUTTONS = Set.of("ic2.setup.folder", "ic2.setup.download", RETRY, "ic2.setup.later");
    private static final String JAR = "industrialcraft-2-2.8.222-ex112.jar";
    private static final String ORIGINAL = "f96b1886b6d060b308fb811029d5c5cc76deb17b835aa368dcb6071f2de290d4";
    private static final String PNG = "textures/block/macerator_front.png";
    private static final String OGG = "sounds/generators/generator_loop.ogg";
    private static final String PNG_HASH = "a433275d901543a8d74824bc34b3bb571ef8d294ecaacc0ac3350b41605e32a2";
    private static final String OGG_HASH = "2ca35e02301ad73947c29c6daf97b822e609ebccc07e67b5aaad9c9ce4b015c3";
    private final String phase = System.getProperty("ic2.assetStage", "");
    private final boolean cached = phase.equals("cached");
    private final Path home, folder, manual, pack, fixture;
    private final String marker;
    private int step, ticks, wait;
    private String badHash, capture;
    private volatile boolean saving;
    private boolean finished;

    static void init() {
        if (!Boolean.getBoolean("ic2.runProbe") || !Boolean.getBoolean("ic2.assetSetup")
                || !Files.isRegularFile(Path.of("ic2-local-probe"), LinkOption.NOFOLLOW_LINKS)) return;
        try {
            var probe = new AssetSetupProbe();
            ClientTickEvent.CLIENT_POST.register(probe::tick);
        } catch (Exception ex) {
            System.out.println("IC2_CLIENT_FAIL assets guard " + ex);
        }
    }

    private AssetSetupProbe() throws IOException {
        String token = System.getProperty("ic2.assetToken", "");
        check(token.matches("[0-9a-f]{32}") && (cached || phase.equals("import")), "missing test arguments");
        marker = token + " " + phase;
        home = Path.of("").toRealPath();
        check(home.equals(Path.of(System.getProperty("ic2.assetProfile", "")).toAbsolutePath().normalize())
                && home.getParent().getFileName().toString().startsWith("run-")
                && home.getParent().getParent().getFileName().toString().equals("asset-test")
                && Set.of("fabric", "neoforge").contains(home.getFileName().toString()), "not a disposable profile");
        check(System.getenv("IC2_CURSEFORGE_API_KEY") == null, "API key must be unset");
        folder = home.resolve("ic2/import");
        manual = folder.resolve(JAR);
        pack = home.resolve("ic2/classic-2.8.222.zip");
        fixture = home.getParent().resolve("original.fixture");
        guard();
        check(Files.notExists(manual, LinkOption.NOFOLLOW_LINKS), "manual import present at startup");
        check(cached == Files.isRegularFile(pack, LinkOption.NOFOLLOW_LINKS), "unexpected cache at startup");
        check(cached != Files.exists(fixture, LinkOption.NOFOLLOW_LINKS), "unexpected test input");
        System.out.println("IC2_ASSETS_START " + phase);
    }

    private void guard() throws IOException {
        Path test = home.resolve("ic2-asset-probe");
        check(Files.isRegularFile(test, LinkOption.NOFOLLOW_LINKS) && Files.readString(test).strip().equals(marker),
                "invalid disposable profile marker");
        for (Path path : new Path[]{folder.getParent(), folder, manual, pack, fixture, home.resolve("screenshots")})
            check(!Files.isSymbolicLink(path), "unexpected symbolic link");
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException(reason);
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private Button retry(Screen screen) {
        var buttons = new HashMap<String, Button>();
        for (var child : screen.children()) {
            if (!(child instanceof Button button) || !button.isVisible()) continue;
            check(button.getMessage().getContents() instanceof TranslatableContents, "unexpected literal button");
            String key = ((TranslatableContents) button.getMessage().getContents()).getKey();
            check(buttons.put(key, button) == null, "duplicate button " + key);
        }
        check(buttons.keySet().equals(BUTTONS), "unexpected buttons " + buttons.keySet());
        check(buttons.get(RETRY).isActive(), "retry unavailable");
        return buttons.get(RETRY);
    }

    private void click(Screen screen) {
        clickButton(screen, retry(screen));
    }

    private void clickButton(Screen screen, Button retry) {
        var event = new MouseButtonEvent(retry.getX() + retry.getWidth() / 2.0, retry.getY() + retry.getHeight() / 2.0,
                new MouseButtonInfo(1, 0));
        check(event.isLeftMouse() && screen.mouseClicked(event, false), "retry click not handled");
        screen.mouseReleased(event);
    }

    private void snapshot(Minecraft mc, String name) throws Exception {
        guard();
        capture = name + ".png";
        check(Files.notExists(home.resolve("screenshots").resolve(capture)), "stale capture");
        saving = true;
        Screenshot.grab(mc.gameDirectory, capture, mc.gameRenderer.mainRenderTarget(), 1, message -> {
            System.out.println("IC2_CAPTURE " + name + " " + message.getString());
            saving = false;
        });
        wait = 0;
        step++;
    }

    private static void resource(Minecraft mc, ZipFile zip, String file, String expected) throws Exception {
        var id = Identifier.fromNamespaceAndPath("ic2", file);
        var entry = zip.getEntry("assets/ic2/" + file);
        check(entry != null, "missing archive member " + id);
        var resource = mc.getResourceManager().getResource(id).orElseThrow();
        check(resource.sourcePackId().equals(PACK), "wrong pack for " + id + " " + resource.sourcePackId());
        try (var fromZip = zip.getInputStream(entry); var fromGame = resource.open()) {
            var bytes = fromGame.readAllBytes();
            check(expected.equals(sha(bytes)) && Arrays.equals(bytes, fromZip.readAllBytes()), "resource mismatch " + id);
            System.out.println("IC2_ASSETS_RESOURCE " + id + " " + resource.sourcePackId() + " " + bytes.length + " " + expected);
        }
    }

    private static void playButton(Screen menu, boolean enabled) {
        Button single = menu.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getContents() instanceof TranslatableContents label
                        && label.getKey().equals("menu.singleplayer")).findFirst().orElseThrow();
        check(single.isActive() == enabled, "wrong single-player button state after import or deferral");
    }

    private void inspectLocalServer(Minecraft mc, ZipFile zip) throws Exception {
        var repo = net.minecraft.server.packs.repository.ServerPacksSource.createPackRepository(
                Files.createDirectories(home.resolve("datapacks")), mc.getLevelSource().getWorldDirValidator());
        repo.reload();
        var source = repo.getPack("ic2/recipes");
        check(source != null && source.isRequired(), "missing required recipes in local world");
        int recipes = 0;
        try (var resources = source.open(); var active = resources.findFirst().orElseThrow()) {
            for (var file : zip.stream().filter(e -> e.getName().startsWith("data/ic2/recipe/")).toList()) {
                var id = Identifier.fromNamespaceAndPath("ic2", file.getName().substring("data/ic2/".length()));
                var raw = active.getResource(net.minecraft.server.packs.PackType.SERVER_DATA, id);
                check(raw != null, "recipe not mounted " + id);
                try (var expected = zip.getInputStream(file); var actual = raw.get()) {
                    check(Arrays.equals(expected.readAllBytes(), actual.readAllBytes()), "recipe mismatch " + id);
                }
                recipes++;
            }
        }
        check(recipes == 451, "incomplete local recipe set");
        System.out.println("IC2_ASSETS_INTEGRATED recipes=" + recipes);
    }

    private void inspectNewWorld(CreateWorldScreen screen) throws IOException {
        var registry = screen.getUiState().getSettings().dataPackResources().fullRegistries().lookup()
                .lookupOrThrow(Registries.RECIPE);
        String prefix = "data/ic2/recipe/";
        int checked = 0;
        try (var zip = new ZipFile(pack.toFile())) {
            for (var entry : zip.stream().filter(e -> e.getName().startsWith(prefix)).toList()) {
                String path = entry.getName();
                var id = Identifier.fromNamespaceAndPath("ic2",
                        path.substring(prefix.length(), path.length() - ".json".length()));
                check(registry.get(ResourceKey.create(Registries.RECIPE, id)).isPresent(), "missing recipe in fresh world: " + id);
                checked++;
            }
        }
        check(checked == 451, "incomplete fresh-world recipe set");
        System.out.println("IC2_ASSETS_NEW_WORLD recipes=" + checked);
    }

    private void inspect(Minecraft mc) throws Exception {
        guard();
        if (cached) check(Files.notExists(manual) && Files.notExists(fixture), "unexpected original during cache run");
        else check(ORIGINAL.equals(sha(Files.readAllBytes(manual))), "original changed or removed after import");
        check(Files.isRegularFile(pack), "missing classic ZIP");
        check(mc.getResourceManager().listPacks().noneMatch(p -> "ic2/pending".equals(p.packId())), "stale placeholder");
        check(mc.gui.screen().children().stream().noneMatch(c -> c instanceof Button b && b.isVisible()
                && b.getMessage().getString().equals("IC²")), "obsolete setup button");
        check(mc.getResourceManager().listPacks().filter(p -> PACK.equals(p.packId())).count() == 1, "pack registration");
        try (var zip = new ZipFile(pack.toFile())) {
            resource(mc, zip, PNG, PNG_HASH);
            resource(mc, zip, OGG, OGG_HASH);
            playButton(mc.gui.screen(), true);
            inspectLocalServer(mc, zip);
            check(zip.size() == 2050, "unexpected number of local pack entries");
            var label = Component.translatable("block.ic2.macerator").getString();
            check("7d7a0f50d04f8109f55d8f31cd0062cf133d05b438ed1f761a90001db3f3b967".equals(
                    sha(label.getBytes(java.nio.charset.StandardCharsets.UTF_8))), "Russian title mismatch");
            int translated = 0;
            try (var data = zip.getInputStream(zip.getEntry("assets/ic2/lang/ru_ru.json"))) {
                var entries = com.google.gson.JsonParser.parseString(
                        new String(data.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                var language = net.minecraft.locale.Language.getInstance();
                for (var entry : entries.entrySet()) {
                    String key = entry.getKey();
                    String expected = entry.getValue().getAsString();
                    if (!expected.contains("%")) {
                        check(language.getOrDefault(key).equals(expected), "translation mismatch " + key);
                        translated++;
                    }
                }
            }
            check(translated > 900, "incomplete localized pack");
            System.out.println("IC2_ASSETS_TRANSLATED ru_ru " + translated);
            System.out.println("IC2_ASSETS_PACK " + phase + " entries=" + zip.size() + " original=" + Files.exists(manual));
        }
    }

    private void tick(Minecraft mc) {
        if (finished) return;
        try {
            Screen screen = mc.gui.screen();
            boolean setup = screen != null && SCREEN.equals(screen.getClass().getName());
            check(++ticks < 1400, "timeout at step " + step + ", screen=" + screen);
            check(mc.player == null && mc.level == null && mc.getSingleplayerServer() == null, "unexpected world");
            check(home.equals(mc.gameDirectory.toPath().toRealPath()), "incorrect working directory");
            if (cached) check(!setup, "unexpected prompt with a valid cache");
            if (saving || mc.gui.overlay() != null || screen == null) return;
            if (capture != null) {
                Path file = home.resolve("screenshots").resolve(capture);
                check(Files.isRegularFile(file) && Files.size(file) > 100, "missing screenshot " + capture);
                capture = null;
            }
            if (cached && step == 0) step = 4;
            switch (step) {
                case 0 -> {
                    if (!setup) { wait = 0; return; }
                    if (++wait < 12) return;
                    retry(screen);
                    check(Files.notExists(manual) && Files.notExists(pack), "setup must start empty");
                    check(mc.getResourceManager().listPacks().noneMatch(p -> PACK.equals(p.packId())), "already loaded");
                    System.out.println("IC2_ASSETS_MISSING buttons=4 retry=true");
                    snapshot(mc, "assets-missing");
                }
                case 1 -> {
                    check(setup, "setup closed before dismiss");
                    var icon = mc.getResourceManager().getResource(Identifier.fromNamespaceAndPath("ic2", PNG)).orElseThrow();
                    check(icon.sourcePackId().equals("ic2/pending"), "placeholder missing");
                    var later = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(b -> b.getMessage().getString().equals(Component.translatable("ic2.setup.later").getString()))
                            .findFirst().orElseThrow();
                    clickButton(screen, later);
                    step = 10;
                }
                case 10 -> {
                    check(screen instanceof TitleScreen, "later must return to title");
                    if (++wait < 6) return;
                    playButton(screen, false);
                    var shortcut = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(b -> b.getMessage().getString().equals("IC²") && b.isVisible() && b.isActive())
                            .findFirst().orElseThrow();
                    clickButton(screen, shortcut);
                    step = 11;
                }
                case 11 -> {
                    if (!setup) return;
                    System.out.println("IC2_ASSETS_RESUMED placeholder=true");
                    check(setup, "setup closed before retry");
                    guard();
                    byte[] bytes = Files.readAllBytes(fixture);
                    check(ORIGINAL.equals(sha(bytes)), "test fixture differs");
                    bytes[bytes.length / 2] ^= 1;
                    badHash = sha(bytes);
                    Files.createDirectories(folder);
                    Files.write(manual, bytes, StandardOpenOption.CREATE_NEW);
                    click(screen);
                    step = 2;
                }
                case 2 -> {
                    check(setup, "corrupt file accepted");
                    String text = Component.translatable("ic2.setup.wrong_file").getString();
                    if (!screen.getNarrationMessage().getString().contains(text)) { wait = 0; return; }
                    if (++wait < 10) return;
                    check(!text.equals("ic2.setup.wrong_file"), "untranslated error");
                    check(Files.notExists(pack) && badHash.equals(sha(Files.readAllBytes(manual))), "corrupt file handling");
                    retry(screen);
                    System.out.println("IC2_ASSETS_REJECTED wrong_file archive=false");
                    snapshot(mc, "assets-rejected");
                }
                case 3 -> {
                    check(setup, "setup closed before valid retry");
                    guard();
                    check(badHash.equals(sha(Files.readAllBytes(manual))), "unexpected file replacement");
                    Files.copy(fixture, manual, StandardCopyOption.REPLACE_EXISTING);
                    click(screen);
                    step++;
                }
                case 4 -> {
                    if (!(screen instanceof TitleScreen)) { wait = 0; return; }
                    if (++wait < 35) return;
                    System.out.println("IC2_ASSETS_TITLE " + phase + " " + screen.getClass().getName() + " ticks=" + wait);
                    inspect(mc);
                    snapshot(mc, cached ? "assets-cached" : "assets-ready");
                }
                case 5 -> {
                    check(screen instanceof TitleScreen, "left title after import: " + screen.getClass().getName());
                    // This path constructs its own repository before a level directory exists.
                    step++;
                    CreateWorldScreen.openFresh(mc, () -> mc.gui.setScreen(screen));
                }
                case 6 -> {
                    if (!(screen instanceof CreateWorldScreen create)) return;
                    inspectNewWorld(create);
                    System.out.println("IC2_CLIENT_PASS assets " + phase);
                    finished = true;
                    mc.stop();
                }
                default -> throw new AssertionError();
            }
        } catch (Throwable ex) {
            finished = true;
            System.out.println("IC2_CLIENT_FAIL assets " + phase + " step=" + step + " " + ex);
            ex.printStackTrace();
            if (home.equals(mc.gameDirectory.toPath().toAbsolutePath().normalize())) mc.stop();
        }
    }
}
