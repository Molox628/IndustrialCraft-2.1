package ic2.legacy;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

@Mod(modid="ic2_legacy_impacts", name="IC2 tool observations", version="1",
        dependencies="required-after:ic2", acceptableRemoteVersions="*", serverSideOnly=true)
public class LegacyImpacts {
    private static final Map<Class<?>,Map<String,List<Method>>> METHODS = new HashMap<>();
    private static Class<?> t(String type) throws Exception { return Class.forName(type); }
    private static Object constant(String type, String field) throws Exception {
        return t(type).getField(field).get(null);
    }
    private static Object call(Object obj, String name, Object... args) throws Exception {
        Class<?> type = obj instanceof Class ? (Class<?>)obj : obj.getClass();
        Map<String,List<Method>> methods = METHODS.computeIfAbsent(type, k -> {
            Map<String,List<Method>> m = new HashMap<>();
            for (Method method:k.getMethods()) m.computeIfAbsent(method.getName(), n -> new ArrayList<>()).add(method);
            return m;
        });
        for (Method method:methods.getOrDefault(name,Collections.emptyList())) {
            if (method.getParameterCount()!=args.length) continue;
            try { return method.invoke(obj,args); }
            catch (IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(type.getName()+"."+name);
    }
    private static void counter(Object obj, String type, String name, int value) throws Exception {
        Field field = t(type).getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(obj,value);
    }
    private Object world,server,manager,empty;
    private Object[] equipment;
    private final String[] part = {"boots","leggings","chestplate","helmet"};
    private final String[] iron = {"field_151167_ab","field_151165_aa","field_151030_Z","field_151028_Y"};
    private final String[] diamond = {"field_151175_af","field_151173_ae","field_151163_ad","field_151161_ac"};
    private PrintWriter out,errors;
    private Set<String> seen = new HashSet<>();

    // A real EntityPlayerMP, not the always-invulnerable Forge FakePlayer. No socket is opened.
    private Object player(boolean attacker) throws Exception {
        Class<?> profile = t("com.mojang.authlib.GameProfile"), mp = t("net.minecraft.entity.player.EntityPlayerMP");
        String name = attacker ? "ProbeAttacker" : "ProbeTarget";
        Object auth = profile.getConstructor(UUID.class,String.class).newInstance(UUID.nameUUIDFromBytes(name.getBytes("UTF-8")),name);
        Class<?> input = t("net.minecraft.server.management.PlayerInteractionManager");
        Class<?> game = t("net.minecraft.server.MinecraftServer");
        Object control = input.getConstructor(t("net.minecraft.world.World")).newInstance(world);
        Object player = mp.getConstructor(game,t("net.minecraft.world.WorldServer"),profile,input).newInstance(server,world,auth,control);
        Class<?> dir=t("net.minecraft.network.EnumPacketDirection"), net=t("net.minecraft.network.NetworkManager");
        Object buffer=net.getConstructor(dir).newInstance(dir.getEnumConstants()[0]);
        t("net.minecraft.network.NetHandlerPlayServer").getConstructor(game,net,mp).newInstance(server,buffer,player);
        counter(player,mp.getName(),"field_147101_bU",0);
        counter(player,"net.minecraft.entity.EntityLivingBase","field_184617_aD",100);
        player.getClass().getField("field_70122_E").setBoolean(player,true);
        call(player,"func_70107_b",attacker ? 0.5 : 1.5,64.,0.5);
        return player;
    }
    private Object target(String kind) throws Exception {
        if (kind.equals("player")) return player(false);
        String mob = kind.equals("cow") ? "passive.EntityCow" : kind.equals("zombie") ? "monster.EntityZombie" : "monster.EntityIronGolem";
        Object target=t("net.minecraft.entity."+mob).getConstructor(t("net.minecraft.world.World")).newInstance(world);
        call(target,"func_70107_b",1.5,64.,0.5);
        return target;
    }
    private Object attribute(Object entity, String field) throws Exception {
        return call(entity,"func_110148_a",constant("net.minecraft.entity.SharedMonsterAttributes",field));
    }
    private Object stack(String name, int charge) throws Exception {
        Object stack=call(constant("ic2.core.ref.ItemName",name),"getItemStack");
        if (charge>0) {
            call(manager,"charge",stack,(double)charge,Integer.MAX_VALUE,true,false);
            if (charge!=eu(stack)) throw new IllegalStateException("Energy cap "+name+" "+eu(stack));
        }
        return stack;
    }
    private int eu(Object stack) throws Exception {
        return stack==empty ? -1 : ((Number)call(manager,"getCharge",stack)).intValue();
    }
    private void equip(Object entity,Object stack,int slot) throws Exception {
        call(entity,"func_184201_a",equipment[slot],stack);
        // This is the same attribute map update normally scheduled at the next equipment tick.
        Object attributes = call(stack,"func_111283_C",equipment[slot]);
        call(call(entity,"func_110140_aT"),"func_111147_b",attributes);
    }
    private boolean powered(Object stack) throws Exception {
        Object tag = call(stack,"func_77978_p");
        return tag!=null && (Boolean)call(tag,"func_74767_n","active");
    }
    private void armour(Object target,String armor) throws Exception {
        if (armor.equals("none")) return;
        for (int i=0;i<4;i++) {
            Object stack;
            if (armor.equals("iron")||armor.equals("diamond")) {
                Object item=constant("net.minecraft.init.Items",(armor.equals("iron")?iron:diamond)[i]);
                stack=t("net.minecraft.item.ItemStack").getConstructor(t("net.minecraft.item.Item")).newInstance(item);
            } else if (armor.equals("hazmat")) {
                stack=stack((i==0?"rubber":"hazmat")+"_"+part[i],0);
            } else {
                stack=stack(armor.replace("_empty","")+"_"+part[i],armor.endsWith("_empty")?0:100000);
            }
            equip(target,stack,i+2);
        }
    }
    private void test(String kind,String armor,String effect,String tool,int charge,boolean active) throws Exception {
        Object source=player(true), target=target(kind);
        call(attribute(target,"field_111267_a"),"func_111128_a",200.);
        call(target,"func_70606_j",200f);
        armour(target,armor);
        Object weapon = tool.equals("empty")?empty:stack(tool,charge);
        if (active) {
            Object tag=call(weapon,"func_77978_p");
            if (tag==null) tag=t("net.minecraft.nbt.NBTTagCompound").getConstructor().newInstance();
            call(tag,"func_74757_a","active",true);
            call(weapon,"func_77982_d",tag);
        }
        equip(source,weapon,0);
        if (!effect.equals("none")) {
            boolean strength=effect.equals("strength");
            Object potion=constant("net.minecraft.init.MobEffects",strength?"field_76420_g":"field_76429_m");
            Object status=t("net.minecraft.potion.PotionEffect").getConstructor(t("net.minecraft.potion.Potion"),int.class,int.class).newInstance(potion,200,0);
            call(strength?source:target,"func_70690_d",status);
        }
        if ((Float)call(source,"func_184825_o",0.5f)!=1f) throw new IllegalStateException("Cold attack");
        if (eu(weapon)!=charge || powered(weapon)!=active) throw new IllegalStateException("Setup");
        Object damage=call(attribute(source,"field_111264_e"),"func_111126_e");
        Object before=call(target,"func_110143_aJ");
        String key=kind+"\t"+armor+"\t"+effect+"\t"+tool+"\t"+charge+"\t"+active;
        String failure="";
        try { call(source,"func_71059_n",target); }
        catch (InvocationTargetException e) {
            Throwable cause=e.getCause();
            // Keep only the original failure at ItemNanoSaber.hitEntity. Fail on setup or unrelated errors.
            if (!(cause instanceof NullPointerException) || !Arrays.stream(cause.getStackTrace()).anyMatch(x ->
                x.getClassName().equals("ic2.core.item.tool.ItemNanoSaber") && x.getMethodName().equals("func_77644_a"))) throw e;
            failure=cause.getClass().getSimpleName();
            if (seen.add(failure+" "+cause.getStackTrace()[0])) {
                errors.println(key);
                cause.printStackTrace(errors);
            }
        }
        String result=key+"\t"+damage+"\t"+before+"\t"+call(target,"func_110143_aJ")+"\t"+eu(weapon)+"\t"+powered(weapon);
        for(int i=0;i<4;i++) {
            Object stack=call(target,"func_184582_a",equipment[i+2]);
            Object remaining=armor.equals("none")?-1:stack==null||(Boolean)call(stack,"func_190926_b")?-2:
                armor.startsWith("nano")||armor.startsWith("quantum")?eu(stack):call(stack,"func_77952_i");
            result+="\t"+remaining;
        }
        out.println(result+"\t"+failure);
    }
    @Mod.EventHandler public void start(FMLServerStartedEvent event) throws Exception {
        if(!Files.isRegularFile(Paths.get("crafting.scratch")))throw new IllegalStateException("Isolated test world only");
        world=call(t("net.minecraftforge.common.DimensionManager"),"getWorld",0);
        server=call(world,"func_73046_m");
        manager=constant("ic2.api.item.ElectricItem","manager");
        empty=constant("net.minecraft.item.ItemStack","field_190927_a");
        equipment=t("net.minecraft.inventory.EntityEquipmentSlot").getEnumConstants();
        try(PrintWriter records=new PrintWriter("impacts.tsv","UTF-8"); PrintWriter err=new PrintWriter("errors.txt","UTF-8")){
            out=records;errors=err;
            out.println("target\tarmor\teffect\ttool\tcharge\tactive\tbaseDamage\thpBefore\thpAfter\tchargeAfter\tactiveAfter\tboots\tleggings\tchestplate\thelmet\terror");
            for(String target:new String[]{"cow","zombie","iron_golem","player"})
                for(String armor:new String[]{"none","iron","diamond","nano","quantum","nano_empty","quantum_empty","hazmat"})
                    for(String effect:new String[]{"none","strength","resistance"}){
                        test(target,armor,effect,"empty",-1,false);
                        test(target,armor,effect,"drill",1000,false);
                        test(target,armor,effect,"diamond_drill",1000,false);
                        for(int charge:new int[]{0,99,100,101,10000}) test(target,armor,effect,"chainsaw",charge,false);
                        test(target,armor,effect,"nano_saber",1000,false);
                        for(int charge:new int[]{0,399,400,401,2399,2400,4399,4400,6399,6400,8399,8400,160000}) test(target,armor,effect,"nano_saber",charge,true);
                    }
        }
        Files.createFile(Paths.get("crafting.pass"));
    }
}
