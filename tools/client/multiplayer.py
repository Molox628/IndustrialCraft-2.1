"""Two independent Minecraft clients on a disposable, whitelisted loopback server."""
import argparse
import contextlib
import hashlib
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import uuid

HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
from server_test import PROJECT, DEPS, server, prepare

JAVA=Path(os.environ["JAVA_HOME"])/"bin/java"
NAMES=("IC2Alpha","IC2Beta")


def profile(name):
    raw=hashlib.md5(("OfflinePlayer:"+name).encode()).digest()
    return {"uuid":str(uuid.UUID(bytes=raw,version=3)), "name":name}


def await_logs(peers,marker,timeout=18):
    deadline=time.monotonic()+timeout
    while True:
        pending=[]
        for home,proc,log in peers:
            text=log.read_text(errors='replace')
            if proc.poll() is not None or "IC2_PEER_FAIL" in text or "Crash report saved" in text:
                raise RuntimeError("Client error: "+str(log))
            if marker not in text:
                pending.append(home.name)
        if not pending: return
        if time.monotonic()>=deadline: raise RuntimeError(f"No {marker} from {pending}")
        time.sleep(.08)


def barrier(peers,phase):
    for home,proc,log in peers:
        (home/"phase.tmp").write_text(phase)
        (home/"phase.tmp").replace(home/"phase")
    await_logs(peers,"IC2_ACK "+phase+" DONE")
    print("Peers",len(peers),phase,flush=True)


def assert_server(game,check,label):
    output=game.batch(check+" run say IC2_OK_"+label)
    if "[Server] IC2_OK_"+label not in output:
        raise AssertionError(label+" "+output)


def exercise(game,peers):
    await_logs(peers,"IC2_PROBE_READY",100)
    game.batch("tick unfreeze","time set day","weather clear","gamemode survival @a",
               "fill 4 77 5 12 77 14 stone","tp IC2Alpha 8.0 78 10.5 180 23","tp IC2Beta 9.0 78 10.5 180 23",
               "clear @a","setblock 8 78 8 ic2:macerator","scoreboard objectives add checkqty dummy")
    barrier(peers,"open")
    total=0
    for run,count in enumerate((1,2,16,63,64,3)):
        game.batch(f'item replace block 8 78 8 container.1 with ic2:crushed_copper {count}')
        barrier(peers,f"loaded-{count}-{run}")
        barrier(peers,f"take-{run}")
        barrier(peers,f"empty-{run}")
        total+=count
        game.batch("execute store result score total checkqty run clear @a ic2:crushed_copper 0")
        assert_server(game,"execute unless items block 8 78 8 container.1 * "
                      f"if score total checkqty matches {total}",f"SHARED_{run}")
    print(f"PASS simultaneous Shift-click from 2 clients: {total} items in 6 batches",flush=True)
    game.batch("setblock 8 78 8 air destroy")
    barrier(peers,"closed")
    game.batch("clear @a","setblock 8 78 8 ic2:trade_o_mat","setblock 7 78 8 barrel",
               "item replace block 8 78 8 container.0 with minecraft:emerald 2",
               "item replace block 8 78 8 container.1 with minecraft:diamond 1",
               "item replace block 7 78 8 container.0 with minecraft:diamond 1",
               "item replace entity @a weapon.mainhand with minecraft:emerald 2")
    barrier(peers,"paid")
    barrier(peers,"buy-1")
    time.sleep(.7)
    game.batch("execute store result score goods checkqty run clear @a diamond 0",
               "execute store result score kept checkqty run clear @a emerald 0",
               "data get block 7 78 8 Items","data get block 8 78 8 Items")
    assert_server(game,'execute if score goods checkqty matches 1 if score kept checkqty matches 2'
                  ' if block 7 78 8 barrel{Items:[{id:"minecraft:emerald",count:2}]}'
                  ' unless items block 7 78 8 container.* diamond'
                  ' if items block 8 78 8 container.1 diamond', "TRADE")
    print("PASS exactly one payout for two buyers and one stock item, one price retained",flush=True)
    exercise_customers(game,peers)
    exercise_wrenches(game,peers)
    exercise_rejoin(game,peers)


