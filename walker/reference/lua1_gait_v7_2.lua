-- ============================================================
--  Контроллер походки четвероногой тележки — v7.2 "smooth + reach + lite"
--  Drop-in замена скрипта на Luacuit (те же входы/выходы:
--  forward/back/left/right -> t1..t4, те же устройства roll/yew/pitch).
--
--  Что изменено по сравнению с v6 (все изменения про плавность):
--   1) Стопа в опоре движется РАВНОМЕРНО (линейно), а не по косинусу.
--      Раньше скорость опорных ног падала до нуля на границах
--      полупериода -> корпус "пульсировал" (рывок каждые ~15 тиков).
--   2) Перенос ноги — квинтический Эрмит: на отрыве стартует со скоростью
--      опоры, на касании финиширует со скоростью следующей опоры, ускорение
--      на концах = 0 (положение, скорость и ускорение непрерывны).
--   3) Длина шага "защёлкивается" в начале переноса каждой ноги и не
--      меняется до следующего переноса. Раньше изменение длины шага
--      посреди цикла сдвигало цель опорной ноги скачком.
--   4) Перенос стартует из ФАКТИЧЕСКОЙ текущей точки стопы (как swingFrom
--      в Let it Walk) — нет скачков при смене направления/длины.
--   5) Доля переноса SWING_FRAC < 0.5: короткие моменты опоры на 4 ноги,
--      из-за чего переносящая нога может двигаться быстрее опорных.
--   6) Подъём стопы sin^1.5 (нулевая скорость по высоте на концах).
--   7) (v7.1) Шаг ограничивается досягаемостью ноги (REACH_MAX): при LANG_MAX=10
--      цель уезжала на 11 блоков при длине ноги 8 — нога вытягивалась в струну.
--   8) (v7.2 lite) Облегчение без потери качества: убраны расчёт и запись в несуществующие
--      устройства roll/yew/pitch (флаг USE_TORQUE_DEVICES), вызовы phys.mass/angularVelocity
--      только когда нужны, кэш ограничения шага по досягаемости, пропуск выравнивания в покое,
--      sin^1.5 без pow, локальные ссылки на math.*. При отпускании клавиш ноги сразу встают в стойку.
-- ============================================================

function define()
  defineInput.bool("forward", false)
  defineInput.bool("back",    false)
  defineInput.bool("left",    false)
  defineInput.bool("right",   false)
  defineOutput.vec3("t1")
  defineOutput.vec3("t2")
  defineOutput.vec3("t3")
  defineOutput.vec3("t4")
end

local sqrt, sin, abs, min, asin = math.sqrt, math.sin, math.abs, math.min, math.asin
local atan2 = math.atan2 or math.atan
local PI = math.pi

-- ---------- НАСТРОЙКИ ----------
local LR_MODE       = "turn"
local INVERT_FWD    = false
local INVERT_STRAFE = false
local INVERT_TURN   = false
local TURN_PRIORITY = true

-- ритм
local CYCLE_TICKS = 31     -- тиков на полный цикл (было 2*T/SD = 2*20/1.3)
local SWING_FRAC  = 0.45   -- доля цикла в переносе (0.5 = без 4-опоры; 0.35..0.45 плавнее для корпуса, но резче для ног)
local H           = 3      -- высота подъёма стопы
local LIFT_POW    = 1.5    -- форма подъёма: 1 = синус, больше = круглее у концов
local LIFT_FULL   = 2.0    -- длина переноса, при которой подъём полный (короткие переносы поднимаются ниже)
local STAND_Y     = 2
local LANG_MAX    = 10
local RAMP_FWD    = 0.10   -- нарастание длины шага за тик (теперь можно быстрее — шаг защёлкивается)
local RAMP_SIDE   = 0.20
local DECAY_FWD   = 0.20
local DECAY_SIDE  = 0.20
local DECAY_TURN  = 0.20
local STEP_LIMIT  = LANG_MAX

-- Ограничение шага по ДОСЯГАЕМОСТИ ноги (новое в v7.1).
-- Нога = бедро 4 + голень 4 = 8 блоков. Если цель дальше — нога вытягивается в струну,
-- не дотягивается до точки, а азимут roll перескакивает. Шаг автоматически
-- уменьшается так, чтобы обе крайние точки шага лежали не дальше REACH_MAX от оси ноги.
local LEG_LEN   = 8
local REACH_MAX = 7.2      -- включает запас ~0.7 на заброс стопы при отрыве; 7.6 дальше шаг, но ноги часто в струну

