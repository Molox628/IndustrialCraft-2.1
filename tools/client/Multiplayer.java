package ic2probe;

import dev.architectury.event.events.client.ClientTickEvent;
import ic2.port.MachineMenu;
import ic2.port.devices.DeviceLayout;
import ic2.port.devices.DeviceMenu;
import net.minecraft.world.item.Items;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The test runner controls both clients with phase markers, only on their isolated loopback server. */
final class Multiplayer {
    private static String last="";
    private static boolean ready;
    private static int safeId=-1,safeState;
    private static boolean rejoinArmed;
    private static boolean equipped(Minecraft client) {
        var player = client.player;
        var chest = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
        var head = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        var off = player.getOffhandItem();
        var tags = chest.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        var helmet = head.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        return chest.is(Items.DIAMOND_CHESTPLATE) && chest.getDamageValue()==12
                && ic2.port.equipment.JetpackAttachment.cell(chest)!=null
                && tags.getIntOr("owner",0)==51 && ic2.port.energy.EnergizedItem.charge(chest)==14237
                && ic2.port.energy.EnergizedItem.charge(head)==22334 && helmet.getIntOr("HudMode",0)==2
                && ic2.port.energy.EnergizedItem.charge(off)==530
                && player.getInventory().getNonEquipmentItems().stream().allMatch(net.minecraft.world.item.ItemStack::isEmpty);
    }