def exercise_customers(game,peers):
    owner="12345678-1234-1234-1234-123456789012"
    reset=("setblock 8 78 8 air","setblock 7 78 8 air","kill @e[type=item]","clear @a")
    for kind,machine in (("shop","trade_o_mat"),("eu","energy_o_mat")):
        game.batch(*reset,"setblock 7 78 8 barrel",
                   f'setblock 8 78 8 ic2:{machine}{{ic2Owner:"{owner}",ic2Offer:7300}}',
                   "item replace block 8 78 8 container.0 with emerald 2",
                   "item replace entity @a inventory.0 with emerald 2")
        if kind=="shop":
            game.batch("item replace block 8 78 8 container.1 with diamond",
                       "item replace block 7 78 8 container.0 with diamond")
        barrier(peers,"ready-shop-"+kind)
        barrier(peers,"open-"+kind)
        barrier(peers,"customer-"+kind)
        barrier(peers,"deposit-"+kind)
        if kind=="shop":
            barrier(peers,"stock-shop")
            barrier(peers,"withdraw-shop")
            barrier(peers,"received-shop")
            game.batch("execute store result score goods checkqty run clear @a diamond 0",
                       "execute store result score kept checkqty run clear @a emerald 0")
            assert_server(game,'execute if score goods checkqty matches 1 if score kept checkqty matches 0'
                          ' if block 8 78 8 ic2:trade_o_mat{ic2TradeCount:1,Items:['
                          '{Slot:0b,id:"minecraft:emerald",count:2},{Slot:1b,id:"minecraft:diamond",count:1},'
                          '{Slot:2b,id:"minecraft:emerald",count:2}]} unless items block 8 78 8 container.3 *'
                          ' if block 7 78 8 barrel{Items:[{id:"minecraft:emerald",count:2}]}'
                          ' unless items block 7 78 8 container.* diamond', "CUSTOMER_TRADE")
            # Both screens remain open while the second order, already paid, is filled.
            game.batch("item replace block 7 78 8 container.3 with diamond")
            barrier(peers,"restocked-shop")
            barrier(peers,"withdraw-shop-again")
            barrier(peers,"received-shop-again")
            game.batch("execute store result score goods checkqty run clear @a diamond 0",
                       "execute store result score kept checkqty run clear @a emerald 0")
            assert_server(game,'execute if score goods checkqty matches 2 if score kept checkqty matches 0'
                          ' if block 8 78 8 ic2:trade_o_mat{ic2TradeCount:2,Items:['
                          '{Slot:0b,id:"minecraft:emerald",count:2},{Slot:1b,id:"minecraft:diamond",count:1}]}'
                          ' unless items block 8 78 8 container.2 * unless items block 8 78 8 container.3 *'
                          ' if block 7 78 8 barrel{Items:[{id:"minecraft:emerald",count:4}]}'
                          ' unless items block 7 78 8 container.* diamond', "CUSTOMER_RESTOCK")
        else:
            barrier(peers,"credited-eu")
            assert_server(game,'execute if block 8 78 8 ic2:energy_o_mat{ic2Offer:7300,ic2Credit:14600,'
                          'Items:[{Slot:0b,id:"minecraft:emerald",count:2}]} unless items block 8 78 8 container.1 *'
                          ' if block 7 78 8 barrel{Items:[{id:"minecraft:emerald",count:4}]}', "CUSTOMER_EU")
        game.batch(*reset)
        barrier(peers,"closed-"+kind)
    game.batch('setblock 8 78 8 ic2:personal_chest[facing=south]{ic2Owner:"'+profile(NAMES[0])["uuid"]+'"}',
               'item replace block 8 78 8 container.0 with diamond',
               'item replace block 8 78 8 container.1 with emerald 3',
               'item replace entity IC2Beta hotbar.1 with stone')
    barrier(peers,"open-safe")
    barrier(peers,"safe-view")
    # Only on this disposable loopback server. The owner and operator can view the same safe.
    game.batch("op IC2Beta")
    try:
        barrier(peers[1:],"open-safe-operator")
        barrier(peers,"safe-both")
        barrier(peers,"safe-owner-leaves")
        barrier(peers,"safe-one-viewer")
        assert_server(game,'execute if block 8 78 8 ic2:personal_chest[lit=true]',"SAFE_ONE_VIEWER")
        barrier(peers[:1],"open-safe-return")
        barrier(peers,"safe-both-again")
    finally:
        game.batch("deop IC2Beta")
    barrier(peers[1:],"safe-delayed")
    barrier(peers[1:],"safe-revoked")
    barrier(peers[1:],"open-safe-retry")
    barrier(peers,"safe-view-retry")
    assert_server(game,'execute if block 8 78 8 ic2:personal_chest[lit=true]{Items:['
                  '{Slot:0b,id:"minecraft:diamond",count:1},{Slot:1b,id:"minecraft:emerald",count:3}]}'
                  ' if items entity IC2Beta hotbar.1 stone unless items entity IC2Beta inventory.* diamond'
                  ' unless items entity IC2Beta hotbar.* diamond unless items entity IC2Beta hotbar.* emerald',
                  "SAFE_REVOKED")
    barrier(peers,"safe-shut")
    barrier(peers,"safe-closed")
    assert_server(game,'execute if block 8 78 8 ic2:personal_chest[lit=false] if items block 8 78 8 container.0 diamond',
                  "CUSTOMER_SAFE")
    print("PASS shared sales, protected templates and price, two safe viewers and operator revocation",flush=True)