local TURN_LANG_MAX = 6
local RAMP_TURN     = 0.2
local TURN_TILT     = false
local TURN_PROP     = false
local TURN_RATE     = 6

local LEVEL_ENABLE   = true
local LEVEL_GAIN     = 0.5
local LEVEL_D        = 0.0
local LEVEL_DEADBAND = 0.02
local LEVEL_SMOOTH   = 0.15
local LEVEL_MAX      = 2.0

local HOLD_ENABLE   = true
local HOLD_KP       = 2.0
local HOLD_MAX      = 1.5
local HOLD_DEADBAND = 0.02
local HOLD_SETTLE   = 0.15

local FORCE = 10

-- Устройства roll/yew/pitch (момент на корпус и удержание курса). В этой конструкции их нет на шине —
-- расчёт и 3 записи в шину каждый тик шли впустую. Поставь true, только если такие устройства добавлены.
local USE_TORQUE_DEVICES = false
local NEED_AV = USE_TORQUE_DEVICES or LEVEL_D ~= 0
local NEED_ATT = LEVEL_ENABLE or USE_TORQUE_DEVICES

local SWING_TICKS  = SWING_FRAC * CYCLE_TICKS          -- длительность переноса, тиков
local STANCE_TICKS = (1 - SWING_FRAC) * CYCLE_TICKS    -- длительность опоры, тиков
local INV_STANCE = 1 / STANCE_TICKS
local INV_SWING  = 1 / SWING_FRAC
local INV_STANCE_FRAC = 1 / (1 - SWING_FRAC)
local INV_CYCLE  = 1 / CYCLE_TICKS
local LIFT_IS_15 = (LIFT_POW == 1.5)
local ZERO3 = { x = 0, y = 0, z = 0 }

-- ---------- СОСТОЯНИЕ ----------
local gait  = { phase = 0, running = false }
local lockYaw = nil
local levelC  = { 0, 0, 0, 0 }
local levelActive = false
local cFl, cSl, cRl = nil, nil, nil   -- кэш шага: пересчёт досягаемости только при изменении

local mot = {
    F = { sign = 0, lang = 0, max = LANG_MAX,      up = RAMP_FWD,  down = DECAY_FWD  },
    S = { sign = 0, lang = 0, max = LANG_MAX,      up = RAMP_SIDE, down = DECAY_SIDE },
    R = { sign = 0, lang = 0, max = TURN_LANG_MAX, up = RAMP_TURN, down = DECAY_TURN },
}

local function updateMotion(m, want)
    if want ~= 0 and (m.sign == 0 or m.sign == want) then
        m.sign = want
        m.lang = min(m.lang + m.up, m.max)
    else
        m.lang = m.lang - m.down
        if m.lang <= 0 then
            m.lang = 0
            m.sign = want
        end
    end
end

-- ---------- ГЕОМЕТРИЯ ----------
local STAND = {
    { x = -3, z = -4 },
    { x =  3, z = -4 },
    { x = -3, z =  4 },
    { x =  3, z =  4 },
}
local TANG = {}
for i, p in ipairs(STAND) do
    local r = sqrt(p.x*p.x + p.z*p.z)
    TANG[i] = { x = p.z / r, z = -p.x / r }
end
-- сдвиг фазы ноги: пара 1+4 идёт первой, пара 2+3 — на полцикла позже
local SHIFT = { 0, 0.5, 0.5, 0 }

-- состояние каждой ноги (создаётся один раз)
local leg = {}
for i = 1, 4 do
    leg[i] = {
        pPrev = nil,                 -- локальная фаза на прошлом тике
        uL  = { x = 0, z = 0 },      -- защёлкнутый вектор шага
        f0  = { x = 0, z = 0 },      -- откуда стартовал текущий перенос
        v0  = { x = 0, z = 0 },      -- скорость стопы в момент отрыва (конец опоры)
        pos = { x = 0, z = 0 },      -- текущее смещение стопы от стойки (x, z)
        lift = 0,                    -- текущий подъём (y)
    }
end

local o, u, out = {}, {}, {}
for i = 1, 4 do
    o[i]   = { x = 0, y = 0, z = 0 }
    u[i]   = { x = 0, z = 0 }
    out[i] = { x = 0, y = 0, z = 0 }
