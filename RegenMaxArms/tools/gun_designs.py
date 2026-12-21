"""
Diseños 3D de las armas y aditamentos de RegenMax Arms, hechos desde cero con primitivas (cajas).
Unidades de diseño: ~1 cm. Ejes: X = ancho (+X = derecha), Y = arriba, Z = largo (cañón hacia -Z).
Cada parte es una lista de cajas: (x0,y0,z0, x1,y1,z1, material, rot) con rot = None o (eje, ángulo, origen).
"""
import math

def box(x0, y0, z0, x1, y1, z1, mat, rot=None):
    return [(min(x0, x1), min(y0, y1), min(z0, z1), max(x0, x1), max(y0, y1), max(z0, z1), mat, rot)]

def cbox(w, y0, y1, z0, z1, mat, rot=None, cx=0.0):
    return box(cx - w / 2, y0, z0, cx + w / 2, y1, z1, mat, rot)

def cyl(r, cy, z0, z1, mat, cx=0.0):
    """Prisma octogonal a lo largo de Z (dos cajas, una girada 45°)."""
    a = r * 0.92
    out = box(cx - a, cy - a, z0, cx + a, cy + a, z1, mat)
    out += box(cx - a, cy - a, z0, cx + a, cy + a, z1, mat, ('z', 45.0, (cx, cy, (z0 + z1) / 2)))
    return out

def cyl_y(r, cx, cz, y0, y1, mat):
    a = r * 0.92
    out = box(cx - a, y0, cz - a, cx + a, y1, cz + a, mat)
    out += box(cx - a, y0, cz - a, cx + a, y1, cz + a, mat, ('y', 45.0, (cx, (y0 + y1) / 2, cz)))
    return out

def rotx(boxes, angle, origin):
    """Gira un conjunto de cajas alrededor del eje X (positivo = la parte de abajo va hacia delante/-Z)."""
    out = []
    for b in boxes:
        if b[7] is not None:
            raise ValueError("rotación anidada no soportada")
        out.append(b[:7] + (('x', angle, origin),))
    return out

def rail(y, z0, z1, w=3.6, ridge=0.8, pitch=1.6, mat='black'):
    """Riel Picatinny: base + crestas."""
    out = cbox(w, y, y + 0.7, z0, z1, mat)
    z = z0 + 0.3
    while z + ridge <= z1 - 0.2:
        out += cbox(w + 0.6, y + 0.7, y + 1.3, z, z + ridge, mat)
        z += pitch
    return out

def side_rails(y, z0, z1, x, mat='black'):
    out = []
    z = z0
    while z + 0.8 <= z1:
        out += box(x - 0.35, y - 0.6, z, x + 0.35, y + 0.6, z + 0.8, mat)
        z += 1.6
    return out

def trigger_group(y_top, z_front, z_back, mat_guard='black'):
    out = []
    out += cbox(1.0, y_top - 2.6, y_top - 2.1, z_front, z_back, mat_guard)            # guardamonte inferior
    out += cbox(1.0, y_top - 2.6, y_top, z_front - 0.5, z_front, mat_guard)            # poste delantero
    out += cbox(0.6, y_top - 1.9, y_top, z_front + 2.3, z_front + 2.9, 'steel', None)  # gatillo
    return out


def curved_mag(w, d, top_y, top_z, segs, mat, end_mat=None, end_len=0.8):
    """Cargador curvo: segmentos encadenados [(largo, ángulo)], cada uno girado en su unión superior."""
    out = []
    ty, tz = top_y, top_z
    for i, (L, ang) in enumerate(segs):
        o = (0, ty, tz)
        b = cbox(w, ty - L, ty + (0.6 if i else 0), tz - d / 2, tz + d / 2, mat)
        out += rotx(b, ang, o) if ang else b
        t = math.radians(ang)
        ty, tz = ty - L * math.cos(t), tz - L * math.sin(t)
    if end_mat:
        ang = segs[-1][1]
        b = cbox(w + 0.4, ty - end_len, ty + 0.3, tz - d / 2 - 0.2, tz + d / 2 + 0.2, end_mat)
        out += rotx(b, ang, (0, ty, tz)) if ang else b
    return out

# ------------------------------------------------------------------ ARMAS
# Cada arma: parts (base, irons_up, irons_down, muzzle_default, mag, mag_ext) + puntos de montaje.

