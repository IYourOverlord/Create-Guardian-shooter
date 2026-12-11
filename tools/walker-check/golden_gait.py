import json
from pathlib import Path
from lupa import LuaRuntime

ref = Path(__file__).resolve().parents[2] / "walker" / "reference"
source = (ref / "lua1_gait_v7_2.lua").read_text(encoding="utf-8")

keys = {"0": (0, 0, 0, 0), "F": (1, 0, 0, 0), "B": (0, 1, 0, 0), "L": (0, 0, 1, 0), "R": (0, 0, 0, 1)}
plan = [("F", 160), ("0", 5), ("B", 160), ("0", 5), ("R", 160), ("L", 120), ("0", 5), ("F", 40), ("B", 100), ("0", 3), ("F", 20), ("0", 2), ("F", 90), ("R", 60), ("0", 4)]

lua = LuaRuntime()
g = lua.globals()
state, out = [0, 0, 0, 0], {}
g.input = lua.table_from({"bool": lambda name: bool(state[("forward", "back", "left", "right").index(name)])})
g.output = lua.table_from({"vec3": lambda name, v: out.__setitem__(name, (v.x, v.y, v.z))})
g.phys = lua.table_from({"quaternionToWorld": lambda: lua.table_from({"x": 0, "y": 0, "z": 0, "w": 1})})
lua.execute(source)

ticks = []
for key, n in plan:
    for _ in range(n):
        state[:] = keys[key]
        g.loop()
        ticks.append({"cmd": [state[0] - state[1], state[3] - state[2]],
                      "out": [round(c, 7) for name in ("t1", "t2", "t3", "t4") for c in out[name]]})
(ref / "golden_gait.json").write_text(json.dumps({"ticks": ticks}, separators=(",", ":")))
print(len(ticks), "ticks")