def assert_drops(game,expected,tag):
    # Include items picked up between packets. Physical stacks may split or merge on the ground.
    for i,(item,count) in enumerate(expected.items()):
        selected='@e[type=item,nbt={Item:{id:"'+item+'"}}]'
        game.batch("scoreboard players set found checkqty 0",
                   f"execute as {selected} store result score @s checkqty run data get entity @s Item.count",
                   f"execute as {selected} run scoreboard players operation found checkqty += @s checkqty",
                   f"execute store result score held checkqty run clear @a {item} 0",
                   "scoreboard players operation found checkqty += held checkqty")
        assert_server(game,f"execute if score found checkqty matches {count}",tag+"_DROP_"+str(i))


def exercise_wrenches(game,peers):
    uuid=profile(NAMES[0])["uuid"]
    def try_tool(index,tool,name):
        game.batch(f"item replace entity {NAMES[index]} weapon.mainhand with ic2:{tool}")
        barrier(peers[index:index+1],"wrench."+tool.split("[")[0]+"."+name)
        time.sleep(.3)
    def electric(charge):
        return f"electric_wrench[minecraft:custom_data={{ic2Charge:{charge}}}]"
    def reset():
        game.batch("setblock 8 78 8 air","kill @e[type=item]","clear @a")
    # The owner's safe still contains four items. The operator's privileges have already expired.
    try_tool(0,"wrench","nonempty")
    game.batch("item replace entity IC2Beta armor.chest with ic2:batpack[custom_data={ic2Charge:40000}]")
    try_tool(1,electric(3000),"intruder")
    assert_server(game,'execute if block 8 78 8 ic2:personal_chest{Items:['
                  '{Slot:0b,id:"minecraft:diamond",count:1},{Slot:1b,id:"minecraft:emerald",count:3}]}'
                  ' if items entity IC2Alpha weapon.mainhand ic2:wrench[damage=0]'
                  ' if items entity IC2Beta weapon.mainhand ic2:electric_wrench[custom_data~{ic2Charge:3000}]'
                  ' unless entity @e[type=item]',"SAFE_WRENCH_DENIED")
    game.batch("data remove block 8 78 8 Items")
    try_tool(1,electric(3000),"private")
    assert_server(game,'execute if block 8 78 8 ic2:personal_chest '
                  'if items entity IC2Beta weapon.mainhand ic2:electric_wrench[custom_data~{ic2Charge:3000}]'
                  ' if items entity IC2Beta armor.chest ic2:batpack[custom_data~{ic2Charge:40000}]'
                  ' unless entity @e[type=item]',"SAFE_WRENCH_PRIVATE")
    try_tool(0,"wrench","empty")
    assert_server(game,'execute if block 8 78 8 air if items entity IC2Alpha weapon.mainhand ic2:wrench[damage=10]',
                  "SAFE_WRENCH_REMOVED")
    assert_drops(game,{"ic2:personal_chest":1},"SAFE")
    reset()
    game.batch('setblock 8 78 8 ic2:trade_o_mat[lit=true,facing=south]{ic2Owner:"'+uuid+'",Items:['
               '{Slot:0b,id:"minecraft:emerald",count:8},{Slot:1b,id:"minecraft:diamond",count:3},'
               '{Slot:2b,id:"minecraft:emerald",count:6},{Slot:3b,id:"minecraft:diamond",count:5}]}')
    try_tool(1,"wrench","foreign_shop")
    assert_server(game,'execute if block 8 78 8 ic2:trade_o_mat[lit=true] unless entity @e[type=item]'
                  ' if items entity IC2Beta weapon.mainhand ic2:wrench[damage=0]',"SHOP_WRENCH_PRIVATE")
    try_tool(0,"wrench","shop")
    assert_server(game,'execute if block 8 78 8 air if items entity IC2Alpha weapon.mainhand ic2:wrench[damage=10]',
                  "SHOP_WRENCH_REMOVED")
    assert_drops(game,{"ic2:trade_o_mat":1,"ic2:remote_interface_upgrade":1,
                       "minecraft:emerald":14,"minecraft:diamond":8},"SHOP")
    reset()
    game.batch('setblock 8 78 8 ic2:energy_o_mat[facing=south]{ic2Owner:"'+uuid+'",Items:['
               '{Slot:0b,id:"minecraft:emerald",count:8},{Slot:1b,id:"minecraft:emerald",count:1},'
               '{Slot:2b,id:"ic2:advanced_re_battery",count:1},{Slot:5b,id:"ic2:transformer_upgrade",count:2}]}')
    game.batch("item replace entity @a armor.chest with ic2:batpack[custom_data={ic2Charge:40000}]")
    try_tool(1,electric(4000),"foreign_energy")
    assert_server(game,'execute if block 8 78 8 ic2:energy_o_mat unless entity @e[type=item]'
                  ' if items entity IC2Beta weapon.mainhand ic2:electric_wrench[custom_data~{ic2Charge:4000}]'
                  ' if items entity IC2Beta armor.chest ic2:batpack[custom_data~{ic2Charge:40000}]',
                  "EU_WRENCH_PRIVATE")
    try_tool(0,electric(999),"low")
    assert_server(game,'execute if block 8 78 8 ic2:energy_o_mat unless entity @e[type=item]'
                  ' if items entity IC2Alpha weapon.mainhand ic2:electric_wrench[custom_data~{ic2Charge:999}]'
                  ' if items entity IC2Alpha armor.chest ic2:batpack[custom_data~{ic2Charge:40000}]',
                  "EU_WRENCH_LOW")
    try_tool(0,electric(3000),"charged")
    assert_server(game,'execute if block 8 78 8 air'
                  ' if items entity IC2Alpha weapon.mainhand ic2:electric_wrench[custom_data~{ic2Charge:12000}]'
                  ' if items entity IC2Alpha armor.chest ic2:batpack[custom_data~{ic2Charge:30000}]',
                  "EU_WRENCH_REMOVED")
    assert_drops(game,{"ic2:energy_o_mat":1,"minecraft:emerald":9,
                       "ic2:advanced_re_battery":1,"ic2:transformer_upgrade":2},"EU")
    print("PASS wrench ownership, refusal cost, inventory and block drop counts",flush=True)