def xr4():
    base = []
    base += cbox(4.4, -1.6, 3.2, -2, 18, 'black')            # receptor superior
    base += cbox(4.0, -5.0, -1.6, -1, 14, 'black')           # receptor inferior
    base += cbox(3.6, -7.0, -5.0, 0, 6.6, 'black')           # brocal del cargador
    base += box(2.2, 0.4, 5, 2.4, 1.9, 11, 'dark')           # ventana de expulsión
    base += box(2.2, 1.0, 12, 2.9, 2.4, 13.6, 'dark')        # asistente de cierre
    base += cbox(3.0, 2.0, 3.0, 18, 19.6, 'dark')            # palanca de carga
    base += rail(3.2, -26, 18)                               # riel superior completo
    base += cbox(5.0, -2.6, 3.2, -26, -2, 'black')           # guardamanos
    for z in range(-24, -4, 5):                              # ranuras M-LOK
        base += box(2.5, -1.0, z, 2.6, 0.9, z + 3, 'dark')
        base += box(-2.6, -1.0, z, -2.5, 0.9, z + 3, 'dark')
    base += cbox(3.6, -3.4, -2.6, -26, -2, 'black')          # riel inferior
    base += cyl(0.8, 0, -42, -26, 'dark')                    # cañón
    base += cbox(2.0, -1.2, 1.2, -31, -29.4, 'black')        # bloque de gases
    base += rotx(cbox(3.0, -11.5, -4.6, 12.2, 15.6, 'polymer'), -18, (0, -4.6, 13.9))  # empuñadura
    base += trigger_group(-5.0, 7.0, 12.0)
    base += cyl(1.5, 0.6, 18, 31, 'black')                   # tubo del amortiguador
    base += cbox(3.6, -3.8, 2.8, 24, 33.6, 'polymer')        # culata
    base += cbox(3.8, -4.8, 3.2, 33.6, 35.2, 'rubber')       # cantonera
    base += cbox(3.2, -5.6, -3.8, 26, 33.6, 'polymer')       # quilla de la culata
    irons_up = []
    irons_up += box(-1.3, 4.5, 14, -0.35, 7.0, 15.4, 'black') + box(0.35, 4.5, 14, 1.3, 7.0, 15.4, 'black')
    irons_up += cbox(2.6, 4.5, 5.4, 14, 15.4, 'black')
    irons_up += cbox(2.2, 4.5, 6.0, -24.4, -23.4, 'black') + cbox(0.5, 6.0, 7.0, -24.2, -23.6, 'black')
    irons_down = cbox(2.6, 4.5, 5.2, 13.4, 15.6, 'black') + cbox(2.2, 4.5, 5.2, -25, -23, 'black')
    muzzle = cyl(1.0, 0, -46, -42, 'black') + cyl(0.6, 0, -46.4, -46, 'dark')
    mag = curved_mag(3.0, 5.4, -7.0, 3.3, [(7.0, 0), (7.0, 12)], 'black', 'black')
    ext = curved_mag(3.0, 5.4, -7.0, 3.3, [(7.0, 0), (7.0, 12), (7.0, 20)], 'black', 'tan')
    return dict(id='xr4', base=base, irons_up=irons_up, irons_down=irons_down, muzzle=muzzle, mag=mag, mag_ext=ext,
                grip=(0, -8.0, 15.0), iron_sight=(0, 6.4, 15.0), rail=(4.5, 8.0), muzzle_pt=(0, -42.0),
                under=(-3.4, -15.0), category='rifle')