end
local OUT_NAMES = { "t1", "t2", "t3", "t4" }
local vor, up, right = { x=0,y=0,z=0 }, { x=0,y=0,z=0 }, { x=0,y=0,z=0 }

-- ---------- ВСПОМОГАТЕЛЬНЫЕ ----------
local function bodyAxes(q)
    local x, y, z, w = q.x, q.y, q.z, q.w
    local xx, yy, zz = x*x, y*y, z*z
    vor.x,   vor.y,   vor.z   = 1 - 2*(yy + zz), 2*(x*y + w*z),   2*(x*z - w*y)
    up.x,    up.y,    up.z    = 2*(x*y - w*z),   1 - 2*(xx + zz), 2*(y*z + w*x)
    right.x, right.y, right.z = 2*(x*z + w*y),   2*(y*z - w*x),   1 - 2*(xx + yy)
end

local function wrapPi(a)
    while a >  PI do a = a - 2*PI end
    while a < -PI do a = a + 2*PI end
    return a
end
local function clamp(v, lo, hi)
    if v < lo then return lo end
    if v > hi then return hi end
    return v
end
local function deadzone(v, db)
    if v > db then return v - db end
    if v < -db then return v + db end
    return 0
end

local function Torque(x, y, z)
    local ax = x*vor.x   + y*vor.y   + z*vor.z
    local ay = x*up.x    + y*up.y    + z*up.z
    local az = x*right.x + y*right.y + z*right.z
    bus.write("roll",  "target_speed",  az*3)
    bus.write("yew",   "target_speed", -ay*3)
    bus.write("pitch", "target_speed",  ax*3)
end

local function toWorldInto(dst, p)
    dst.x = vor.x*p.x + up.x*p.y + right.x*p.z
    dst.y = vor.y*p.x + up.y*p.y + right.y*p.z
    dst.z = vor.z*p.x + up.z*p.y + right.z*p.z
end

-- Квинтический Эрмит с нулевым ускорением на концах (C2-непрерывность).
-- Базисные функции для: позиция/скорость в начале, позиция/скорость в конце.
local function hermite5(s)
    local s2, s3, s4, s5 = s*s, s*s*s, s*s*s*s, s*s*s*s*s
    local hp0 = 1 - 10*s3 + 15*s4 - 6*s5
    local hv0 = s - 6*s3 + 8*s4 - 3*s5
    local hv1 = -4*s3 + 7*s4 - 3*s5
    local hp1 = 10*s3 - 15*s4 + 6*s5
    return hp0, hv0, hv1, hp1
end

-- Один тик одной ноги i. ph — общая фаза 0..1, u[i] — желаемый вектор шага.
local function legTick(i, ph, h)
    local L = leg[i]
    local p = (ph + SHIFT[i]) % 1

    -- начало нового цикла ноги (фаза "перепрыгнула" через 0): защёлкиваем шаг
    if L.pPrev == nil then
        -- первый тик после старта: нога не двигается, пока не начнёт свой перенос
        L.uL.x, L.uL.z = 0, 0
    elseif p < L.pPrev then
        -- скорость опоры (по телу) = длина шага / число тиков опоры
        L.v0.x, L.v0.z = L.uL.x * INV_STANCE, L.uL.z * INV_STANCE
        L.uL.x, L.uL.z = u[i].x, u[i].z
        L.f0.x, L.f0.z = L.pos.x, L.pos.z
    end
    L.pPrev = p

    local tx, tz = -0.5 * L.uL.x, -0.5 * L.uL.z   -- точка приземления (по ходу)
    local ex, ez =  0.5 * L.uL.x,  0.5 * L.uL.z   -- точка отрыва (сзади)

    if p < SWING_FRAC then
        local s  = p * INV_SWING
        local hp0, hv0, hv1, hp1 = hermite5(s)
        -- скорости стопы: старт = конец прошлой опоры, финиш = начало следующей опоры
        local v1x, v1z = L.uL.x * INV_STANCE, L.uL.z * INV_STANCE
        L.pos.x = L.f0.x*hp0 + L.v0.x*SWING_TICKS*hv0 + v1x*SWING_TICKS*hv1 + tx*hp1
        L.pos.z = L.f0.z*hp0 + L.v0.z*SWING_TICKS*hv0 + v1z*SWING_TICKS*hv1 + tz*hp1
        local dx, dz = tx - L.f0.x, tz - L.f0.z
        local len = sqrt(dx*dx + dz*dz)
        local k = clamp(len / LIFT_FULL, 0, 1)
        local sn = sin(PI * s)
        L.lift = h * k * (LIFT_IS_15 and sn * sqrt(sn) or sn ^ LIFT_POW)
    else
        local q = (p - SWING_FRAC) * INV_STANCE_FRAC   -- равномерно!
        L.pos.x = tx + (ex - tx) * q
        L.pos.z = tz + (ez - tz) * q
        L.lift = 0
    end