def exercise_rejoin(game,peers):
    # Restrict the reconnect to the dedicated test profile and this one whitelisted loopback world.
    first=peers[:1]
    home,proc,log=first[0]
    game.batch("clear @a","kill @e[type=item]","tp IC2Alpha 8 78 10 180 0",
               "item replace entity IC2Alpha armor.head with ic2:nano_helmet[custom_data={ic2Charge:22334,HudMode:2s}]",
               "item replace entity IC2Alpha armor.chest with minecraft:diamond_chestplate[damage=12,"
               "custom_data={hasIC2Jetpack:1b,ic2Charge:14237,owner:51}]",
               "item replace entity IC2Alpha weapon.offhand with ic2:diamond_drill[custom_data={ic2Charge:530}]")
    barrier(first,"wear-before")
    game.batch("kick IC2Alpha equipment-reconnect")
    until=time.monotonic()+12
    while "[Server] IC2_PEER_OFFLINE" not in game.batch("execute unless entity @a[name=IC2Alpha] run say IC2_PEER_OFFLINE"):
        if time.monotonic()>=until: raise RuntimeError("First player did not leave the test world")
        time.sleep(.1)
    assert_server(game,"execute if entity @a[name=IC2Beta] unless entity @e[type=item]","OFFLINE_BALANCE")
    (home/"phase.tmp").write_text("wear-after")
    (home/"phase.tmp").replace(home/"phase")
    try:
        await_logs(first,"IC2_ACK wear-after DONE",22)
        print("Reconnected the same client through ConnectScreen",flush=True)
    except RuntimeError as exc:
        # Some loader combinations can leave the disconnect screen waiting for a button.
        # Only retry a disconnected, healthy client. A crash, mismatch or probe error is a failure.
        if not str(exc).startswith("No IC2_ACK wear-after") or proc.poll() is not None:
            raise
        assert_server(game,"execute unless entity @a[name=IC2Alpha]","RECONNECT_RETRY_OFFLINE")
        print("Disconnected profile waiting for UI, retrying the same loopback Quick Play command",flush=True)
        proc.terminate()
        try: proc.wait(15)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait()
        second=log.with_name("IC2Alpha-rejoined.log")
        with second.open("w") as output:
            replacement=subprocess.Popen(proc.args,cwd=home,stdout=output,stderr=subprocess.STDOUT)
        peers[0]=(home,replacement,second)
        await_logs(peers[:1],"IC2_ACK wear-after DONE",100)
    assert_server(game,"execute if entity @a[name=IC2Beta] if items entity IC2Alpha armor.chest "
                  "minecraft:diamond_chestplate[damage=12,custom_data~{hasIC2Jetpack:1b,ic2Charge:14237,owner:51}]"
                  " if items entity IC2Alpha armor.head ic2:nano_helmet[custom_data~{ic2Charge:22334,HudMode:2s}]"
                  " if items entity IC2Alpha weapon.offhand ic2:diamond_drill[custom_data~{ic2Charge:530}]"
                  " unless items entity IC2Alpha inventory.* ic2:jetpack_electric"
                  " unless items entity IC2Alpha hotbar.* ic2:jetpack_electric"
                  " unless entity @e[type=item]","CONNECTED_BALANCE")
    print("PASS rejoin with equipped jetpack, chest wear, HUD and off-hand EU",flush=True)