def k47():
    base = []
    base += cbox(4.2, -2.6, 2.2, -2, 20, 'black')                 # receptor
    base += cbox(3.8, 2.2, 3.0, 0, 20, 'dark')                    # tapa (riel)
    base += rail(3.0, 2, 18.5, w=3.4)
    base += cbox(3.0, 2.2, 4.4, -6.5, -2, 'black')                # base del alza
    base += cbox(4.4, -2.6, 1.6, -21, -2, 'wood')                 # guardamanos inferior
    base += box(2.2, -1.5, -19, 2.3, 0.5, -4, 'wood_dark') + box(-2.3, -1.5, -19, -2.2, 0.5, -4, 'wood_dark')
    base += cbox(3.4, 1.6, 3.8, -19, -6.5, 'wood')                # guardamanos superior
    base += cyl(0.9, 2.6, -27, -19, 'black')                      # tubo de gases
    base += cyl(0.8, 0, -46, -21, 'dark')                         # cañón
    base += cbox(2.0, -1.2, 3.2, -28, -26.4, 'black')             # bloque de gases
    base += cbox(2.2, -1.2, 2.2, -41.5, -39.5, 'black')           # base del punto de mira
    base += box(-1.1, 2.2, -41.5, -0.7, 5.4, -40, 'black') + box(0.7, 2.2, -41.5, 1.1, 5.4, -40, 'black')
    base += cbox(0.4, 2.2, 4.6, -40.9, -40.5, 'steel')
    base += box(2.1, 0.2, 4, 2.4, 1.6, 12, 'steel')               # palanca de cierre
    base += box(2.1, 0.5, 12, 3.4, 1.3, 13.4, 'steel')
    base += box(2.1, -1.8, 7, 2.3, -0.6, 15, 'dark')              # selector
    base += rotx(cbox(3.1, -11.5, -2.6, 15.6, 19.2, 'wood_dark'), -20, (0, -2.6, 17.4))
    base += trigger_group(-2.6, 10.0, 15.2)
    base += rotx(cbox(3.6, -4.5, 1.6, 20, 44, 'wood'), 9, (0, 0, 20))
    base += rotx(cbox(3.8, -5.6, 2.0, 44, 45.6, 'black'), 9, (0, 0, 20))
    irons_up = cbox(2.6, 4.4, 4.9, -6, -3.6, 'black') + box(-1.3, 4.9, -4.4, -0.3, 5.3, -3.6, 'black') + box(0.3, 4.9, -4.4, 1.3, 5.3, -3.6, 'black')
    irons_down = cbox(2.6, 4.4, 4.9, -6, -3.6, 'black')
    muzzle = cyl(1.05, 0, -50, -46, 'black') + box(-1.1, 0.2, -49.5, 1.1, 1.0, -47, 'dark')
    mag = curved_mag(3.2, 6.4, -2.6, 5.3, [(6.0, 4), (5.5, 18), (5.5, 32)], 'orange', 'black', 0.6)
    ext = curved_mag(3.2, 6.4, -2.6, 5.3, [(6.0, 4), (5.5, 18), (5.5, 32), (5.5, 46), (4.5, 58)], 'orange', 'black', 0.6)
    return dict(id='k47', base=base, irons_up=irons_up, irons_down=irons_down, muzzle=muzzle, mag=mag, mag_ext=ext,
                grip=(0, -6.5, 18.5), iron_sight=(0, 5.3, -4.0), rail=(4.3, 11.0), muzzle_pt=(0, -46.0),
                under=(-2.6, -15.0), category='rifle')

def vx9():
    base = []
    base += cyl(2.2, 0.6, -6, 18, 'black')                        # receptor tubular
    base += rail(2.6, -4, 14, w=3.0)
    base += cbox(4.6, -3.6, 1.4, -16, -5.5, 'polymer')            # guardamanos
    for z in (-14.5, -12.5, -10.5, -8.5):
        base += box(-2.4, -2.6, z, 2.4, -1.6, z + 0.8, 'rubber')
    base += cyl(0.7, 0.2, -22, -16, 'dark')                       # cañón
    base += box(-1.6, 1.2, -18, -1.0, 4.4, -16.4, 'black') + box(1.0, 1.2, -18, 1.6, 4.4, -16.4, 'black')
    base += cbox(3.2, 0.6, 1.6, -18, -16.4, 'black') + cbox(0.4, 1.6, 4.0, -17.5, -17.0, 'steel')
    base += box(2.0, 1.0, -4.5, 2.8, 1.8, -1.5, 'steel')          # palanca de carga
    base += cbox(3.6, -4.6, -1.4, 5.5, 14.5, 'polymer')           # grupo del disparador
    base += cbox(3.0, -5.2, -1.4, -2.0, 3.2, 'black')             # brocal
    base += rotx(cbox(3.0, -12.5, -4.6, 9.8, 13.6, 'polymer'), -16, (0, -4.6, 11.7))
    base += trigger_group(-4.6, 6.0, 10.4, 'polymer')
    base += box(-1.6, -1.0, 18, -1.0, 0.0, 24, 'black') + box(1.0, -1.0, 18, 1.6, 0.0, 24, 'black')
    base += cbox(3.8, -4.4, 2.6, 24, 25.4, 'rubber')
    irons_up = cbox(3.0, 3.3, 5.2, 13.0, 15.2, 'black') + cbox(0.9, 5.2, 5.6, 13.6, 14.6, 'dark')
    irons_down = cbox(3.0, 3.3, 4.6, 13.0, 15.2, 'black')
    muzzle = cyl(0.85, 0.2, -23, -22, 'black')
    mag = curved_mag(2.4, 3.6, -5.2, 0.6, [(6.8, 0), (5.0, 12)], 'black', 'black', 0.6)
    ext = curved_mag(2.4, 3.6, -5.2, 0.6, [(6.8, 0), (5.0, 12), (6.0, 18)], 'black', 'tan', 0.8)
    return dict(id='vx9', base=base, irons_up=irons_up, irons_down=irons_down, muzzle=muzzle, mag=mag, mag_ext=ext,
                grip=(0, -7.5, 12.5), iron_sight=(0, 4.4, 14.4), rail=(3.9, 5.0), muzzle_pt=(0.0, -22.0), bore_y=0.2,
                under=(-3.6, -11.0), category='smg')

