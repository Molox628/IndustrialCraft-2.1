package ic2probe;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

/** Local-only camera and slot recorder. Entered only after UXProbe has checked the save and marker. */
final class GuiSurvey {
    private final List<String> machines;
    private final PrintWriter report,controls;
    private SlotProbe rules;
    private String target;
    private int next,stage,delay;
    private int meterStep,beforeReset;
    private static final int[] LEVELS = {0,1,10,25,33,50,67,75,90,99,100};
    private int gaugeFrame;

    private static void set(ic2.port.MachineMenu machine,int index,int amount) {
        machine.setData(index*2,amount & 0xffff);
        machine.setData(index*2+1,amount >>> 16);
        if (machine.value(index)!=amount) throw new IllegalStateException("Gauge value "+index);
    }

    private void gauge(Minecraft mc) {
        if (mc.player.containerMenu instanceof ic2.port.reactor.ReactorMenu reactor && target.equals("nuclear_reactor")) {
            reactor.setData(0,25); // 9 columns, liquid mode
            reactor.setData(2,LEVELS[gaugeFrame]*100);
            reactor.setData(4,10000);
            reactor.setData(8,200);
            reactor.setData(10,100*LEVELS[gaugeFrame]);
            reactor.setData(12,100*(100-LEVELS[gaugeFrame]));
            if (!reactor.fluid()) throw new IllegalStateException("Missing liquid mode");
            return;
        }
        if (mc.player.containerMenu instanceof ic2.port.generation.GeneratorMenu tanks && target.equals("fermenter")) {
            int percent=LEVELS[gaugeFrame];
            tanks.setData(4,100*percent);
            tanks.setData(6,20*(100-percent));
            tanks.setData(8,ic2.port.generation.GeneratorMenu.encode("ic2:coolant"));
            tanks.setData(10,ic2.port.generation.GeneratorMenu.encode("ic2:hot_coolant"));
            return;
        }
        if (!(mc.player.containerMenu instanceof ic2.port.MachineMenu machine) || !target.equals(machine.name))
            throw new IllegalStateException("Unexpected menu for "+target);
        // Force the same percentage on the client-side copy of the data slots.
        // The operation of the real server machines is measured by separate traces.
        int percent=LEVELS[gaugeFrame];
        if (target.equals("canner")) {
            set(machine,ic2.port.MachineMenu.INPUT_ID,ic2.port.transport.TankItem.code("ic2:coolant"));
            set(machine,ic2.port.MachineMenu.INPUT_VOLUME,80*percent);
            set(machine,ic2.port.MachineMenu.OUTPUT_ID,ic2.port.transport.TankItem.code("ic2:hot_coolant"));
            set(machine,ic2.port.MachineMenu.OUTPUT_VOLUME,80*(100-percent));
            return;
        }
        for (int index : new int[]{0,2,4,6}) set(machine,index,percent);
        for (int index : new int[]{1,3,9,ic2.port.MachineMenu.WORK_HEAT}) set(machine,index,100);
    }
    private boolean done;

    GuiSurvey() throws Exception {
        machines=Files.readAllLines(Path.of("screens.txt"),StandardCharsets.UTF_8);
        if (machines.isEmpty() || machines.stream().anyMatch(id->!id.matches("[a-z_0-9]+")))
            throw new IllegalArgumentException("Invalid machine list");
        controls=new PrintWriter(Files.newBufferedWriter(Path.of("widgets.tsv"),StandardCharsets.UTF_8));
        controls.println("machine\tclass\tx\ty\twidth\theight\tstatus\thit");
        report=new PrintWriter(Files.newBufferedWriter(Path.of("screens.tsv"),StandardCharsets.UTF_8));
        report.println("machine\tclass\twidth\theight\tslots\tcoordinates");
    }

    private void widgets(Minecraft mc,AbstractContainerScreen<?> screen) throws Exception {
        var input=mc.getLastInputType();
        mc.setLastInputType(net.minecraft.client.InputType.MOUSE);
        try {
            int left=size(screen,"leftPos"),top=size(screen,"topPos");
            for (var child:screen.children()) {
                if (!(child instanceof net.minecraft.client.gui.components.AbstractButton widget)) continue;
                int x=widget.getX(), y=widget.getY(), w=widget.getWidth(), h=widget.getHeight();
                var hit=screen.getChildAt(x+w/2.0,y+h/2.0).orElse(null);
                String status=!widget.isVisible() ? "hidden" : !widget.active ? "disabled" :
                        hit==widget ? "reachable" : "blocked";
                controls.printf("%s\t%s\t%d\t%d\t%d\t%d\t%s\t%s%n",target,child.getClass().getName(),
                        x-left,y-top,w,h,status,hit==null?"":hit.getClass().getName());
            }
            controls.flush();
        } finally {
            mc.setLastInputType(input);
        }
    }

    static int size(AbstractContainerScreen<?> screen,String key) throws Exception {
        var field=AbstractContainerScreen.class.getDeclaredField(key);
        field.setAccessible(true);
        return field.getInt(screen);
    }

    private void prepareHeld(Minecraft mc) {
        String item=target.substring(5);
        String charge=item.endsWith("scanner")?"[minecraft:custom_data={ic2Charge:100000}]":"";
        UXProbe.commands(mc,"setblock 8 78 8 air","item replace entity @a weapon.mainhand with ic2:"+item+charge);
        if (item.equals("meter")) UXProbe.commands(mc,"setblock 8 78 8 ic2:batbox");
        if (item.endsWith("scanner")) UXProbe.commands(mc,"setblock 9 78 8 minecraft:diamond_ore");
    }

