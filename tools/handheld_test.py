"""Exercise held menus on the same isolated, frozen server as the native fluid probe."""


def verify(game):
    def step(index):
        rows = game.batch(f"ic2_check_handheld_{index}")
        if f"IC2_HANDHELD_PASS_{index}" not in rows:
            raise RuntimeError(f"Handheld menu probe failed at {index}\n{rows}")

    # Both BatBoxes face east. A 32 EU pulse through three iron cables delivers 30 EU.
    game.batch("setblock 3 211 11 ic2:batbox[facing=east]{ic2Energy:1280}",
               "fill 4 211 11 6 211 11 ic2:iron_cable",
               "setblock 7 211 11 ic2:batbox[facing=east]")
    try:
        game.sprint(5)
        step(0)
        for index in range(1, 5):
            game.sprint(1)
            step(index)
        game.batch("setblock 3 211 11 air")
        game.sprint(1)
        step(5)
        game.batch("setblock 5 211 11 air")
        step(6)
    finally:
        game.batch("fill 3 211 11 7 211 11 air", "kill @e[type=item,x=2,y=209,z=10,dx=6,dy=4,dz=2]")
    print("PASS handheld boxes, locked hands, OD/OV boundaries, meter modes, loss, reset and disconnected cable",
          flush=True)