def lm556():
    base = []
    base += cbox(5.0, -4.0, 3.6, -6, 22, 'gunmetal')              # receptor
    base += cbox(5.2, 3.6, 5.0, 0, 18, 'black')                   # tapa de alimentación
    base += rail(5.0, 0.5, 17.5, w=3.6)
    base += box(-2.8, -0.6, 2, -2.5, 1.0, 10, 'brass')            # cinta de cartuchos
    base += box(-2.9, -1.0, 2, -2.6, -0.6, 10, 'black')
    base += cyl(1.05, 0, -50, -14, 'dark')                        # cañón
    base += cbox(4.6, -3.2, 2.6, -16, -6, 'black')                # protector térmico
    for z in range(-15, -6, 2):
        base += box(-2.35, 0.2, z, 2.35, 1.2, z + 1, 'dark')
    base += cbox(1.2, 1.0, 5.2, -22, -20.8, 'black') + cbox(1.2, 1.0, 5.2, -13.2, -12.0, 'black')
    base += cbox(1.2, 4.6, 5.6, -22, -12, 'black')                # asa de transporte
    base += cbox(2.2, -1.4, 1.4, -38, -35.5, 'black')             # bloque de gases
    base += cbox(1.2, -1.4, 6.0, -47, -46, 'black') + cbox(0.5, 6.0, 6.9, -46.8, -46.2, 'black')
    base += box(-1.4, -2.6, -44, -0.6, -1.6, -26, 'black') + box(0.6, -2.6, -44, 1.4, -1.6, -26, 'black')  # bípode plegado
    base += cbox(3.2, -2.4, -1.4, -36, -33, 'black')
    base += cbox(6.0, -14, -4.0, 0, 10, 'od')                     # caja de munición
    base += cbox(6.2, -14.6, -14, -0.2, 10.2, 'black')
    base += box(-2.0, -8.6, -0.4, 2.0, -7.4, 0, 'black')          # asa de la caja
    base += rotx(cbox(3.2, -12.5, -4.0, 16.0, 19.6, 'polymer'), -18, (0, -4.0, 17.8))
    base += trigger_group(-4.0, 11.0, 16.0)
    base += cbox(3.8, -4.6, 3.0, 22, 37, 'polymer')
    base += cbox(3.0, -2.8, 1.2, 25, 34, 'dark')                  # hueco de la culata
    base += cbox(4.0, -5.4, 3.4, 37, 38.6, 'rubber')
    irons_up = cbox(2.6, 6.3, 7.6, 15.4, 17.2, 'black')
    irons_down = cbox(2.6, 6.3, 6.9, 15.4, 17.2, 'black')
    muzzle = cyl(1.25, 0, -54, -50, 'black')
    mag = []        # sin cargador ampliado; la caja de munición es parte de la base
    return dict(id='lm556', base=base, irons_up=irons_up, irons_down=irons_down, muzzle=muzzle, mag=mag, mag_ext=mag,
                grip=(0, -8.0, 19.0), iron_sight=(0, 6.9, 16.3), rail=(6.3, 9.0), muzzle_pt=(0, -50.0),
                under=(-3.2, -11.0), category='lmg')

