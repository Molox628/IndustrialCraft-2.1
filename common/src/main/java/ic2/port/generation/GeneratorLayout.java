package ic2.port.generation;

import ic2.port.logic.Guidef;
import ic2.port.steam.SteamMachine;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Physical inventory indices stay compatible with 26.4 saves. Screen indices follow IC2's containers. */
public record GeneratorLayout(String name, int height, boolean dynamic, boolean playerFirst, boolean title,
                              List<Cell> cells, List<Guidef.Widget> widgets) {
    public record Cell(int index, int x, int y, String role) {
        public int maxCount() {
            return switch (role) {
                case "rod","vent","motor","turbine" -> 1;
                default -> 64;
            };
        }
        public boolean output() { return role.equals("output") || role.equals("recover"); }
    }
    public record Adjustment(int x,int y,boolean pressure,int change) {}
    public static final List<Adjustment> CONTROLS=buttons();
    private static final Map<String,GeneratorLayout> ALL=build();

    private static List<Adjustment> buttons() {
        var controls=new ArrayList<Adjustment>();
        for (int i=0,step=1000;i<4;i++,step/=10) {
            controls.add(new Adjustment(92+10*i,186,false,-step));
            controls.add(new Adjustment(92+10*i,162,false,step));
            if (i<3) {
                controls.add(new Adjustment(23+10*i,49,true,-step/10));
                controls.add(new Adjustment(23+10*i,25,true,step/10));
            }
        }
        return List.copyOf(controls);
    }
    private static Map<String,GeneratorLayout> build() {
        Map<String,GeneratorLayout> all=new HashMap<>();
        for (var kind:Generation.values()) {
            if (kind==Generation.CREATIVE_GENERATOR || kind==Generation.MANUAL_KINETIC_GENERATOR) continue;
            all.put(kind.id(),layout(kind.id()));
        }
        for (var type:SteamMachine.Type.values()) all.put(type.id(),layout(type.id()));
        return Map.copyOf(all);
    }
    public static GeneratorLayout of(String name) {
        var result=ALL.get(name);
        if (result==null) throw new IllegalArgumentException("No generator menu for "+name);
        return result;
    }
    public static Map<String,GeneratorLayout> all() { return ALL; }
    public int mask() {
        int mask=0;
        for (var c:cells) mask |= 1<<c.index();
        return mask;
    }
    public boolean playerInventory() { return !name.equals("steam_generator"); }
    public int playerY() { return height-82; }

    private static GeneratorLayout dynamic(String name,Map<String,int[]> groups) {
        var xml=Guidef.load(name,groups);
        var cells=new ArrayList<Cell>();
        if (xml.width()!=176 || xml.inventoryX()!=8 || xml.inventoryY()!=xml.height()-82)
            throw new IllegalStateException("Unsupported generator layout "+name);
        for (var c:xml.slots()) {
            String role=switch (c.group()) {
                case "fuel" -> name.equals("rt_generator") ? "rod" : name.equals("water_generator") ? "water" : "fuel";
                default -> c.group();
            };
            cells.add(new Cell(c.index(),c.x(),c.y(),role));
        }
        return new GeneratorLayout(name,xml.height(),true,false,xml.inventoryTitle(),List.copyOf(cells),xml.widgets());
    }
    private static int[] slots(int... indices) { return indices; }
    private static GeneratorLayout fixed(String name,int height,Cell... cells) {
        return new GeneratorLayout(name,height,false,true,false,List.of(cells),List.of());
    }
    private static GeneratorLayout layout(String name) {
        return switch (name) {
            case "wind_generator","solar_generator" -> dynamic(name,Map.of("charge",slots(8)));
            case "geo_generator","semifluid_generator" ->
                    dynamic(name,Map.of("fluidSlot",slots(0),"output",slots(1),"charge",slots(8)));
            case "kinetic_generator","stirling_generator","steam_repressurizer" -> dynamic(name,Map.of());
            case "solid_heat_generator" -> dynamic(name,Map.of("fuel",slots(0),"output",slots(1)));
            case "water_generator" -> dynamic(name,Map.of("fuel",slots(0),"charge",slots(8)));
            case "rt_generator" -> dynamic(name,Map.of("fuel",slots(0,1,2,3,4,5)));
            case "rt_heat_generator" -> {
                Cell[] slots=new Cell[6];
                for (int i=0;i<6;i++) slots[i]=new Cell(i,62+18*(i%3),27+18*(i/3),"rod");
                yield fixed(name,166,slots);
            }
            case "electric_kinetic_generator" -> {
                Cell[] slots=new Cell[11];
                for (int i=0;i<10;i++) slots[i]=new Cell(i,44+18*(i%5),27+18*(i/5),"motor");
                slots[10]=new Cell(10,8,62,"discharge");
                yield fixed(name,166,slots);
            }
            case "stirling_kinetic_generator" -> fixed(name,204,new Cell(0,8,103,"fluidSlot"),
                    new Cell(1,26,103,"output"),new Cell(2,134,103,"empty"),new Cell(3,152,103,"output"),
                    new Cell(4,62,103,"upgrade"), new Cell(5,80,103,"upgrade"),new Cell(6,98,103,"upgrade"));
            case "fluid_heat_generator" -> fixed(name,166,new Cell(0,27,21,"fluidSlot"),new Cell(1,27,54,"output"));
            case "solar_distiller" -> fixed(name,184,new Cell(0,17,27,"fluidSlot"),new Cell(2,136,64,"empty"),
                    new Cell(1,17,45,"output"),new Cell(3,136,82,"output"),
                    new Cell(4,152,8,"upgrade"),new Cell(5,152,26,"upgrade"));
            case "fermenter" -> fixed(name,184,new Cell(0,14,46,"fluidSlot"),new Cell(1,14,64,"output"),
                    new Cell(2,148,43,"empty"),new Cell(3,148,61,"output"),new Cell(8,86,83,"output"),
                    new Cell(4,125,83,"upgrade"),new Cell(5,143,83,"upgrade"));
            case "condenser" -> fixed(name,184,new Cell(0,8,44,"discharge"),
                    new Cell(2,26,73,"empty"), new Cell(3,134,73,"output"),new Cell(8,152,73,"upgrade"),
                    new Cell(4,26,26,"vent"),new Cell(6,26,44,"vent"),
                    new Cell(5,134,26,"vent"),new Cell(7,134,44,"vent"));
            case "steam_kinetic_generator" -> fixed(name,166,new Cell(5,152,26,"upgrade"),new Cell(4,80,26,"turbine"));
            case "steam_generator" -> fixed(name,220);
            default -> throw new IllegalArgumentException(name);
        };
    }
}
