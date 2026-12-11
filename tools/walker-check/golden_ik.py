import json, re
from pathlib import Path
from lupa import LuaRuntime

ref = Path(__file__).resolve().parents[2] / "walker" / "reference"
source = (ref / "lua2_leg_ik_v3.lua").read_text(encoding="utf-8")


def run(settings, targets, ticks):
    code = source
    for name, value in settings.items():
        code, n = re.subn(rf"(local {name}\s*=\s*)[\d.]+", rf"\g<1>{value}", code)
        assert n == 1, name
    lua = LuaRuntime()
    g = lua.globals()
    out, now = {}, [0]
    g.input = lua.table_from({"get": lambda k: lua.table_from(dict(zip("xyz", targets(now[0])[int(k[-1]) - 1])))})
    g.bus = lua.table_from({"read": lambda *a: 0.0, "write": lambda name, port, x: out.__setitem__(name, x)})
    g.phys = lua.table_from({"quaternionToWorld": lambda: lua.table_from({"x": 0, "y": 0, "z": 0, "w": 1})})
    lua.execute(code)
    series = []
    for now[0] in range(ticks):
        g.loop()
        series.append(out.get("roll_leg_1", 0.0))
    return out, series


raw = {"PIVOT_UP": 0, "SMOOTH_TIME": 0, "WARMUP_TICKS": 0, "START_SPEED": 100, "MAX_SPEED": 100, "ACCEL_K": 100}
ik = []
for x in (-3, -1, 0.5, 3):
    for y in (-5, -3, -1):
        for z in (2, 4.5):
            targets = [(x, y, -z), (x, y, z), (x, y, -z), (x, y, z)]
            out, _ = run(raw, lambda t: targets, 1)
            for n, right in ((1, False), (2, True)):
                ik.append({"right": right, "target": targets[n - 1],
                           "angles": [out[f"{p}{n}"] for p in ("roll_leg_", "up_leg_", "down_leg_", "foot_")]})

goals = [(3, -3, -2), (-3, -3, -2)]
_, series = run({}, lambda t: [goals[t >= 100]] * 4, 200)
angles = [run(raw, lambda t, g=g: [g] * 4, 1)[0]["roll_leg_1"] for g in goals]
(ref / "golden_ik.json").write_text(json.dumps({"ik": ik, "dt": 0.025, "target": angles, "series": series}, separators=(",", ":")))