def sr338():
    base = []
    base += cyl(2.0, 0, -6, 16, 'dark')                           # receptor
    base += rail(2.0, -5.5, 16, w=3.2)
    base += cyl(1.3, 0, -24, -6, 'dark') + cyl(1.0, 0, -60, -24, 'dark')   # cañón
    base += box(2.0, -0.6, 12.2, 4.6, 0.2, 13.0, 'steel')         # manija del cerrojo
    base += box(4.2, -1.4, 11.8, 5.6, 0.4, 13.4, 'black')
    base += cyl(1.1, 0, 16, 18, 'steel')                          # tapa del cerrojo
    base += cbox(4.8, -5.2, -0.6, -27, -4, 'tan')                 # guardamanos
    base += side_rails(-2.8, -25, -8, 2.55, 'dark') + side_rails(-2.8, -25, -8, -2.55, 'dark')
    base += cbox(4.6, -6.4, -1.4, -4, 16, 'tan')                  # chasis
    base += rotx(cbox(3.2, -14, -6.0, 12.5, 16.5, 'rubber'), -14, (0, -6.0, 14.5))
    base += trigger_group(-6.4, 8.0, 13.0, 'tan')
    base += cbox(3.8, -6.6, 1.8, 16, 40, 'tan')                   # culata
    base += cbox(3.0, -5.0, -1.0, 20, 34, 'dark')                 # hueco
    base += cbox(3.4, 1.8, 3.6, 25, 36, 'black')                  # carrillera
    base += cbox(4.0, -7.6, 2.4, 40, 42, 'rubber')                # cantonera
    base += cbox(1.6, -7.8, -6.6, 32, 38, 'black')                # monópode
    base += box(-1.3, -6.8, -25, -0.5, -5.2, -12, 'black') + box(0.5, -6.8, -25, 1.3, -5.2, -12, 'black')  # bípode
    irons_up = cbox(2.2, 3.4, 4.6, 14.0, 15.2, 'black') + cbox(0.6, 3.4, 4.6, -20.6, -20, 'black')
    irons_down = []
    muzzle = cbox(3.0, -1.2, 1.2, -66, -60, 'black')
    for z in (-65, -63.2, -61.4):
        muzzle += box(-1.55, -0.6, z, 1.55, 0.6, z + 0.9, 'dark')
    mag = cbox(2.8, -9.5, -6.4, 2.0, 9.0, 'black')
    ext = cbox(2.8, -13.5, -6.4, 2.0, 9.0, 'black') + cbox(3.2, -14.2, -13.5, 1.8, 9.2, 'tan')
    return dict(id='sr338', base=base, irons_up=irons_up, irons_down=irons_down, muzzle=muzzle, mag=mag, mag_ext=ext,
                grip=(0, -9.5, 15.5), iron_sight=(0, 4.6, 14.6), rail=(3.3, 5.0), muzzle_pt=(0, -60.0),
                under=(-5.2, -16.0), category='sniper')

