package ic2.port.client;

import dev.architectury.event.events.client.ClientTooltipEvent;
import ic2.port.logic.FluidContainers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.CustomData;

/** ItemIC2FluidContainer shows the contained liquid underneath the item's fixed name. */
public final class CellTooltip {
    public static void register() {
        ClientTooltipEvent.ITEM.register((stack,lines,context,flag)->{
            var key=BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!key.getNamespace().equals("ic2")) return;
            String id=key.getPath();
            int amount;
            String fluid;
            if (id.endsWith("_cell")) {
                fluid=FluidContainers.CELLS.get(key.toString());
                if (fluid==null && !id.equals("fluid_cell")) return;
                amount=fluid==null ? 0 : 1000;
            } else if (id.equals("cf_pack") || id.equals("jetpack") || id.equals("foam_sprayer")) {
                var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
                boolean jet=id.equals("jetpack");
                amount=id.equals("foam_sprayer") ? Math.clamp(ic2.port.MachineContainers.portableAmount(key.toString(),stack),0,8000)
                        : Math.clamp(data.getIntOr("ic2Tank",0),0,jet?30000:80000);
                fluid=jet ? "ic2:biogas" : "ic2:construction_foam";
            } else return;
            if (amount==0) lines.add(Component.translatable("ic2.cell.empty"));
            else {
                String label=(fluid.startsWith("ic2:")?"fluid.":"block.")+fluid.replace(':','.');
                lines.add(Component.translatable("ic2.cell.contents",Component.translatable(label),amount));
            }
        });
    }
    private CellTooltip() {}
}
