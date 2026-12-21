package ic2.port.logic;

import ic2.port.config.ExperimentalConfig;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/** Replay the 2.8.222 recipe graph before looking up the corresponding modern registry IDs. */
final class ExperimentalUu {
    private record Quantity(int node, int count) {}
    private record Node(String old, int meta, String id) {}
    private record Rule(double cost, Quantity[][] inputs, Quantity[] outputs, char origin) {
        boolean allowed(RecipePolicy filters) {
            for (Quantity output:outputs) {
                Node node=NODES.get(output.node);
                if (!filters.transformation(origin,node.id,node.old,node.meta)) return false;
            }
            return true;
        }
    }
    private static final List<Node> NODES = new ArrayList<>();
    private record Base(int node, String key, double value) {}
    private record Mapping(int node, String target) {}
    private static final List<Rule> RULES = new ArrayList<>();
    private static final List<Base> BASE = new ArrayList<>();
    private static final Map<String, Mapping> ITEMS = new HashMap<>();
    private static final int SIZE;

    static {
        List<String> data = Recipes.lines("uu-graph.tsv");
        SIZE = Integer.parseInt(data.getFirst());
        for (int i=1; i<data.size(); i++) {
            String[] columns = data.get(i).split("\\t",-1);
            switch (columns[0]) {
                case "N" -> NODES.add(new Node(columns[1],Integer.parseInt(columns[2]),columns[3]));
                case "B" -> BASE.add(new Base(Integer.parseInt(columns[1]), columns[2], Double.parseDouble(columns[3])));
                case "R","S","I","V" -> {
                    Quantity[][] inputs = new Quantity[columns.length-3][];
                    for (int n=0; n<inputs.length; n++) inputs[n] = quantities(columns[n+3]);
                    RULES.add(new Rule(Double.parseDouble(columns[1]), inputs, quantities(columns[2]),columns[0].charAt(0)));
                }
                case "M" -> ITEMS.put(columns[1],new Mapping(Integer.parseInt(columns[2]),columns[3]));
                default -> throw new IllegalArgumentException("Unknown IC2 UU rule at line " + (i+1));
            }
        }
    }

    private static Quantity[] quantities(String encoded) {
        if (encoded.isEmpty()) return new Quantity[0];
        String[] fields=encoded.split(",");
        Quantity[] result=new Quantity[fields.length];
        for (int n=0;n<fields.length;n++) {
            String[] pair=fields[n].split(":");
            int index=Integer.parseInt(pair[0]);
            int count=Integer.parseInt(pair[1]);
            if (index<0 || index>=SIZE || count<=0) throw new IllegalArgumentException("Invalid UU quantity");
            result[n]=new Quantity(index,count);
        }
        return result;
    }

    static boolean mapped(String id) { return ITEMS.containsKey(id); }
    static String pattern(String id) {
        Mapping match = ITEMS.get(id);
        return match == null ? id : match.target;
    }

    private static final String WORLD="balance/uu-values/world scan/";
    private static final String PRESET="balance/uu-values/predefined/";
    private final double[] values=new double[SIZE];

    ExperimentalUu() { this((item,tag) -> false); }

    ExperimentalUu(BiPredicate<String,String> hasTag) {
        this(hasTag,RecipePolicy.current());
    }

    ExperimentalUu(BiPredicate<String,String> hasTag, RecipePolicy filters) {
        if (NODES.size()!=SIZE) throw new IllegalStateException("Wrong number of UU nodes");
        // All nodes except the six original blacklist entries appear as alternatives in
        // RecyclerResolver. A custom whitelist can make those six eligible too.
        RecyclerPolicy policy = new RecyclerPolicy();
        var choices = new ArrayList<Quantity>();
        for (int i=0; i<SIZE; i++) {
            Node node=NODES.get(i);
            if (policy.eligible(node.id,node.old,node.meta,hasTag)) choices.add(new Quantity(i,8));
        }
        Quantity[][] scrap = { choices.toArray(Quantity[]::new) };
        Arrays.fill(values,Double.POSITIVE_INFINITY);
        boolean custom=ExperimentalConfig.entries().keySet().stream().anyMatch(k -> k.startsWith(WORLD));
        for (Base seed:BASE) {
            boolean iridium = seed.key.startsWith("IC2:misc_resource#iridium_");
            double value=ExperimentalConfig.number((iridium ? PRESET : WORLD) + seed.key,
                    iridium || !custom ? seed.value : Double.POSITIVE_INFINITY);
            set(seed.node,value);
        }
        for (String key:ExperimentalConfig.entries().keySet()) {
            String prefix = key.startsWith(PRESET) ? PRESET : key.startsWith(WORLD) ? WORLD : null;
            if (prefix==null) continue;
            Mapping item=ITEMS.get(key.substring(prefix.length()).replace("IC2:","ic2:"));
            if (item!=null && item.node>=0 && !item.target.isEmpty())
                set(item.node, ExperimentalConfig.number(key,Double.POSITIVE_INFINITY));
        }
        // A wildcard has already been expanded to its legacy metadata variants by tools/uu.py.
        // The count belongs to each alternative, not to the ingredient group.
        var active = filters.configured() ? RULES.stream().filter(r -> r.allowed(filters)).toList() : RULES;
        boolean changed;
        do {
            changed=false;
            for (Rule rule:active) {
                double sum=rule.cost;
                for (Quantity[] group:rule.origin=='S' ? scrap : rule.inputs) {
                    double best=Double.POSITIVE_INFINITY;
                    for (Quantity choice:group)
                        best=Math.min(best,values[choice.node]*choice.count);
                    sum+=best;
                    if (!Double.isFinite(sum)) break;
                }
                if (!Double.isFinite(sum)) continue;
                for (Quantity output:rule.outputs) {
                    double price=sum/output.count;
                    if (values[output.node]-price>1e-9) {
                        values[output.node]=price;
                        changed=true;
                    }
                }
            }
        } while (changed);
    }

    private void set(int node,double value) {
        if (value>0 && Double.isFinite(value)) values[node]=Math.min(values[node],value);
    }

    double value(int node) { return values[node]; }
    int size() { return values.length; }

    void populate(Map<String,Double> result) {
        ITEMS.forEach((key,mapping) -> {
            if (mapping.node<0 || !key.equals(mapping.target) || !Double.isFinite(values[mapping.node]))
                result.remove(key);
            else result.put(key,values[mapping.node]);
        });
    }
}