def platform(loader):
    if loader=="fabric":
        cp=os.environ["IC2_FABRIC_CLIENT_CP"]
        args=["-XstartOnFirstThread","-cp",cp,"net.fabricmc.loader.impl.launch.knot.KnotClient",
              "--accessToken","0","--assetsDir",os.environ["IC2_ASSETS"],"--assetIndex","36","--version","26.4"]
    else:
        md=PROJECT/"neoforge/build/moddev"
        entries=(md/"clientRunClasspath.txt").read_text().splitlines()[1].split(os.pathsep)
        cp=os.pathsep.join(s for s in entries if not any(k in s for k in
            ("/neoforge/build/classes/","/neoforge/build/resources/","/common/build/libs/","/build/libs/ic2-api-")))
        args=["-cp",cp,"@"+str(md/"clientRunVmArgs.txt"),"net.neoforged.devlaunch.Main","@"+str(md/"clientRunProgramArgs.txt")]
    return cp,args


def run(loader):
    cp,args=platform(loader)
    reports=PROJECT/"build/reports"
    reports.mkdir(parents=True,exist_ok=True)
    folder=Path(tempfile.mkdtemp(prefix=f"peers-{loader}-",dir=reports))
    print("Logs:", folder,flush=True)
    with tempfile.TemporaryDirectory(dir=folder) as path:
        tmp=Path(path)
        home=tmp/"server"
        home.mkdir()
        cmd=prepare(home,loader,JAVA)
        with socket.socket() as port:
            port.bind(("127.0.0.1",0))
            address="127.0.0.1:"+str(port.getsockname()[1])
        props=home/"server.properties"
        cfg=props.read_text()
        if "server-ip=127.0.0.1\n" not in cfg or "white-list=true\n" not in cfg:
            raise ValueError("The test requires loopback and whitelist")
        props.write_text(cfg.replace("server-port=0","server-port="+address.split(":")[1])+
                         "online-mode=false\nenforce-secure-profile=false\nspawn-protection=0\n")
        (home/"whitelist.json").write_text(json.dumps([profile(n) for n in NAMES]))
        plugin=tmp/"probe.jar"
        subprocess.run([sys.executable,"-B",str(HERE/"build_probe.py"),loader,"--classpath",
                        cp+os.pathsep+str(home/"mods/*"),"--out",str(plugin)],check=True)
        with server(home,cmd,folder/"server.log") as game,contextlib.ExitStack() as files:
            peers=[]
            try:
                game.batch("tick unfreeze")
                for name in NAMES:
                    client=tmp/name
                    shutil.copytree(home/"mods",client/"mods")
                    if (home/"ic2/import").is_dir():
                        shutil.copytree(home/"ic2/import",client/"ic2/import")
                    shutil.copy(plugin,client/"mods")
                    (client/"ic2-local-probe").touch()
                    (client/"config").mkdir()
                    (client/"config/fml.toml").write_text("earlyWindowControl = false\n")
                    (client/"options.txt").write_text("lang:ru_ru\nrenderDistance:3\npauseOnLostFocus:false\n"
                        "onboardAccessibility:false\nskipMultiplayerWarning:true\nsoundCategory_master:0.0\nmaxFps:30\n")
                    log=folder/(name+".log")
                    output=files.enter_context(log.open("w"))
                    command=[str(JAVA),"-Xmx2G","-XX:ActiveProcessorCount=4","-Duser.language=en",
                             "-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=1","-Dhttps.proxyHost=127.0.0.1",
                             "-Dhttps.proxyPort=1","-Dic2.runProbe=true","-Dic2.peers="+address,*args,
                             "--username",name,"--uuid",profile(name)["uuid"],"--gameDir",str(client),
                             "--width","640","--height","400","--quickPlayMultiplayer",address]
                    proc=subprocess.Popen(command,cwd=client,stdout=output,stderr=subprocess.STDOUT)
                    peers.append((client,proc,log))
                exercise(game,peers)
            finally:
                for _,proc,_ in peers:
                    if proc.poll() is None: proc.terminate()
                for _,proc,_ in peers:
                    try: proc.wait(15)
                    except subprocess.TimeoutExpired:
                        proc.kill()
                        proc.wait()


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("loader",choices=["fabric","neoforge"])
    parser.add_argument("--accept-eula",action="store_true",required=True)
    run(parser.parse_args().loader)