end

local function legsSettled()
    for i = 1, 4 do
        local L = leg[i]
        if abs(L.pos.x) > 0.02 or abs(L.pos.z) > 0.02 or L.lift > 0.02 then return false end
        if abs(L.uL.x) > 0.02 or abs(L.uL.z) > 0.02 then return false end
    end
    return true
end

local function resetGait()
    gait.running = false
    gait.phase = 0
    for i = 1, 4 do
        local L = leg[i]
        L.pPrev = nil
        L.uL.x, L.uL.z, L.f0.x, L.f0.z, L.pos.x, L.pos.z, L.lift = 0, 0, 0, 0, 0, 0, 0
        L.v0.x, L.v0.z = 0, 0
    end
end

-- ---------- ОСНОВНОЙ ЦИКЛ ----------
function loop()
    local fwd = input.bool("forward") and true or false
    local bck = input.bool("back")    and true or false
    local lft = input.bool("left")    and true or false
    local rgt = input.bool("right")   and true or false

    local dir  = (fwd and 1 or 0) - (bck and 1 or 0)
    local side = (rgt and 1 or 0) - (lft and 1 or 0)
    -- Все клавиши отпущены: сразу сбрасываем разгон шага и возвращаем ноги в стойку (без затухания по тактам).
    if dir == 0 and side == 0
       and (gait.running or mot.F.lang ~= 0 or mot.S.lang ~= 0 or mot.R.lang ~= 0) then   -- в покое повторно не сбрасываем
        mot.F.sign, mot.F.lang, mot.S.sign, mot.S.lang, mot.R.sign, mot.R.lang = 0, 0, 0, 0, 0, 0
        resetGait()
    end
    if INVERT_FWD then dir = -dir end

    local turn, strafe = 0, 0
    if LR_MODE == "strafe" then
        strafe = side
        if INVERT_STRAFE then strafe = -strafe end
    else
        turn = side
        if INVERT_TURN then turn = -turn end
    end
    if TURN_PRIORITY and (turn ~= 0 or mot.R.lang > 0) then dir = 0 end

    local q = phys.quaternionToWorld()
    bodyAxes(q)
    local av, mass = ZERO3, 0
    if NEED_AV then av = phys.angularVelocity() end
    if USE_TORQUE_DEVICES then mass = phys.mass() end

    local rollb, pitchb, yawb = 0, 0, 0
    if NEED_ATT then
    rollb = atan2(2*(q.w*q.x + q.z*q.y), 1 - 2*(q.x*q.x + q.z*q.z))
    local sindb = 2*(q.w*q.z - q.y*q.x)
    if abs(sindb) >= 1 then
        pitchb = (sindb > 0) and (PI/2) or -(PI/2)
    else
        pitchb = asin(sindb)
    end
    if USE_TORQUE_DEVICES then yawb = atan2(2*(q.w*q.y + q.x*q.z), 1 - 2*(q.y*q.y + q.z*q.z)) end
    end

    for i = 1, 4 do
        local p = o[i]
        p.x, p.y, p.z = STAND[i].x, STAND_Y, STAND[i].z
    end
    local wa = 0
    local yawFree = false

    updateMotion(mot.F, dir)
    updateMotion(mot.S, strafe)
    updateMotion(mot.R, turn)

    local anyInput = (dir ~= 0) or (strafe ~= 0) or (turn ~= 0)
    local active = (mot.F.lang > 0 and 1 or 0) + (mot.S.lang > 0 and 1 or 0)
                 + (mot.R.lang > 0 and 1 or 0)
    if anyInput or active > 0 then gait.running = true end

    local turning = (turn ~= 0) or (mot.R.lang > 0)
    if mot.R.lang > 0 then
        local k = mot.R.lang / mot.R.max
        if TURN_TILT then
            local d = mot.R.sign * k
            o[1].y, o[3].y = STAND_Y - d, STAND_Y - d
            o[2].y, o[4].y = STAND_Y + d, STAND_Y + d
        end
        if TURN_PROP then wa = -TURN_RATE * mot.R.sign * k else yawFree = true end
    end

    if not USE_TORQUE_DEVICES then
        -- нет устройств yew: удержание курса некуда подавать
    elseif turning then
        lockYaw = nil
    elseif HOLD_ENABLE then
        if lockYaw == nil then
            if abs(av.y) < HOLD_SETTLE then lockYaw = yawb end
        else
            local err = wrapPi(lockYaw - yawb)
            if abs(err) > HOLD_DEADBAND then
                wa = clamp(HOLD_KP * err, -HOLD_MAX, HOLD_MAX)
            end
        end
    end

    if gait.running then
        local h = H
        if active > 1 then h = h / 1.4 end

        local fl = mot.F.sign * mot.F.lang
        local sl = -mot.S.sign * mot.S.lang
        local rl = mot.R.sign * mot.R.lang

        if fl ~= cFl or sl ~= cSl or rl ~= cRl then
            cFl, cSl, cRl = fl, sl, rl
            local worst = 0
            for i = 1, 4 do
                local ux = sl + rl * TANG[i].x
                local uz = fl + rl * TANG[i].z
                u[i].x, u[i].z = ux, uz
                local len = sqrt(ux*ux + uz*uz)
                if len > worst then worst = len end
            end
            if worst > STEP_LIMIT then
                local k = STEP_LIMIT / worst
                for i = 1, 4 do u[i].x, u[i].z = u[i].x * k, u[i].z * k end
            end

            -- общий коэффициент (направление и пропорции шагов сохраняются)
            local kReach = 1
            for i = 1, 4 do
                local dxh, dzh = u[i].x * 0.5, u[i].z * 0.5          -- полушаг
                local dd = dxh*dxh + dzh*dzh
                if dd > 1e-9 then
                    local ax, ay, az = STAND[i].x, STAND_Y, STAND[i].z
                    local aa = ax*ax + ay*ay + az*az
                    local ad = abs(ax*dxh + az*dzh)
                    local k
                    if aa >= REACH_MAX*REACH_MAX then
                        k = 0
                    else
                        k = (-ad + sqrt(ad*ad - dd*(aa - REACH_MAX*REACH_MAX))) / dd
                    end
                    if k < kReach then kReach = k end
                end
            end
            if kReach < 1 then
                for i = 1, 4 do u[i].x, u[i].z = u[i].x * kReach, u[i].z * kReach end
            end

        end

        for i = 1, 4 do
            legTick(i, gait.phase, h)
            o[i].x = o[i].x + leg[i].pos.x
            o[i].z = o[i].z + leg[i].pos.z
            o[i].y = o[i].y + leg[i].lift
        end
        gait.phase = (gait.phase + INV_CYCLE) % 1

        -- остановка: ввода нет, шаги затухли и все стопы вернулись в стойку
        if not anyInput and active == 0 and legsSettled() then
            resetGait()
        end
    end

    if LEVEL_ENABLE then
        local er = deadzone(rollb  + LEVEL_D * av.x, LEVEL_DEADBAND)
        local ep = deadzone(pitchb + LEVEL_D * av.z, LEVEL_DEADBAND)
        if er ~= 0 or ep ~= 0 or levelActive then   -- в покое с нулевым выравниванием цикл пропускается
            levelActive = false
            for i = 1, 4 do
                local target = clamp(LEVEL_GAIN * (-STAND[i].z * er + STAND[i].x * ep),
                                     -LEVEL_MAX, LEVEL_MAX)
                local c = levelC[i] + LEVEL_SMOOTH * (target - levelC[i])
                if target == 0 and abs(c) < 1e-6 then c = 0 end   -- не тянем затухание в денормалы
                levelC[i] = c
                if c ~= 0 then levelActive = true end
                o[i].y = o[i].y + c
            end
        end
    end

    for i = 1, 4 do
        toWorldInto(out[i], o[i])
        output.vec3(OUT_NAMES[i], out[i])
    end

    if USE_TORQUE_DEVICES then
        local rzx = ((-rollb)*10  - av.x*2)*mass*FORCE
        local rzy = yawFree and 0 or (wa - av.y*2)*mass*FORCE
        local rzz = ((-pitchb)*10 - av.z*2)*mass*FORCE
        Torque(rzx, rzy, rzz)
    end
end