def s12():
    base = []
    base += cbox(4.0, -2.6, 3.0, -4, 14, 'black')                 # receptor
    base += box(2.0, 0.0, 2, 2.1, 1.8, 9, 'dark')                 # ventana de expulsión
    base += rail(3.0, -2, 12, w=3.0)
    base += cyl(1.15, 1.2, -46, -4, 'dark')                       # cañón
    base += cbox(2.4, -0.4, 2.6, -40, -38, 'black')               # abrazadera
    base += cbox(4.4, -3.4, 0.6, -27, -12, 'polymer')             # corredera (pump)
    for z in range(-26, -13, 2):
        base += cbox(4.6, -3.0, 0.2, z, z + 0.8, 'rubber')
    base += box(-2.4, -1.6, 0, -2.0, 1.4, 10, 'black')            # portacartuchos
    for i, z in enumerate((1.0, 3.4, 5.8, 8.2)):
        base += box(-3.2, -1.2, z, -2.4, 0.6, z + 1.8, 'red_shell') + box(-3.2, 0.6, z, -2.4, 1.2, z + 1.8, 'brass')
    base += rotx(cbox(3.2, -11, -2.6, 11.6, 15.4, 'polymer'), -24, (0, -2.6, 13.5))
    base += trigger_group(-2.6, 5.5, 10.0)
    base += rotx(cbox(3.6, -5.0, 2.0, 14, 36, 'polymer'), 7, (0, 0, 14))
    base += rotx(cbox(3.8, -6.2, 2.4, 36, 37.6, 'rubber'), 7, (0, 0, 14))
    base += cbox(0.6, 2.3, 3.0, -45, -44.2, 'brass')              # punto de mira
    irons_up = box(-1.2, 4.2, 10, -0.3, 5.0, 11.6, 'black') + box(0.3, 4.2, 10, 1.2, 5.0, 11.6, 'black')
    irons_down = []
    muzzle = []
    mag = cyl(1.0, -1.4, -36, -4, 'black') + cbox(2.4, -2.6, -0.2, -37, -35.6, 'black')
    ext = cyl(1.0, -1.4, -45, -4, 'black') + cbox(2.4, -2.6, -0.2, -46, -44.6, 'black') + cbox(2.6, -2.8, 2.6, -40.6, -39.4, 'dark')
    return dict(id='s12', base=base, irons_up=irons_up, irons_down=irons_down, muzzle=muzzle, mag=mag, mag_ext=ext,
                grip=(0, -6.0, 14.5), iron_sight=(0, 4.8, 11.0), rail=(4.3, 4.5), muzzle_pt=(0, -46.0), bore_y=1.2,
                under=(-3.4, -19.5), category='shotgun')

def p9():
    base = []
    base += cbox(2.6, 0.0, 3.2, -12, 6, 'black')                  # corredera
    for z in (2.2, 3.2, 4.2, 5.2):                                # estrías
        base += box(1.3, 0.6, z, 1.35, 2.8, z + 0.5, 'dark') + box(-1.35, 0.6, z, -1.3, 2.8, z + 0.5, 'dark')
    base += box(1.3, 1.2, -6, 1.35, 2.6, -1, 'dark')              # ventana de expulsión
    base += cyl(0.55, 1.6, -12.6, -12, 'dark')                    # boca del cañón
    base += cbox(2.4, -1.8, 0.0, -11, 4.5, 'polymer')             # armazón
    base += cbox(2.2, -2.6, -1.8, -11, -5, 'polymer')             # riel inferior
    base += rotx(cbox(2.6, -10.2, -1.6, 0.4, 5.6, 'polymer'), -16, (0, -1.6, 3.0))
    base += trigger_group(-1.8, -5.0, 0.4, 'polymer')
    base += cbox(0.6, 3.2, 3.9, -11.2, -10.4, 'white')            # punto de mira
    irons_up = box(-1.2, 3.2, 4.2, -0.3, 4.0, 5.4, 'black') + box(0.3, 3.2, 4.2, 1.2, 4.0, 5.4, 'black')
    irons_down = list(irons_up)
    muzzle = []
    mag = rotx(cbox(2.8, -11.0, -10.2, 0.2, 5.8, 'black'), -16, (0, -1.6, 3.0))
    ext = rotx(cbox(2.4, -14.6, -10.2, 0.6, 5.4, 'black') + cbox(2.8, -15.4, -14.6, 0.2, 5.8, 'tan'), -16, (0, -1.6, 3.0))
    return dict(id='p9', base=base, irons_up=irons_up, irons_down=irons_down, muzzle=muzzle, mag=mag, mag_ext=ext,
                grip=(0, -5.0, 3.0), iron_sight=(0, 3.85, 5.0), rail=(3.2, 0.8), muzzle_pt=(0, -12.6), bore_y=1.6,
                under=None, category='pistol')

GUNS = [p9(), vx9(), xr4(), k47(), lm556(), sr338(), s12()]

# ------------------------------------------------------------------ ADITAMENTOS
# Miras: base en y=0 (encima del riel), centradas en z=0. 'sight' = altura del centro óptico.

