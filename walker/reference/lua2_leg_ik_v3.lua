-- ============================================================
--  Ножной IK v3 lite — ОДИН Luacuit на ВСЕ ноги
--
--  Входы:  offset1 .. offset4  (vec3) — цель стопы каждой ноги
--          (провода от t1..t4 контроллера походки)
--  Выходов нет. Пишет в моторы на шине:
--      roll_leg_N, up_leg_N, down_leg_N, foot_N   (N = 1..4)
--
--  Расчёт ноги и фильтр целей те же, что в v2. Что нового в lite (нагрузка без потери качества):
--   1) Лимитер скорости считается в дискретном времени — мотор больше не дрожит на месте.
--   2) Покой: если цель ноги в системе корпуса не менялась (< EPS_IN) и все её моторы улеглись,
--      тригонометрия и запись в шину пропускаются (раз в HEARTBEAT тиков цели переотправляются).
--   3) Запись в шину только при изменении цели мотора; лимит скорости/ускорения и константы
--      фильтра считаются один раз за тик, а не по 12 раз; оси корпуса — без таблиц-аллокаций.
-- ============================================================

local LEGS = 4

function define()
    for i = 1, LEGS do
        defineInput.vec3("offset" .. i, 0)
    end
end

-- ---------- НАСТРОЙКИ ----------
local PIVOT_UP    = 0.1   -- p1 - pos вдоль оси Y корпуса (из схематики: +0.1)
local SMOOTH_TIME = 4     -- тиков: 2-3 резче и точнее, 6+ мягче (но с лагом); 0 = фильтр выключен
local LA, LB      = 4, 4  -- длины бедра и голени

-- ---------- ПЛАВНЫЙ СТАРТ (после загрузки мира) ----------
local WARMUP_TICKS = 20    -- тиков после старта скрипта: моторы удерживают текущий угол
local RAMP_TICKS   = 80    -- тиков, за которые лимит скорости растёт от START_SPEED до MAX_SPEED
local START_SPEED  = 0.02  -- рад/тик: макс. скорость поворота мотора сразу после прогрева
local MAX_SPEED    = 0.35  -- рад/тик: макс. скорость поворота мотора в обычной работе
local ACCEL_K      = 0.25  -- макс. изменение скорости за тик = ACCEL_K * текущий лимит скорости (гасит рывок)

-- ---------- ЭКОНОМИЯ ----------
local EPS_IN     = 2e-4    -- блоков: изменение цели ноги меньше этого считается нулевым (0.2 мм)
local EPS_REST   = 1e-5    -- рад: мотор «улёгся», если ошибка меньше этого и скорости ~0
local EPS_WRITE  = 1e-7    -- рад: не пишем в шину, если цель мотора изменилась меньше
local HEARTBEAT  = 20      -- тиков: переотправка текущих целей на шину (страховка), со сдвигом по ногам

local sqrt, abs, cos, sin, acos, asin, atan, min = math.sqrt, math.abs, math.cos, math.sin, math.acos, math.asin, math.atan, math.min
local PI = math.pi
local HALF_PI = PI / 2
local TWO_PI = 2 * PI
local RAMP_END = WARMUP_TICKS + RAMP_TICKS

local OM = SMOOTH_TIME > 0 and 2 / SMOOTH_TIME or 0
local EXP = SMOOTH_TIME > 0 and 1 / (1 + OM + 0.48*OM*OM + 0.235*OM*OM*OM) or 0

local vor   = {x = 1, y = 0, z = 0}
local right = {x = 0, y = 0, z = 1}
local up    = {x = 0, y = 1, z = 0}

local function bodyAxes(q)
    local x, y, z, w = q.x, q.y, q.z, q.w
    local xx, yy, zz = x*x, y*y, z*z
    vor.x,   vor.y,   vor.z   = 1 - 2*(yy + zz), 2*(x*y + w*z),   2*(x*z - w*y)
    up.x,    up.y,    up.z    = 2*(x*y - w*z),   1 - 2*(xx + zz), 2*(y*z + w*x)
    right.x, right.y, right.z = 2*(x*z + w*y),   2*(y*z - w*x),   1 - 2*(xx + yy)
end

local function clamp(v, lo, hi)
    if v < lo then return lo end
    if v > hi then return hi end
    return v
end
local function wrapPi(a)
    while a >  PI do a = a - TWO_PI end
    while a < -PI do a = a + TWO_PI end
    return a
end

local NAME = {}
local ST   = {}
local LASTW = {}
local INPUT = {}
local LEG = {}
local PREFIX = { "roll_leg_", "down_leg_", "up_leg_", "foot_" }
for i = 1, LEGS do
    INPUT[i] = "offset" .. i
    LEG[i] = { ox = 0, oy = 0, oz = 0, settled = false }
    for j = 1, 4 do NAME[(i - 1) * 4 + j] = PREFIX[j] .. i end
end

local tickN = 0
local LIM, ACC = START_SPEED, START_SPEED * ACCEL_K

