package ic2.port.audio;

import dev.architectury.registry.registries.DeferredRegister;
import ic2.port.config.ExperimentalConfig;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** The common handler deliberately has no references to Minecraft client classes. */
public final class AudioContent {
    private static final int MACHINE_EVENT = 114, REACTOR_EVENT = 115, TELEPORT_EVENT = 116,
            MATTER_EVENT = 117, INDUCTION_EVENT = 118;
    public static final int TELEPORT_COOLDOWN = AudioPlan.COOLDOWN;
    interface Listener { void event(Level level, BlockPos pos, BlockState state, int data); }
    static Listener listener;

    public static void register() {
        var registry = DeferredRegister.create("ic2", Registries.SOUND_EVENT);
        for (String name : AudioPlan.FILES.values()) {
            if (name.equals("treetap")) continue; // Registered by RubberContent.
            registry.register(name, () -> SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("ic2", name)));
        }
        registry.register();
    }

    /** Resolve a case-sensitive IC² sound path such as Machines/MaceratorOp.ogg. */
    public static SoundEvent sound(String original) {
        String key = Objects.requireNonNull(AudioPlan.FILES.get(original), original);
        return BuiltInRegistries.SOUND_EVENT.getOptional(Identifier.fromNamespaceAndPath("ic2", key)).orElseThrow();
    }

    /** One authoritative use event, audible to nearby players through standard sound packets. */
    public static void play(Level level, BlockPos pos, String original) {
        if (level.isClientSide()) return;
        var settings = settings();
        if (!settings.enabled()) return;
        var source = original.startsWith("Tools/") ? SoundSource.PLAYERS : SoundSource.BLOCKS;
        level.playSound(null, pos, sound(original), source, (float)(1.2 * settings.volume()), 1);
    }

    static AudioPlan.Settings settings() {
        return new AudioPlan.Settings(ExperimentalConfig.flag("audio/enabled", true),
                ExperimentalConfig.number("audio/volume", 1), ExperimentalConfig.number("audio/fadeDistance", 16),
                (int)ExperimentalConfig.number("audio/maxSourceCount", 32));
    }

    public static void drill(Level level, BlockPos pos, float hardness) {
        play(level, pos, AudioPlan.drill(hardness));
    }

    public static void laser(Level level, BlockPos pos, int mode) {
        play(level, pos, AudioPlan.laser(mode));
    }

    public static void process(Level level, BlockPos pos, BlockState state, String name,
                               int before, int after, boolean running) {
        if (level.isClientSide()) return;
        int event = AudioPlan.event(name, state.getValue(LIT), before, after, running);
        if (event >= 0) level.blockEvent(pos, state.getBlock(), MACHINE_EVENT, event);
        // A one-tick overclocked recipe can start and finish in the same tick.
        if (event == AudioPlan.START && after == 0)
            level.blockEvent(pos, state.getBlock(), MACHINE_EVENT, AudioPlan.FINISHED);
    }

    public static void reactor(Level level, BlockPos pos, BlockState state, float rawEuPerTick, int heat) {
        if (rawEuPerTick > 0 || heat >= 1000 || state.getValue(LIT))
            level.blockEvent(pos, state.getBlock(), REACTOR_EVENT, AudioPlan.reactorData(rawEuPerTick, heat));
    }

    /** Only the successful, paid transfer emits a flash. Never send link coordinates. */
    public static void teleported(Level level, BlockPos source, BlockPos target, BlockState state) {
        level.blockEvent(source, state.getBlock(), TELEPORT_EVENT, AudioPlan.FLASH);
        level.blockEvent(target, state.getBlock(), TELEPORT_EVENT, AudioPlan.FLASH | TELEPORT_COOLDOWN);
    }

    public static void cooling(Level level, BlockPos pos, BlockState state, int remaining) {
        level.blockEvent(pos, state.getBlock(), TELEPORT_EVENT, remaining);
    }

    /** The legacy amplifier is sampled before the recipe consumes or replenishes scrap. */
    public static int matter(Level level, BlockPos pos, BlockState state, int previous, boolean paused, int eu, int scrap) {
        return status(level, pos, state, MATTER_EVENT, previous, AudioPlan.matterState(paused, eu, scrap));
    }

    public static int induction(Level level, BlockPos pos, BlockState state, int previous, boolean active, int energyUsed) {
        return status(level, pos, state, INDUCTION_EVENT, previous, AudioPlan.inductionState(active, energyUsed));
    }

    private static int status(Level level, BlockPos pos, BlockState state, int event, int previous, int next) {
        // Refresh an active site for clients which started watching an already running machine.
        if (previous != next || next != 0 && (level.getGameTime() + pos.asLong()) % 20 == 0)
            level.blockEvent(pos, state.getBlock(), event, next);
        return next;
    }

    public static boolean receive(Level level, BlockPos pos, BlockState state, int id, int data) {
        if (level == null || data < 0) return false;
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!key.getNamespace().equals("ic2")) return false;
        boolean valid = switch (id) {
            case REACTOR_EVENT -> key.getPath().equals("nuclear_reactor") && data <= 255;
            case TELEPORT_EVENT -> key.getPath().equals("teleporter") && AudioPlan.teleportSignal(data);
            case INDUCTION_EVENT -> key.getPath().equals("induction_furnace") && data <= 1;
            case MATTER_EVENT -> key.getPath().equals("matter_generator") && data <= 2;
            case MACHINE_EVENT -> data <= 3 && (AudioPlan.operation(key.getPath()) != null
                    || key.getPath().equals("electric_furnace"));
            default -> false;
        };
        if (!valid) return false;
        if (level.isClientSide() && listener != null) listener.event(level, pos, state, data);
        return true;
    }

    private AudioContent() {}
}