def red_dot():
    b = cbox(3.0, 0, 1.0, -2.4, 2.4, 'black')
    b += box(-2.0, 1.0, -1.2, -1.4, 5.0, 1.2, 'black') + box(1.4, 1.0, -1.2, 2.0, 5.0, 1.2, 'black')
    b += cbox(4.0, 5.0, 5.6, -1.2, 1.2, 'black')
    b += cbox(2.8, 1.0, 1.5, -1.2, 1.2, 'black')
    b += box(2.0, 2.2, -0.6, 2.7, 3.4, 0.6, 'dark')                # perilla
    b += cbox(0.22, 3.08, 3.32, -0.1, 0.1, 'red_dot')               # punto rojo
    return dict(boxes=b, sight=3.2, length=4.8)

def holo():
    b = cbox(3.6, 0, 1.2, -3.2, 3.6, 'black')
    b += cbox(3.6, 1.2, 2.4, 1.6, 3.6, 'black')                      # caja de batería
    b += box(-2.2, 1.2, -3.0, -1.6, 5.4, 1.6, 'black') + box(1.6, 1.2, -3.0, 2.2, 5.4, 1.6, 'black')
    b += cbox(4.4, 5.4, 6.0, -3.0, 1.6, 'black')
    b += box(1.8, 3.2, 1.8, 2.4, 4.0, 3.2, 'dark')
    r = 0.9
    for i in range(12):                                              # anillo de la retícula
        a = 2 * math.pi * i / 12
        cx, cy = r * math.cos(a), 3.3 + r * math.sin(a)
        b += box(cx - 0.09, cy - 0.09, -0.6, cx + 0.09, cy + 0.09, -0.5, 'red_dot')
    b += cbox(0.16, 3.22, 3.38, -0.6, -0.5, 'red_dot')
    return dict(boxes=b, sight=3.3, length=6.8)

def acog():
    b = cbox(3.0, 0, 1.4, -4, 4, 'black')
    b += cyl(2.0, 3.6, -8, 7, 'od')
    b += cyl(2.5, 3.6, -10, -7.4, 'od')
    b += cyl(2.2, 3.6, 6.6, 9.4, 'black')
    b += cbox(1.2, 5.6, 6.6, -6, 2, 'od')
    b += cbox(0.8, 6.6, 7.0, -5, 1, 'glass')
    b += cbox(3.6, 1.0, 2.0, -3, 3, 'black')
    b += cbox(3.4, 2.6, 4.6, -10.1, -10, 'glass')
    return dict(boxes=b, sight=3.6, length=19.4)

def scope8():
    b = []
    for z in (-5.0, 4.0):
        b += cbox(3.0, 0, 3.2, z - 1.0, z + 1.0, 'black')
        b += cbox(4.0, 2.4, 6.0, z - 0.8, z + 0.8, 'black')
    b += cyl(1.75, 4.2, -14, 12, 'black')
    b += cyl(2.7, 4.2, -21, -13.5, 'black')
    b += cyl(2.2, 4.2, 11.5, 18, 'black')
    b += cbox(1.8, 5.8, 7.4, -1.6, 1.6, 'dark')
    b += box(1.6, 3.4, -1.6, 3.0, 5.0, 1.6, 'dark')
    b += cbox(4.4, 2.0, 6.4, -21.1, -21.0, 'glass')
    return dict(boxes=b, sight=4.2, length=39)

SCOPES = {'red_dot': red_dot(), 'holo_sight': holo(), 'acog_4x': acog(), 'scope_8x': scope8()}

# Bocachas: hacia -Z desde la boca del cañón (z=0), centradas en el eje del cañón (y=0).
def suppressor():
    b = cyl(1.9, 0, -15, 0.4, 'black') + cyl(2.0, 0, -15.2, -14.2, 'dark') + cyl(2.0, 0, -1.0, 0.0, 'dark')
    return dict(boxes=b, length=15.2)

def compensator():
    b = cbox(2.5, -1.25, 1.25, -5, 0.3, 'black')
    for z in (-4.2, -2.6, -1.0):
        b += cbox(1.6, 1.0, 1.35, z, z + 0.8, 'dark')
        b += box(1.0, -0.4, z, 1.35, 0.4, z + 0.8, 'dark') + box(-1.35, -0.4, z, -1.0, 0.4, z + 0.8, 'dark')
    return dict(boxes=b, length=5.3)

MUZZLES = {'suppressor': suppressor(), 'compensator': compensator()}

