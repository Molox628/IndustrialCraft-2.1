"""Two IC2 reactor coolant injectors, for a frozen, disposable test world."""
from advanced_test import module
from equipment_test import require


def verify(game):
    pull = module(6, 'id:"minecraft:lapis_block"', pull=True)
    game.batch(
        "setblock 3 218 3 ic2:nuclear_reactor",
        "item replace block 3 218 3 container.0 with ic2:rsh_condensator[minecraft:damage=17000]",
        "item replace block 3 218 3 container.1 with ic2:rsh_condensator[minecraft:damage=17001]",
        "item replace block 3 218 3 container.2 with ic2:rsh_condensator[minecraft:damage=18000]",
        "item replace block 3 218 3 container.9 with ic2:lzh_condensator[minecraft:damage=85001]",
        "setblock 4 218 3 ic2:rci_rsh[facing=east]{ic2Energy:1000}",
        "item replace block 4 218 3 container.8 with redstone_block 3",
        # LZH must target the core through the chamber below its back.
        "setblock 8 217 3 ic2:nuclear_reactor",
        "setblock 8 218 3 ic2:reactor_chamber",
        "item replace block 8 217 3 container.0 with ic2:lzh_condensator[minecraft:damage=85000]",
        "item replace block 8 217 3 container.1 with ic2:lzh_condensator[minecraft:damage=85001]",
        "item replace block 8 217 3 container.2 with ic2:lzh_condensator[minecraft:damage=99999]",
        "setblock 8 219 3 ic2:rci_lzh[facing=up]{ic2Energy:2000}",
        "item replace block 8 219 3 container.9 with " + pull,
        "setblock 9 219 3 chest",
        "item replace block 9 219 3 container.0 with redstone_block",
        "item replace block 9 219 3 container.1 with lapis_block 2",
        "setblock 7 219 3 chest",
        "item replace block 7 219 3 container.0 with lapis_block 5")
    game.batch(
        "setblock 3 218 9 ic2:nuclear_reactor",
        "item replace block 3 218 9 container.0 with ic2:rsh_condensator[minecraft:damage=19000]",
        "setblock 4 218 9 ic2:rci_rsh[facing=west]{ic2Energy:1000}",
        "item replace block 4 218 9 container.0 with redstone_block",
        "setblock 3 219 9 ic2:rci_rsh[facing=up]{ic2Energy:999}",
        "item replace block 3 219 9 container.0 with redstone_block",
        # A hopper may insert only the matching coolant and can never extract it.
        "setblock 7 218 9 ic2:rci_lzh",
        "setblock 7 219 9 hopper[facing=down]",
        "setblock 7 217 9 hopper[facing=down]",
        "item replace block 7 219 9 container.0 with redstone_block",
        "item replace block 7 219 9 container.1 with ic2:pulling_upgrade",
        "item replace block 7 219 9 container.2 with lapis_block",
        "setblock 11 218 9 ic2:cesu[facing=east]{ic2Energy:1024}",
        "setblock 12 218 9 ic2:rci_lzh[facing=down]")
    game.sprint(20)
    require(game, "IC2_RSH_OK", "data get block 3 218 3", "data get block 4 218 3",
            "execute if items block 3 218 3 container.0 ic2:rsh_condensator[minecraft:damage=17000]"
            " if items block 3 218 3 container.1 ic2:rsh_condensator[minecraft:damage=0]"
            " if items block 3 218 3 container.2 ic2:rsh_condensator[minecraft:damage=18000]"
            " if items block 3 218 3 container.9 ic2:lzh_condensator[minecraft:damage=85001]"
            " if block 4 218 3 ic2:rci_rsh[lit=false]{ic2Energy:0}"
            " if items block 4 218 3 container.8 redstone_block[count=2] run say IC2_RSH_OK")
    require(game, "IC2_LZH_OK", "data get block 8 217 3", "data get block 8 219 3",
            "execute if items block 8 217 3 container.0 ic2:lzh_condensator[minecraft:damage=85000]"
            " if items block 8 217 3 container.1 ic2:lzh_condensator[minecraft:damage=0]"
            " if items block 8 217 3 container.2 ic2:lzh_condensator[minecraft:damage=0]"
            " if block 8 219 3 ic2:rci_lzh[lit=false]{ic2Energy:0}"
            " if items block 8 219 3 container.9 ic2:advanced_pulling_upgrade"
            " unless items block 8 219 3 container.* lapis_block"
            " unless items block 9 219 3 container.* lapis_block"
            " if items block 9 219 3 container.0 redstone_block"
            " if items block 7 219 3 container.0 lapis_block[count=5] run say IC2_LZH_OK")
    require(game, "IC2_INJECTOR_LIMITS_OK", "data get block 3 218 9", "data get block 7 218 9",
            "data get block 12 218 9",
            "execute if items block 3 218 9 container.0 ic2:rsh_condensator[minecraft:damage=19000]"
            " if block 4 218 9 ic2:rci_rsh[lit=false]{ic2Energy:1000}"
            " if block 3 219 9 ic2:rci_rsh[lit=false]{ic2Energy:999}"
            " if items block 4 218 9 container.0 redstone_block"
            " if items block 3 219 9 container.0 redstone_block"
            " if items block 7 218 9 container.0 lapis_block"
            " if items block 7 219 9 container.0 redstone_block"
            " if items block 7 219 9 container.1 ic2:pulling_upgrade"
            " unless items block 7 217 9 container.* *"
            " if block 11 218 9 ic2:cesu{ic2Energy:0}"
            " if block 12 218 9 ic2:rci_lzh{ic2Energy:1024} run say IC2_INJECTOR_LIMITS_OK")
    game.batch("data merge block 4 218 3 {ic2Energy:2000}")
    game.sprint(5)
    require(game, "IC2_INJECTOR_RECHARGE_OK", "data get block 4 218 3",
            "execute if items block 3 218 3 container.2 ic2:rsh_condensator[minecraft:damage=0]"
            " if items block 3 218 3 container.0 ic2:rsh_condensator[minecraft:damage=17000]"
            " if items block 3 218 3 container.9 ic2:lzh_condensator[minecraft:damage=85001]"
            " if items block 4 218 3 container.8 redstone_block[count=1]"
            " if block 4 218 3 ic2:rci_rsh[lit=true]{ic2Energy:1000} run say IC2_INJECTOR_RECHARGE_OK")
    game.batch("fill 1 217 1 14 219 14 air", "kill @e[type=item,x=1,y=217,z=1,dx=13,dy=2,dz=13]")
    print("PASS RSH and LZH injectors, 85% wear boundary, direct and chamber mounting, EU, stock, filters and hoppers", flush=True)
