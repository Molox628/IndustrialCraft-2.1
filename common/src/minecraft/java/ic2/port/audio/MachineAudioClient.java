package ic2.port.audio;

import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Client-only sources. Track loaded block entities by position, without retaining removed tiles. */
public final class MachineAudioClient {
    private final Map<BlockPos, Site> sites = new HashMap<>();
    private final ArrayList<Channel> audible = new ArrayList<>();
    private final AudioPlan.Settings settings = AudioContent.settings();
    private final EquipmentAudio equipment = new EquipmentAudio();
    private ClientLevel level;
    private int ticks;

    public static void register() {
        var client = new MachineAudioClient();
        AudioContent.listener = client::event;
        ClientTickEvent.CLIENT_POST.register(client::tick);
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> client.clear(Minecraft.getInstance().getSoundManager()));
    }

    private void clear(SoundManager manager) {
        sites.values().forEach(site -> site.stop(manager));
        sites.clear();
        equipment.reset(manager);
        audible.clear();
        level = null;
        ticks = 0;
    }

    private void event(Level world, BlockPos pos, BlockState state, int code) {
        var client = Minecraft.getInstance();
        if (world != client.level || client.player == null) return;
        if (level != world) {
            clear(client.getSoundManager());
            level = client.level;
        }
        var site = observe(pos, state, client.getSoundManager());
        if (site == null) return;
        switch (site.name) {
            case "nuclear_reactor", "matter_generator", "induction_furnace" -> site.signal = code;
            case "teleporter" -> {
                site.signal = code & ~AudioPlan.FLASH;
                if ((code & AudioPlan.FLASH) != 0) {
                    MachineParticles.teleport(level, pos, false, 20);
                    if (code == AudioPlan.FLASH && settings.enabled()) {
                        // 2.8.222 plays once for the tile and once for its AudioPosition,
                        // both centred on the sending pad.
                        for (int i = 0; i < 2; i++)
                            level.playLocalSound(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5,
                                    AudioContent.sound(AudioPlan.TELE_USE), SoundSource.BLOCKS,
                                    (float) settings.volume(), 1, false);
                    }
                }
            }
            default -> site.event = code;
        }
    }

    private Site observe(BlockPos pos, BlockState state, SoundManager manager) {
        var existing = sites.get(pos);
        if (existing != null && existing.block == state.getBlock()) return existing;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!id.getNamespace().equals("ic2") || !AudioPlan.observed(id.getPath())) return null;
        if (existing != null) existing.stop(manager);
        var site = new Site(pos.immutable(), state.getBlock(), id.getPath());
        sites.put(site.pos, site);
        return site;
    }

    private void tick(Minecraft client) {
        var manager = client.getSoundManager();
        if (client.level != level || client.player == null) clear(manager);
        if (client.level == null || client.player == null || client.isPaused()) return;
        level = client.level;
        Vec3 listener = client.player.position();
        double range = Math.max(32, Math.min(settings.radius(), client.options.getEffectiveRenderDistance() * 16.0));
        // Standard machines also send exact server events. The bounded scan recovers loops
        // on chunk load and covers other machines whose active state is synchronized by LIT.
        if (ticks++ % 5 == 0) {
            for (int x = Mth.floor(listener.x - range) >> 4; x <= Mth.floor(listener.x + range) >> 4; x++)
                for (int z = Mth.floor(listener.z - range) >> 4; z <= Mth.floor(listener.z + range) >> 4; z++) {
                    var chunk = level.getChunkSource().getChunkNow(x, z);
                    if (chunk == null) continue;
                    for (var tile : chunk.getBlockEntities().values()) {
                        if (tile.isRemoved() || !tile.getBlockState().hasProperty(LIT)
                                || !tile.getBlockPos().closerToCenterThan(listener, range)) continue;
                        observe(tile.getBlockPos(), tile.getBlockState(), manager);
                    }
                }
        }

        audible.clear();
        for (var it = sites.values().iterator(); it.hasNext();) {
            Site site = it.next();
            BlockPos pos = site.pos;
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            var tile = chunk == null ? null : chunk.getBlockEntities().get(pos);
            if (tile == null || tile.isRemoved() || tile.getBlockState().getBlock() != site.block
                    || !pos.closerToCenterThan(listener, range)) {
                site.stop(manager);
                it.remove();
                continue;
            }
            BlockState state = tile.getBlockState();
            boolean active = state.getValue(LIT);
            if (active && pos.closerToCenterThan(listener, 32)) MachineParticles.tick(level, pos, state, site.name, site.signal);
            if (settings.enabled()) {
                site.update(manager, active);
                if (site.main.file != null || site.extra.file != null) {
                    float volume = volume(listener, pos);
                    site.main.queue(volume, audible, manager);
                    site.extra.queue(volume, audible, manager);
                }
            }
        }
        if (settings.enabled())
            equipment.tick(client.player, manager, settings.output(settings.gain(0)), audible);
        audible.sort(Comparator.comparingDouble(Channel::priority).reversed());
        int index = 0;
        for (Channel channel : audible) {
            if (++index <= settings.sourceCount()) channel.play(manager, ticks);
            else channel.cull(manager);
        }
    }

    /** IC2 attenuation includes the intervening blocks, so native distance attenuation is disabled. */
    private float volume(Vec3 listener, BlockPos pos) {
        Vec3 delta = Vec3.atCenterOf(pos).subtract(listener);
        double distance = Math.max(1, delta.length());
        double gain = settings.gain(distance);
        if (gain > .1) {
            var sample = new BlockPos.MutableBlockPos();
            for (int i = 0; i < distance; i++) {
                double factor = i / distance;
                sample.set(listener.x + delta.x * factor, listener.y + delta.y * factor, listener.z + delta.z * factor);
                var chunk = level.getChunkSource().getChunkNow(sample.getX() >> 4, sample.getZ() >> 4);
                if (chunk == null) return 0;
                BlockState state = chunk.getBlockState(sample);
                if (!state.isAir()) gain *= state.isSolidRender() ? .6 : .8;
            }
        }
        return settings.output(gain);
    }

    private static final class Site {
        final BlockPos pos;
        final Block block;
        final String name, loop, start, end, operation;
        final Channel main, extra;
        boolean previous, firstObservation = true;
        int event = -1, scrapTicks, signal;

        Site(BlockPos pos, Block block, String name) {
            this.pos = pos;
            this.block = block;
            this.name = name;
            loop = AudioPlan.loop(name);
            start = AudioPlan.furnace(name, "Start");
            end = AudioPlan.furnace(name, "Stop");
            operation = AudioPlan.operation(name);
            main = new Channel(pos);
            extra = new Channel(pos);
        }
        void stop(SoundManager manager) {
            main.set(manager, null, false);
            extra.set(manager, null, false);
        }
        void update(SoundManager manager, boolean active) {
            main.poll(manager);
            extra.poll(manager);
            if (name.equals("nuclear_reactor")) {
                String geiger = active ? AudioPlan.geiger(signal) : null;
                if (!java.util.Objects.equals(extra.file, geiger)) extra.set(manager, geiger, true);
                active = geiger != null;
            }
            if (name.equals("induction_furnace")) active &= signal == 1;
            if (operation != null) {
                if (AudioPlan.beginOperation(event, firstObservation, active)) main.set(manager, operation, false);
                else if (event == AudioPlan.INTERRUPTED) main.set(manager, AudioPlan.INTERRUPT, false);
                else if (event == AudioPlan.FINISHED || !active && operation.equals(main.file))
                    main.set(manager, null, false);
            } else if (loop != null) {
                if (active && !previous) main.set(manager, start == null ? loop : start, start == null);
                if (active && main.file == null) main.set(manager, loop, true);
                if (!active && previous) main.set(manager, end, false);
                if (name.equals("matter_generator") && (active && signal == 2) != (extra.file != null))
                    extra.set(manager, active && signal == 2 ? AudioPlan.SCRAP : null, true);
                if (name.equals("mass_fabricator")) {
                    if (!active) { scrapTicks = 0; extra.set(manager, null, false); }
                    else if (++scrapTicks > 40) { scrapTicks = 0; extra.set(manager, AudioPlan.SCRAP, false); }
                }
            }
            firstObservation = false;
            previous = active;
            event = -1;
        }
    }

    static final class Channel {
        final BlockPos pos;
        String file;
        boolean repeat;
        float volume;
        Voice voice;
        int retry;

        /** No position means a sound on the local player, relative to the listener. */
        Channel() { this(null); }
        Channel(BlockPos pos) { this.pos = pos; }
        void set(SoundManager manager, String file, boolean repeat) {
            cull(manager);
            this.file = file;
            this.repeat = repeat;
            retry = 0;
        }
        void poll(SoundManager manager) {
            if (voice != null && !manager.isActive(voice)) {
                voice = null;
                if (!repeat) file = null;
            }
        }
        void queue(float volume, ArrayList<Channel> queue, SoundManager manager) {
            if (file == null) return;
            this.volume = volume;
            if (volume > 0) queue.add(this);
            else cull(manager);
        }
        double priority() { return voice == null ? volume * .9 : volume; }
        void play(SoundManager manager, int ticks) {
            if (voice != null) { voice.gain(volume); return; }
            if (ticks < retry) return;
            voice = new Voice(pos, file, repeat, volume);
            if (manager.play(voice) == SoundEngine.PlayResult.NOT_STARTED) {
                voice = null;
                if (!repeat) file = null;
                retry = ticks + 20;
            }
        }
        void cull(SoundManager manager) {
            if (voice != null) { voice.end(); manager.stop(voice); voice = null; }
            if (!repeat) file = null;
        }
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        Voice(BlockPos pos, String file, boolean repeat, float gain) {
            super(AudioContent.sound(file), pos == null ? SoundSource.PLAYERS : SoundSource.BLOCKS, RandomSource.create());
            relative = pos == null;
            if (pos != null) {
                x = pos.getX() + .5;
                y = pos.getY() + .5;
                z = pos.getZ() + .5;
            }
            looping = repeat;
            volume = gain;
            attenuation = Attenuation.NONE;
        }
        void gain(float gain) { volume = gain; }
        void end() { stop(); }
        @Override public void tick() {} // Site updates gain and lifetime once per client tick.
    }

    private MachineAudioClient() {}
}