    private static void reconnect(Minecraft client,String address) {
        if (!rejoinArmed || client.level!=null || client.player!=null
                || !(client.gui.screen() instanceof net.minecraft.client.gui.screens.DisconnectedScreen screen)) return;
        try {
            if (!Files.readString(Path.of("phase")).strip().equals("wear-after")) return;
            rejoinArmed=false;
            var server = new net.minecraft.client.multiplayer.ServerData("IC2 test",address,
                    net.minecraft.client.multiplayer.ServerData.Type.OTHER);
            var endpoint = net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address);
            System.out.println("IC2_REJOIN_ATTEMPT");
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(screen,client,endpoint,server,false,null);
        } catch (Exception error) {
            System.out.println("IC2_PEER_FAIL "+error);
            error.printStackTrace();
        }
    }

    static void init(String address) {
        if (!address.matches("127[.]0[.]0[.]1:[0-9]+")) throw new IllegalArgumentException(address);
        ClientTickEvent.CLIENT_POST.register(client -> {
            if (rejoinArmed) reconnect(client,address);
            if (client.getCurrentServer()==null || !address.equals(client.getCurrentServer().ip)
                    || client.player==null || client.level==null || client.gameMode==null) return;
            if (!ready) { ready=true; System.out.println("IC2_PROBE_READY"); }
            try {
                var file=Path.of("phase");
                if (!Files.isRegularFile(file)) return;
                String phase=Files.readString(file).strip();
                if (phase.isEmpty() || phase.equals(last)) return;
                var player=client.player;
                if (phase.startsWith("open") || phase.startsWith("buy") || phase.startsWith("wrench.")) {
                    if (phase.startsWith("wrench.")) {
                        var key=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem());
                        if (!key.toString().equals("ic2:"+phase.split("[.]")[1])) return;
                    }
                    if (player.distanceToSqr(8.5,78,10.5)>4 || client.gui.screen()!=null || client.gui.overlay()!=null) return;
                    BlockPos pos=new BlockPos(8,78,8);
                    if (!client.level.getBlockState(pos).hasProperty(BlockStateProperties.LIT)) return;
                    var hit=new BlockHitResult(Vec3.atCenterOf(pos).add(0,0,.5),Direction.SOUTH,pos,false);
                    client.gameMode.useItemOn(player,InteractionHand.MAIN_HAND,hit);
                } else if (phase.startsWith("loaded") || phase.startsWith("take")) {
                    if (!(player.containerMenu instanceof MachineMenu m) || !m.name.equals("macerator")) return;
                    if (phase.startsWith("loaded")) {
                        if (m.machineStack(1).getCount()!=Integer.parseInt(phase.split("-")[1])) return;
                    } else {
                        for (int i=0;i<m.layout.cells().size();i++) if (m.layout.cells().get(i).slot()==1) {
                            client.gameMode.handleContainerInput(m.containerId,i,0,ContainerInput.QUICK_MOVE,player);
                            break;
                        }
                    }
                } else if (phase.startsWith("empty")) {
                    if (!(player.containerMenu instanceof MachineMenu m) || !m.machineStack(1).isEmpty()) return;
                } else if (phase.startsWith("closed")) {
                    if (player.containerMenu!=player.inventoryMenu || client.gui.screen()!=null) return;
                } else if (phase.startsWith("paid")) {
                    if (player.getMainHandItem().getCount()!=2) return;
                } else if (phase.startsWith("ready-shop")) {
                    if (!player.getMainHandItem().isEmpty() || !player.getInventory().getItem(9).is(Items.EMERALD)
                            || player.getInventory().getItem(9).getCount()!=2) return;
                } else if (phase.startsWith("customer-")) {
                    if (!(player.containerMenu instanceof DeviceMenu menu)) return;
                    boolean buyingEu=phase.endsWith("eu");
                    if (!menu.layout.name().equals(buyingEu ? DeviceLayout.ENERGY_BUY : DeviceLayout.TRADE_BUY))
                        throw new IllegalStateException("Owner controls visible to customer: "+menu.layout.name());
                    int price=36;
                    if (!menu.getSlot(price).hasItem()) return;
                    if (menu.getSlot(price).mayPickup(player)) throw new IllegalStateException("Writable price template");
                    // Untrusted click packets must not take templates or change the price, even via the hotbar.
                    for (int i=price; i<=(buyingEu ? price : price+1); i++) {
                        client.gameMode.handleContainerInput(menu.containerId,i,0,ContainerInput.QUICK_MOVE,player);
                        client.gameMode.handleContainerInput(menu.containerId,i,0,ContainerInput.SWAP,player);
                        client.gameMode.handleContainerInput(menu.containerId,i,0,ContainerInput.PICKUP,player);
                    }
                    client.gameMode.handleInventoryButtonClick(menu.containerId,buyingEu ? 4 : 0);
                } else if (phase.startsWith("deposit-")) {
                    if (!(player.containerMenu instanceof DeviceMenu menu)) return;
                    if (menu.getSlot(36).getItem().getCount()!=2 || !menu.getCarried().isEmpty()
                            || menu.getSlot(0).getItem().getCount()!=2) throw new IllegalStateException("Price or payment changed");
                    client.gameMode.handleContainerInput(menu.containerId,0,0,ContainerInput.QUICK_MOVE,player);
                } else if (phase.equals("stock-shop")) {
                    if (!(player.containerMenu instanceof DeviceMenu menu) || menu.value(DeviceLayout.Field.SALES)!=1
                            || menu.getSlot(38).getItem().getCount()!=2 || !menu.getSlot(39).getItem().is(Items.DIAMOND)) return;
                } else if (phase.equals("restocked-shop")) {
                    if (!(player.containerMenu instanceof DeviceMenu menu) || menu.value(DeviceLayout.Field.SALES)!=2
                            || menu.value(DeviceLayout.Field.STOCK)!=0 || menu.getSlot(38).hasItem()
                            || !menu.getSlot(39).getItem().is(Items.DIAMOND)) return;
                } else if (phase.startsWith("withdraw-shop")) {
                    if (!(player.containerMenu instanceof DeviceMenu menu)) return;
                    client.gameMode.handleContainerInput(menu.containerId,39,0,ContainerInput.QUICK_MOVE,player);
                } else if (phase.startsWith("received-shop")) {
                    if (!(player.containerMenu instanceof DeviceMenu menu) || menu.getSlot(39).hasItem()) return;
                } else if (phase.equals("credited-eu")) {
                    if (!(player.containerMenu instanceof DeviceMenu menu) || menu.value(DeviceLayout.Field.PAID)<14600) return;
                    if (menu.value(DeviceLayout.Field.OFFER)!=7300) throw new IllegalStateException("Customer changed price");
                } else if (phase.startsWith("safe-both")) {
                    if (!(player.containerMenu instanceof DeviceMenu menu) || !menu.layout.name().equals(DeviceLayout.CHEST)
                            || !menu.getSlot(0).getItem().is(Items.DIAMOND) || !menu.getSlot(1).getItem().is(Items.EMERALD)
                            || !client.level.getBlockState(new BlockPos(8,78,8)).getValue(BlockStateProperties.LIT)) return;
                    safeId=menu.containerId;
                    safeState=menu.getStateId();
                } else if (phase.equals("safe-owner-leaves")) {
                    if (player.getScoreboardName().equals("IC2Alpha")) player.closeContainer();
                } else if (phase.equals("safe-one-viewer")) {
                    if (!client.level.getBlockState(new BlockPos(8,78,8)).getValue(BlockStateProperties.LIT)) return;
                    if (player.getScoreboardName().equals("IC2Alpha")) {
                        if (player.containerMenu!=player.inventoryMenu || client.gui.screen()!=null) return;
                    } else if (!(player.containerMenu instanceof DeviceMenu menu)
                            || menu.containerId!=safeId || !menu.layout.name().equals(DeviceLayout.CHEST)) return;
                } else if (phase.equals("safe-delayed")) {
                    // Clicks in flight still refer to the old menu, even if the close packet has arrived.
                    if (safeId<0 || !player.getScoreboardName().equals("IC2Beta")) throw new IllegalStateException(phase);
                    player.connection.send(new ServerboundContainerClickPacket(safeId,safeState,(short)0,(byte)0,
                            ContainerInput.QUICK_MOVE,Int2ObjectMaps.emptyMap(),HashedStack.EMPTY));
                    player.connection.send(new ServerboundContainerClickPacket(safeId,safeState,(short)1,(byte)1,
                            ContainerInput.SWAP,Int2ObjectMaps.emptyMap(),HashedStack.EMPTY));
                } else if (phase.equals("safe-revoked")) {
                    if (player.containerMenu!=player.inventoryMenu || client.gui.screen()!=null) return;
                    if (!player.getInventory().getItem(1).is(Items.STONE))
                        throw new IllegalStateException("Revoked user swapped safe slot");
                } else if (phase.startsWith("safe-view") || phase.equals("safe-shut")) {
                    boolean owner=player.getScoreboardName().equals("IC2Alpha");
                    boolean opened=client.level.getBlockState(new BlockPos(8,78,8)).getValue(BlockStateProperties.LIT);
                    if (phase.startsWith("safe-view")) {
                        if (!opened) return;
                        if (owner && (!(player.containerMenu instanceof DeviceMenu menu)
                                || !menu.layout.name().equals(DeviceLayout.CHEST) || !menu.getSlot(0).hasItem())) return;
                        if (!owner && player.containerMenu!=player.inventoryMenu) throw new IllegalStateException("Private safe opened");
                    } else if (owner) player.closeContainer();
                } else if (phase.equals("safe-closed")) {
                    if (player.containerMenu!=player.inventoryMenu ||
                            client.level.getBlockState(new BlockPos(8,78,8)).getValue(BlockStateProperties.LIT)) return;
                } else if (phase.equals("wear-before") || phase.equals("wear-after")) {
                    if (!player.getScoreboardName().equals("IC2Alpha")) throw new IllegalStateException("Wrong reconnect peer");
                    if (client.gui.overlay()!=null || !equipped(client)) return;
                    rejoinArmed=phase.equals("wear-before");
                } else throw new IllegalStateException(phase);
                last=phase;
                System.out.println("IC2_ACK "+phase+" DONE");
            } catch (Throwable error) {
                System.out.println("IC2_PEER_FAIL "+error);
                error.printStackTrace();
            }
        });
    }
    private Multiplayer() {}
}
