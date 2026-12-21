package ic2.port.client;

import java.util.Optional;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Vanilla groups non-contiguous slots into a single bounding rectangle. The space between
 * the IC2 slots contains controls. Let a visible control receive the event in that space. */
public abstract class IndustrialScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    protected IndustrialScreen(M menu,Inventory inventory,Component title) {
        super(menu,inventory,title);
    }
    protected IndustrialScreen(M menu,Inventory inventory,Component title,int width,int height) {
        super(menu,inventory,title,width,height);
    }

    @Override public Optional<GuiEventListener> getChildAt(double x,double y) {
        var first=super.getChildAt(x,y);
        if (first.orElse(null) instanceof SlotGroup) {
            for (var child:children()) {
                if (!(child instanceof SlotGroup) && child.isMouseOver(x,y)) return Optional.of(child);
            }
        }
        return first;
    }
}