    // Read the values received by the client, independent of the server-side test viewer.
    private static int data(Minecraft mc,int index) throws Exception {
        var field=net.minecraft.world.inventory.AbstractContainerMenu.class.getDeclaredField("dataSlots");
        field.setAccessible(true);
        var entries=(List<?>)field.get(mc.player.containerMenu);
        return ((net.minecraft.world.inventory.DataSlot)entries.get(index)).get() & 65535;
    }

    private void checkMeter(Minecraft mc) throws Exception {
        int expected=meterStep<4 ? meterStep : 0;
        int actual=data(mc,0), samples=data(mc,1);
        if (actual!=expected || samples==0)
            throw new IllegalStateException("Expected meter mode "+expected+", got "+actual+" at tick "+samples);
        // Visit each mode, then leave the last one running long enough to see the counter reset.
        switch (meterStep++) {
            case 0 -> InteractionProbe.click(mc,142,65,0);
            case 1 -> InteractionProbe.click(mc,122,85,1);
            case 2 -> InteractionProbe.click(mc,142,85,0);
            case 3 -> InteractionProbe.click(mc,122,65,1);
            case 4 -> {
                beforeReset=samples;
                InteractionProbe.click(mc,55,117,0);
            }
            case 5 -> {
                if (samples>=beforeReset) throw new IllegalStateException("Meter did not reset");
                System.out.println("IC2_METER_PASS left/right mode clicks and reset from "+beforeReset+" to "+samples);
                mc.player.closeContainer();
                stage=1;
            }
        }
        delay=meterStep==4 ? 24 : 7;
    }

    void tick(Minecraft mc) throws Exception {
        if (stage==6) gauge(mc);
        if (done || delay-->0) return;
        switch (stage) {
            case 0 -> {
                if (Boolean.getBoolean("ic2.scanRules")) rules=new SlotProbe(mc);
                UXProbe.commands(mc,"gamemode survival @a","clear @a","time set day","weather clear",
                        "fill 4 77 5 13 77 14 minecraft:stone","fill 4 78 5 13 84 14 minecraft:air",
                        "tp @a 8.5 78 11.5 180 20","gamerule minecraft:do_mob_spawning false");
                stage=1;
                delay=30;
            }
            case 1 -> {
                if (next==machines.size()) {
                    report.close();
                    controls.close();
                    if (rules!=null) rules.close();
                    done=true;
                    System.out.println("IC2_CLIENT_PASS GUI survey of "+next+" entries");
                    return;
                }
                if (target!=null && target.startsWith("held_"))
                    UXProbe.commands(mc,"item replace entity @a weapon.mainhand with minecraft:air","setblock 9 78 8 air");
                target=machines.get(next++);
                String id=target.equals("scanner")?"scanner_machine":target;
                if (target.startsWith("held_")) prepareHeld(mc);
                else UXProbe.commands(mc,"setblock 8 78 8 air","setblock 8 78 8 ic2:"+id);
                // The legacy workbench keeps a hammer and a cutter in its two tool slots.
                if (rules!=null && id.equals("industrial_workbench"))
                    UXProbe.commands(mc,"item replace block 8 78 8 container.27 with ic2:forge_hammer",
                            "item replace block 8 78 8 container.29 with ic2:cutter");
                stage=2;
                delay=10;
            }
            case 2 -> {
                if (target.startsWith("held_") && !target.equals("held_meter"))
                    mc.gameMode.useItem(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND);
                else UXProbe.open(mc,8);
                stage=3;
                delay=15;
            }
            case 3 -> {
                if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) {
                    var slots=screen.getMenu().slots.stream().filter(Slot::isActive).toList();
                    String grid=slots.stream().map(s->s.x+","+s.y+","+s.getClass().getSimpleName())
                            .collect(Collectors.joining(";"));
                    report.println(target+"\t"+screen.getClass().getSimpleName()+"\t"+size(screen,"imageWidth")
                            +"\t"+size(screen,"imageHeight")+"\t"+slots.size()+"\t"+grid);
                    widgets(mc,screen);
                    if (rules==null) UXProbe.screenshot(mc,target);
                    else {
                        rules.query(mc,target);
                        stage=4;
                        delay=0;
                        return;
                    }
                    System.out.println("IC2_SURVEY "+target+" "+screen.getClass().getSimpleName());
                    if (Boolean.getBoolean("ic2.gauges")) {
                        report.flush();
                        gaugeFrame=0;
                        stage=6;
                        delay=5;
                        return;
                    }
                    if (target.equals("held_meter")) {
                        report.flush();
                        meterStep=0;
                        stage=5;
                        delay=2;
                        return;
                    }
                    if (target.equals("held_scanner") || target.equals("held_advanced_scanner")) {
                        int item=data(mc,0) | data(mc,1)<<16;
                        if (net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(item)!=net.minecraft.world.item.Items.DIAMOND_ORE
                                || data(mc,2)!=1 || data(mc,3)!=0)
                            throw new IllegalStateException("Missing client-side ore result: "+target);
                    }
                } else {
                    System.out.println("IC2_SURVEY_MISSING "+target+" "+mc.gui.screen());
                    report.println(target+"\tmissing\t0\t0\t0\t");
                }
                report.flush();
                if (mc.gui.screen()!=null) mc.player.closeContainer();
                stage=1;
                delay=7;
            }
            case 6 -> {
                UXProbe.screenshot(mc,target+"-gauge-"+LEVELS[gaugeFrame]);
                if (++gaugeFrame==LEVELS.length) {
                    mc.player.closeContainer();
                    stage=1;
                    delay=7;
                } else delay=5;
            }
            case 5 -> checkMeter(mc);
            case 4 -> {
                if (!rules.finish()) return;
                System.out.println("IC2_SLOT_RULES "+target);
                report.flush();
                if (mc.gui.screen()!=null) mc.player.closeContainer();
                stage=1;
                delay=4;
            }
        }
    }
}
