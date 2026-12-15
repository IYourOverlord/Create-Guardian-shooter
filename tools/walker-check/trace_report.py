import re
import sys

LINE = re.compile(r'trace t=(\d+) vx=(\S+) om=(\S+) hold=(\S) pace=(\S+) sup=(\S+) tilt=(\S+)(.*)')
LEG = re.compile(r' \| (\d+) sw=(\d) ct=(\d) gap=(\S+) tw=(\S+) off=(\S+) pl=(\S) tq=(\S+)')
TICK = 0.05


def load(path):
    rows = []
    for line in open(path, encoding='utf-8', errors='replace'):
        m = LINE.search(line)
        if not m:
            continue
        legs = [(int(a), int(b), int(c), float(d), float(e), float(g), h, [float(x) for x in i.split(',')]) for a, b, c, d, e, g, h, i in LEG.findall(m[8])]
        rows.append(dict(moving=float(m[2]) != 0 or float(m[3]) != 0, hold=m[4], pace=float(m[5]), tilt=float(m[7]), legs=legs))
    return rows


def episodes(rows):
    done, open_ = [], {}
    for x in rows:
        for l in x['legs']:
            if l[1] == 0 and l[2] == 0:
                open_[l[0]] = open_.get(l[0], 0) + 1
            elif l[0] in open_:
                done.append(open_.pop(l[0]))
    return done + list(open_.values())


def report(path):
    timeouts = sum('по таймауту' in line for line in open(path, encoding='utf-8', errors='replace'))
    rows = [x for x in load(path) if x['moving']]
    if not rows:
        print(path, ': нет строк trace при ходьбе (нужны trace = true и команда движения)')
        return
    n = len(rows)

    def pct(f):
        return '%.0f%%' % (100 * sum(map(f, rows)) / n)

    print(path)
    print('  ходьба: %.0f с, таймаутов отрыва: %d' % (n * TICK, timeouts))
    print('  фаза заморожена: %s, из них без контакта: %s, pace<1: %s' % (pct(lambda x: x['hold'] != '0'), pct(lambda x: x['hold'] == 'c'), pct(lambda x: x['pace'] < 0.99)))
    print('  наклон >8 град: %s, максимум %.0f град' % (pct(lambda x: x['tilt'] > 8), max(x['tilt'] for x in rows)))
    print('  есть опорная нога без контакта: %s' % pct(lambda x: any(l[1] == 0 and l[2] == 0 for l in x['legs'])))
    ep = episodes(rows)
    print('  зависаний опорной ноги: %d, средняя %.2f с, макс %.2f с' % (len(ep), TICK * sum(ep) / max(1, len(ep)), TICK * max(ep, default=0)))
    tw = [abs(l[4]) for x in rows for l in x['legs']]
    print('  коррекция перекоса: средняя %.3f, макс %.3f блока' % (sum(tw) / len(tw), max(tw)))
    for name, sel in (('нога в контакте', lambda l: l[1] == 0 and l[2] == 1), ('нога висит', lambda l: l[1] == 0 and l[2] == 0)):
        v = [l[7] for x in rows for l in x['legs'] if sel(l)]
        if v:
            print('  средний |момент| суставов, %s: %s (%d замеров)' % (name, [round(sum(abs(a[j]) for a in v) / len(v), 1) for j in range(len(v[0]))], len(v)))


for p in sys.argv[1:] or ['latest.log']:
    report(p)