# Empuñaduras: cuelgan hacia abajo desde y=0, centradas en z=0.
def vgrip():
    b = cbox(2.6, -1.0, 0, -2.4, 2.4, 'black')
    b += cyl_y(1.2, 0, 0, -8.5, -1.0, 'polymer')
    b += cyl_y(1.35, 0, 0, -9.2, -8.5, 'black')
    for y in (-7.5, -6.0, -4.5, -3.0):
        b += cbox(2.5, y, y + 0.5, -1.25, 1.25, 'rubber')
    return dict(boxes=b)

def agrip():
    b = cbox(2.6, -1.0, 0, -4.0, 4.0, 'black')
    b += rotx(cbox(2.4, -4.2, -1.0, -3.6, 0.6, 'polymer'), -28, (0, -1.0, 0.0))
    b += cbox(2.4, -2.2, -1.0, 0.0, 3.6, 'polymer')
    return dict(boxes=b)

GRIPS = {'vertical_grip': vgrip(), 'angled_grip': agrip()}

# ------------------------------------------------------------------ OTROS ITEMS (granadas, munición...)
def frag():
    b = cyl_y(2.4, 0, 0, -3.0, 2.6, 'od') + cyl_y(2.6, 0, 0, -1.6, 1.2, 'od')
    b += cbox(1.6, 2.6, 4.0, -0.8, 0.8, 'gunmetal') + box(0.8, 2.0, -0.4, 1.4, 4.0, 3.4, 'steel')
    b += cyl_y(0.9, -0.9, -0.2, 4.0, 4.4, 'steel')
    return b

def smoke():
    b = cyl_y(2.0, 0, 0, -4.0, 3.0, 'grey') + cbox(3.6, -1.0, 0.4, -1.8, 1.8, 'white')
    b += cbox(1.4, 3.0, 4.2, -0.7, 0.7, 'gunmetal') + box(0.7, 2.2, -0.4, 1.3, 4.2, 3.2, 'steel')
    return b

def flash():
    b = cyl_y(1.8, 0, 0, -4.2, 3.0, 'dark')
    for y in (-3.2, -1.6, 0.0, 1.6):
        b += cbox(3.0, y, y + 0.7, -1.5, 1.5, 'steel')
    b += cbox(1.4, 3.0, 4.2, -0.7, 0.7, 'gunmetal') + box(0.7, 2.2, -0.4, 1.3, 4.2, 3.2, 'steel')
    return b

def cartridge(x, z, case_len, tip_len, r, mat_case='brass', mat_tip='copper'):
    b = cyl_y(r, x, z, 0, case_len, mat_case)
    b += cyl_y(r * 0.7, x, z, case_len, case_len + tip_len, mat_tip)
    return b

def ammo_box(case_len, tip_len, r, mat_case='brass', mat_tip='copper', count=3):
    b = cbox(9.0, -2.0, 0.0, -3.5, 3.5, 'od')
    pos = [(-2.6, -1.0), (0.0, 1.2), (2.6, -1.0)][:count]
    for x, z in pos:
        b += cartridge(x, z, case_len, tip_len, r, mat_case, mat_tip)
    return b

AMMO = {
    'ammo_9mm': ammo_box(2.0, 1.2, 0.8),
    'ammo_556': ammo_box(4.4, 1.8, 0.75),
    'ammo_762': ammo_box(4.0, 2.0, 0.9),
    'ammo_338': ammo_box(6.0, 2.6, 1.0),
    'ammo_12g': ammo_box(5.0, 0.0, 1.3, 'red_shell', 'brass'),
}
# cartuchos de escopeta: base de latón abajo
AMMO['ammo_12g'] = cbox(9.0, -2.0, 0.0, -3.5, 3.5, 'od')
for x, z in [(-2.6, -1.0), (0.0, 1.2), (2.6, -1.0)]:
    AMMO['ammo_12g'] += cyl_y(1.3, x, z, 0, 1.2, 'brass') + cyl_y(1.25, x, z, 1.2, 6.0, 'red_shell')

def gun_parts():
    b = cbox(6, -1.0, 0.0, -4, 4, 'gunmetal')
    b += cyl(0.8, 1.0, -5, 3, 'dark', cx=-1.5) + cbox(2.0, 0, 3.0, 0, 3, 'black', cx=2.0)
    b += box(-3.0, 0, 3.4, 3.0, 0.6, 4.6, 'steel')
    return b
