package ic2probe;

import ic2.port.IndustrialTab;
import ic2.port.catalog.CreativeCatalog;
import ic2.port.energy.EnergizedItem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;

final class CreativeProbe {
    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
    static void open(Minecraft mc) throws Exception {
        var flags=mc.level.enabledFeatures();
        CreativeModeTabs.tryRebuildTabContents(flags,true,mc.level.registryAccess());
        var tab=BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(IndustrialTab.ID).orElseThrow();
        if (!CreativeModeTabs.tabs().contains(tab)) throw new AssertionError("IC2 tab unavailable");
        if (!IndustrialTab.SEASONAL && !id(tab.getIconItem()).equals("ic2:mining_laser"))
            throw new AssertionError("unexpected icon");
        var report=new ArrayList<String>();
        var actual=new ArrayList<String>();
        for (var stack:tab.getDisplayItems()) {
            if (stack.getCount()!=1) throw new AssertionError(stack);
            var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
            String item=id(stack);
            String variant="";
            int eu=EnergizedItem.charge(stack);
            if (item.equals("ic2:wall")) variant="wall="+stack.getOrDefault(DataComponents.BLOCK_STATE,
                    BlockItemStateProperties.EMPTY).properties().getOrDefault("color","white");
            else if (item.equals("ic2:crop_seed_bag")) {
                variant="seed="+tag.getStringOr("crop","");
                for (String property:new String[]{"growth","gain","resistance","scan"})
                    if (tag.getIntOr(property,-1)!=(property.equals("scan")?4:1)) throw new AssertionError(tag);
            } else if (tag.contains("ic2StoredEu")) variant="energy="+tag.getIntOr("ic2StoredEu",0);
            else if (tag.contains("ic2Foam")) variant="tank="+(100*tag.getIntOr("ic2Foam",0));
            else if (tag.contains("ic2Tank")) variant="tank="+tag.getIntOr("ic2Tank",0);
            else if (eu!=0 && !item.equals("ic2:single_use_battery")) variant="charge="+eu;
            actual.add(item+"\t"+variant);
            report.add(item+"\t"+variant+"\t"+stack.getHoverName().getString());
        }
        Files.write(Path.of("actual-creative.tsv"),report);
        var expected=CreativeCatalog.STACKS.stream()
                .map(e->e.id()+"\t"+(e.kind().isEmpty()?"":e.kind()+"="+e.value())).toList();
        var missing=new ArrayList<>(expected);
        missing.removeAll(actual);
        var extra=new ArrayList<>(actual);
        extra.removeAll(expected);
        System.out.println("IC2_CREATIVE "+actual.size()+" missing="+missing+" extra="+extra);
        var screen=new CreativeModeInventoryScreen(mc.player,flags,true);
        mc.gui.setScreen(screen);
        if (!expected.equals(actual)) throw new AssertionError("Creative order or variants differ");
    }

    static void select(Minecraft mc) throws Exception {
        var screen=(CreativeModeInventoryScreen)mc.gui.screen();
        var tab=BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(IndustrialTab.ID).orElseThrow();
        Class<?> type=CreativeModeInventoryScreen.class;
        try {
            var fabric=Class.forName("net.fabricmc.fabric.api.client.creativetab.v1.FabricCreativeModeInventoryScreen");
            fabric.getMethod("setSelectedTab",CreativeModeTab.class).invoke(screen,tab);
        } catch (ClassNotFoundException neoForge) {
            var field=type.getDeclaredField("pages");
            field.setAccessible(true);
            var pages=field.get(screen);
            var getTabs=pages.getClass().getMethod("getCurrentTabs");
            var increment=pages.getClass().getDeclaredField("buttonIncrement");
            increment.setAccessible(true);
            var button=(net.minecraft.client.gui.components.Button)increment.get(pages);
            int pageCount=0;
            while (!contains((Iterable<?>)getTabs.invoke(pages), tab)) {
                if (++pageCount>16 || !button.active) throw new AssertionError("IC2 tab absent on NeoForge");
                button.onPress(new net.minecraft.client.input.MouseButtonEvent(button.getX()+2,button.getY()+2,
                        new net.minecraft.client.input.MouseButtonInfo(0,0)));
            }
            var select=type.getDeclaredMethod("selectTab",CreativeModeTab.class);
            select.setAccessible(true);
            select.invoke(screen,tab);
        }
    }

    static void check(Minecraft mc) throws Exception {
        var field=CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
        field.setAccessible(true);
        var current=(CreativeModeTab)field.get(null);
        if (!IndustrialTab.ID.equals(BuiltInRegistries.CREATIVE_MODE_TAB.getKey(current))
                || !id(((CreativeModeInventoryScreen)mc.gui.screen()).getMenu().getSlot(0).getItem()).equals("ic2:itnt"))
            throw new AssertionError("IC2 tab not displayed: "+current.getDisplayName()+" "+((CreativeModeInventoryScreen)mc.gui.screen()).getMenu().getSlot(0));
    }
    private static boolean contains(Iterable<?> current, CreativeModeTab target) {
        for (var tab:current) if (tab==target) return true;
        return false;
    }
    private CreativeProbe() {}
}