local function readAngle(name)
    local a = bus.read(name, "current_angle")
    if type(a) ~= "number" or a ~= a then a = bus.read(name, "target") end
    if type(a) ~= "number" or a ~= a then return nil end
    return a
end

local function updateLimits()
    local k = clamp((tickN - WARMUP_TICKS) / RAMP_TICKS, 0, 1)
    k = k * k * (3 - 2*k)
    LIM = START_SPEED + (MAX_SPEED - START_SPEED) * k
    ACC = LIM * ACCEL_K
end

local function send(k, x)
    local last = LASTW[k]
    if last == nil or abs(x - last) > EPS_WRITE then
        LASTW[k] = x
        bus.write(NAME[k], "target", x)
    end
end

local function smoothWrite(k, target)
    if target ~= target then return nil, false end
    local s = ST[k]
    if not s then
        local a = readAngle(NAME[k])
        if a == nil then
            if tickN <= WARMUP_TICKS then return nil, false end
            a = target
        end
        s = { x = a, v = 0, w = 0 }
        ST[k] = s
    end
    local goal = s.x + wrapPi(target - s.x)
    if tickN <= WARMUP_TICKS then
        send(k, s.x)
        return s.x, false
    end
    local want = goal
    if SMOOTH_TIME > 0 then
        local change = s.x - goal
        local temp = s.v + OM*change
        s.v = (s.v - OM*temp) * EXP
        want = goal + (change + temp) * EXP
    else
        s.v = 0
    end
    -- торможение в ДИСКРЕТНОМ времени: непрерывная sqrt(2*acc*|err|) на малых ошибках давала вечную дрожь
    local err  = want - s.x
    local aerr = abs(err)
    local vmax = min(LIM, aerr, (-ACC + sqrt(ACC*ACC + 8*ACC*aerr)) / 2)
    local wish = err < 0 and -vmax or vmax
    local dw   = clamp(wish - s.w, -ACC, ACC)
    s.w = s.w + dw
    s.x = s.x + s.w
    send(k, s.x)
    local settled = abs(goal - s.x) < EPS_REST and abs(s.w) < 1e-6 and abs(s.v) < 1e-6
    return s.x, settled
end

local function solveLeg(i)
    local off = input.get(INPUT[i])
    local ox = off.x*vor.x   + off.y*vor.y   + off.z*vor.z
    local oy = off.x*up.x    + off.y*up.y    + off.z*up.z
    local oz = off.x*right.x + off.y*right.y + off.z*right.z

    local C = LEG[i]
    local base = (i - 1) * 4
    if C.settled and tickN > RAMP_END
       and abs(ox - C.ox) < EPS_IN and abs(oy - C.oy) < EPS_IN and abs(oz - C.oz) < EPS_IN then
        if (tickN + i) % HEARTBEAT == 0 then
            for j = 1, 4 do
                local v = LASTW[base + j]
                if v ~= nil then bus.write(NAME[base + j], "target", v) end
            end
        end
        return
    end
    C.ox, C.oy, C.oz = ox, oy, oz

    local rv, sv = abs(oz), abs(ox)
    local angler
    if rv < 1e-9 then angler = -HALF_PI else angler = -atan(sv/rv) end
    if oz > 0 then angler = PI - angler end
    if ox > 0 then angler = -angler end
    local rollCmd, s1 = smoothWrite(base + 1, HALF_PI + angler)
    if rollCmd == nil then C.settled = false; return end

    local dis = sqrt(ox*ox + oy*oy + oz*oz)
    if dis < 1e-6 then dis = 1e-6 end
    local addjoint, addangle
    local ca = clamp((dis*dis - LA*LA - LB*LB) / (-2*LA*LB), -1, 1)
    addjoint = PI - acos(ca)
    addangle = asin(clamp(LB*sin(addjoint)/dis, -1, 1))
    if dis < abs(LA - LB) then addjoint = PI; addangle = 0 end
    if dis > LA + LB then addjoint = 0; addangle = 0 end

    local c, s = cos(rollCmd), sin(rollCmd)
    local vx = ox*c + oz*s
    local vy = oy - PIVOT_UP

    local vv, sv1 = abs(vx), abs(vy)
    local angler1
    if vv < 1e-9 then angler1 = 0 else angler1 = atan(sv1/vv) end
    angler1 = HALF_PI - angler1
    if vx < 0 then angler1 = -angler1 end
    if vy > 0 then angler1 = PI - angler1 end

    local _, s2 = smoothWrite(base + 2, -addjoint)
    local _, s3 = smoothWrite(base + 3, angler1 + addangle)
    local _, s4 = smoothWrite(base + 4, -angler1 - addangle + addjoint - HALF_PI - 0.3)
    C.settled = s1 and s2 and s3 and s4
end

function loop()
    tickN = tickN + 1
    bodyAxes(phys.quaternionToWorld())
    updateLimits()
    for i = 1, LEGS do
        solveLeg(i)
    end
end
