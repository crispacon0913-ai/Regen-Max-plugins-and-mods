#!/usr/bin/env python3
"""
Genera todos los assets del mod RegenMax Arms a partir de tools/gun_designs.py:
modelos de item (JSON), definiciones de item, textura atlas, GunModelData.java y vistas previas.
Uso: python3 tools/gen_assets.py [--preview]
"""
import json, math, os, sys, shutil
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.path.insert(0, os.path.dirname(__file__))
import gun_designs as D

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..'))
ASSETS = os.path.join(ROOT, 'src/main/resources/assets/regenmaxarms')
NS = 'regenmaxarms'
K = 0.38  # px de modelo por unidad de diseño

# ------------------------------------------------------------------ MATERIALES / ATLAS
MATERIALS = {
    'black': 0x2b2c2f, 'dark': 0x1c1d20, 'gunmetal': 0x4a4e54, 'steel': 0x8d939b, 'polymer': 0x252527,
    'rubber': 0x161616, 'tan': 0xa58a5e, 'od': 0x4f5a3a, 'wood': 0x80502a, 'wood_dark': 0x5c3519,
    'brass': 0xc9a33c, 'copper': 0xb4703a, 'red_shell': 0xa3241f, 'glass': 0x30566e, 'red_dot': 0xff2a2a,
    'orange': 0x8a4a22, 'white': 0xe6e6e6, 'grey': 0x7d7f82, 'silver': 0xb9bdc3,
}
MAT_INDEX = {m: i for i, m in enumerate(MATERIALS)}
ATLAS = 64           # textura 64x64, celdas de 8x8 texeles
CELL = 8

def make_atlas():
    rng = np.random.default_rng(7)
    img = np.zeros((ATLAS, ATLAS, 4), np.uint8)
    for m, i in MAT_INDEX.items():
        col = MATERIALS[m]
        base = np.array([(col >> 16) & 255, (col >> 8) & 255, col & 255], float)
        cx, cy = (i % 8) * CELL, (i // 8) * CELL
        noise_amp = 0.0 if m in ('red_dot', 'glass') else (10 if m in ('wood', 'wood_dark') else 6)
        for y in range(CELL):
            for x in range(CELL):
                n = rng.normal(0, 1) * noise_amp
                if m in ('wood', 'wood_dark'):
                    n += math.sin(y * 1.7 + x * 0.3) * 8
                c = np.clip(base + n, 0, 255)
                img[cy + y, cx + x, :3] = c
                img[cy + y, cx + x, 3] = 255
    return Image.fromarray(img, 'RGBA')

def uv_for(mat):
    i = MAT_INDEX[mat]
    u = (i % 8) * CELL * 16 / ATLAS
    v = (i // 8) * CELL * 16 / ATLAS
    s = CELL * 16 / ATLAS
    return [u + s * 0.2, v + s * 0.2, u + s * 0.8, v + s * 0.8]

# ------------------------------------------------------------------ CONVERSIÓN A ELEMENTOS
def r3(v):
    return [round(float(x), 4) for x in v]

def to_elements(boxes, xf):
    """xf(p) convierte un punto de diseño en coordenadas de modelo (px)."""
    els = []
    for (x0, y0, z0, x1, y1, z1, mat, rot) in boxes:
        a = xf((x0, y0, z0)); b = xf((x1, y1, z1))
        frm = [min(a[i], b[i]) for i in range(3)]
        to = [max(a[i], b[i]) for i in range(3)]
        for i in range(3):
            if to[i] - frm[i] < 0.02:
                to[i] = frm[i] + 0.02
        uv = uv_for(mat)
        el = {'from': r3(frm), 'to': r3(to),
              'faces': {f: {'uv': uv, 'texture': '#atlas'} for f in ('north', 'south', 'east', 'west', 'up', 'down')}}
        if rot is not None:
            axis, angle, origin = rot
            el['rotation'] = {'origin': r3(xf(origin)), 'axis': axis, 'angle': angle}
        for i in range(3):
            if frm[i] < -16 or to[i] > 32:
                raise ValueError(f'elemento fuera de límites {frm} {to}')
        els.append(el)
    return els

# ------------------------------------------------------------------ ROTACIONES
def rot_axis(axis, deg):
    t = math.radians(deg); c, s = math.cos(t), math.sin(t)
    if axis == 'x': return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
    if axis == 'y': return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])

def euler_xyz(R):
    """Ángulos (x,y,z) tales que R = Rx(x)·Ry(y)·Rz(z) (convención de ItemTransform)."""
    sy = max(-1.0, min(1.0, R[0, 2]))
    y = math.asin(sy)
    x = math.atan2(-R[1, 2], R[2, 2])
    z = math.atan2(-R[0, 1], R[0, 0])
    return [round(math.degrees(x), 3), round(math.degrees(y), 3), round(math.degrees(z), 3)]

def box_corners(b, xf):
    x0, y0, z0, x1, y1, z1, mat, rot = b
    pts = []
    for x in (x0, x1):
        for y in (y0, y1):
            for z in (z0, z1):
                pts.append(np.array(xf((x, y, z)), float))
    if rot is not None:
        axis, ang, o = rot
        R = rot_axis(axis, ang); o = np.array(xf(o), float)
        pts = [R @ (p - o) + o for p in pts]
    return pts

# ------------------------------------------------------------------ GENERACIÓN DE ARMAS
GUI_R = rot_axis('z', 32) @ rot_axis('y', -90)   # vista lateral, cañón arriba a la derecha
S_FP = {'pistol': 0.5, 'smg': 0.42, 'rifle': 0.4, 'lmg': 0.4, 'sniper': 0.38, 'shotgun': 0.4}
S_TP = {'pistol': 0.55, 'smg': 0.42, 'rifle': 0.4, 'lmg': 0.4, 'sniper': 0.38, 'shotgun': 0.4}
HIP = {'pistol': (0.20, -0.20, -0.52), 'smg': (0.20, -0.23, -0.58), 'rifle': (0.20, -0.25, -0.48),
       'lmg': (0.21, -0.27, -0.46), 'sniper': (0.20, -0.25, -0.46), 'shotgun': (0.20, -0.25, -0.48)}
EYE_DIST = {'iron': 0.24, 'red_dot': 0.24, 'holo_sight': 0.22, 'acog_4x': 0.12, 'scope_8x': 0.12}

def scope_boxes(gun, sid):
    rail_y, rail_z = gun['rail']
    sc = D.SCOPES[sid]
    return [(b[0], b[1] + rail_y, b[2] + rail_z, b[3], b[4] + rail_y, b[5] + rail_z, b[6],
             None if b[7] is None else (b[7][0], b[7][1], (b[7][2][0], b[7][2][1] + rail_y, b[7][2][2] + rail_z))) for b in sc['boxes']]

def offset_boxes(boxes, dy, dz):
    return [(b[0], b[1] + dy, b[2] + dz, b[3], b[4] + dy, b[5] + dz, b[6],
             None if b[7] is None else (b[7][0], b[7][1], (b[7][2][0], b[7][2][1] + dy, b[7][2][2] + dz))) for b in boxes]

ALLOWED = {
    'p9': {'scope': ['red_dot'], 'muzzle': ['suppressor', 'compensator'], 'grip': [], 'mag': True},
    'vx9': {'scope': ['red_dot', 'holo_sight'], 'muzzle': ['suppressor', 'compensator'], 'grip': ['vertical_grip', 'angled_grip'], 'mag': True},
    'xr4': {'scope': ['red_dot', 'holo_sight', 'acog_4x'], 'muzzle': ['suppressor', 'compensator'], 'grip': ['vertical_grip', 'angled_grip'], 'mag': True},
    'k47': {'scope': ['red_dot', 'holo_sight', 'acog_4x'], 'muzzle': ['suppressor', 'compensator'], 'grip': ['vertical_grip', 'angled_grip'], 'mag': True},
    'lm556': {'scope': ['red_dot', 'holo_sight', 'acog_4x'], 'muzzle': ['suppressor', 'compensator'], 'grip': ['vertical_grip', 'angled_grip'], 'mag': False},
    'sr338': {'scope': ['red_dot', 'holo_sight', 'acog_4x', 'scope_8x'], 'muzzle': ['suppressor'], 'grip': [], 'mag': True},
    's12': {'scope': ['red_dot', 'holo_sight'], 'muzzle': [], 'grip': ['vertical_grip'], 'mag': True},
}

def gun_parts(gun):
    """Devuelve dict nombre_parte -> lista de cajas (unidades de diseño)."""
    al = ALLOWED[gun['id']]
    bore_y = gun.get('bore_y', 0.0)
    mz = gun['muzzle_pt'][1]
    parts = {'base': gun['base'], 'irons_up': gun['irons_up'], 'irons_down': gun['irons_down'],
             'muzzle_default': gun['muzzle'], 'mag': gun['mag'], 'mag_ext': gun['mag_ext']}
    for sid in al['scope']:
        parts['scope_' + sid] = scope_boxes(gun, sid)
    for mid in al['muzzle']:
        parts['muzzle_' + mid] = offset_boxes(D.MUZZLES[mid]['boxes'], bore_y, mz)
    for gid in al['grip']:
        uy, uz = gun['under']
        parts['grip_' + gid] = offset_boxes(D.GRIPS[gid]['boxes'], uy, uz)
    return {k: v for k, v in parts.items()}

def compute_gun(gun):
    parts = gun_parts(gun)
    allb = [b for v in parts.values() for b in v]
    pts = []
    ident = lambda p: p
    for b in allb:
        pts += box_corners(b, ident)
    pts = np.array(pts)
    lo, hi = pts.min(0), pts.max(0)
    C = (lo + hi) / 2
    xf = lambda p: [8 + K * (p[0] - C[0]), 8 + K * (p[1] - C[1]), 8 + K * (p[2] - C[2])]
    cat = gun['category']
    g = np.array(xf(gun['grip']))

    # --- displays
    s_fp, s_tp = S_FP[cat], S_TP[cat]
    t_fp = (s_fp * (8 - g)).tolist()
    t_tp = (s_tp * (8 - g) + np.array([0, -1.0, 0.5])).tolist()
    # GUI: solo con la base + cargador estándar
    gpts = []
    for b in parts['base'] + parts['mag'] + parts['muzzle_default'] + parts['irons_up']:
        gpts += box_corners(b, xf)
    gpts = np.array(gpts) - 8.0
    rp = (GUI_R @ gpts.T).T
    lo2, hi2 = rp.min(0), rp.max(0)
    ext = max(hi2[0] - lo2[0], hi2[1] - lo2[1])
    s_gui = min(4.0, 14.6 / ext)
    c2 = (lo2 + hi2) / 2 * s_gui
    t_gui = (-c2).tolist(); t_gui[2] = 0
    gui_rot = euler_xyz(GUI_R)
    display = {
        'firstperson_righthand': {'rotation': [0, 0, 0], 'translation': r3(t_fp), 'scale': [s_fp] * 3},
        'firstperson_lefthand': {'rotation': [0, 0, 0], 'translation': r3(t_fp), 'scale': [s_fp] * 3},
        'thirdperson_righthand': {'rotation': [0, 0, 0], 'translation': r3(t_tp), 'scale': [s_tp] * 3},
        'thirdperson_lefthand': {'rotation': [0, 0, 0], 'translation': r3(t_tp), 'scale': [s_tp] * 3},
        'gui': {'rotation': gui_rot, 'translation': r3(t_gui), 'scale': [round(s_gui, 4)] * 3},
        'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [round(s_gui * 0.5, 4)] * 3},
        'fixed': {'rotation': euler_xyz(rot_axis('y', -90)), 'translation': r3(t_gui), 'scale': [round(s_gui, 4)] * 3},
        'head': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.01] * 3},
    }

    # --- datos de primera persona (cadera / apuntar) en bloques, relativos al agarre
    def local(p):
        q = np.array(xf(p))
        return s_fp * (q - g) / 16.0
    hip = list(HIP[cat])
    ads = {}
    iron = local(gun['iron_sight'])
    ads[''] = [-iron[0], -iron[1], -EYE_DIST['iron'] - iron[2]]
    for sid in ALLOWED[gun['id']]['scope']:
        rail_y, rail_z = gun['rail']
        sc = D.SCOPES[sid]
        p = (0, rail_y + sc['sight'], rail_z + sc['length'] / 2)
        l = local(p)
        ads[sid] = [-l[0], -l[1], -EYE_DIST[sid] - l[2]]
    return dict(parts=parts, xf=xf, display=display, hip=hip, ads=ads, C=C, g=g, s_fp=s_fp)

def model_json(boxes, xf, display):
    return {'textures': {'atlas': f'{NS}:item/gun_atlas', 'particle': f'{NS}:item/gun_atlas'},
            'gui_light': 'front', 'elements': to_elements(boxes, xf), 'display': display}

def ref(path):
    return {'type': 'minecraft:model', 'model': f'{NS}:item/{path}'}

def select(index, cases, fallback):
    if not cases:
        return fallback
    return {'type': 'minecraft:select', 'property': 'minecraft:custom_model_data', 'index': index,
            'cases': [{'when': w, 'model': m} for w, m in cases], 'fallback': fallback}

EMPTY = {'type': 'minecraft:empty'}

def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(data, f, indent=1)

def generate():
    models_dir = os.path.join(ASSETS, 'models/item')
    items_dir = os.path.join(ASSETS, 'items')
    for d in (models_dir, items_dir):
        if os.path.isdir(d):
            shutil.rmtree(d)
    os.makedirs(os.path.join(ASSETS, 'textures/item'), exist_ok=True)
    make_atlas().save(os.path.join(ASSETS, 'textures/item/gun_atlas.png'))

    java_hip, java_ads = [], []
    results = {}
    for gun in D.GUNS:
        gid = gun['id']
        r = compute_gun(gun)
        results[gid] = r
        for pname, boxes in r['parts'].items():
            if boxes:
                write_json(os.path.join(models_dir, 'gun', f'{gid}_{pname}.json'), model_json(boxes, r['xf'], r['display']))
        P = lambda n: ref(f'gun/{gid}_{n}') if r['parts'].get(n) else EMPTY
        al = ALLOWED[gid]
        irons_down = P('irons_down')
        scope_sel = select(0, [(sid, {'type': 'minecraft:composite', 'models': [P('scope_' + sid), irons_down]}) for sid in al['scope']], P('irons_up'))
        muzzle_sel = select(1, [(m, P('muzzle_' + m)) for m in al['muzzle']], P('muzzle_default'))
        grip_sel = select(2, [(g, P('grip_' + g)) for g in al['grip']], EMPTY)
        mag_sel = select(3, [('extended_mag', P('mag_ext'))] if al['mag'] else [], P('mag'))
        write_json(os.path.join(items_dir, f'{gid}.json'),
                   {'model': {'type': 'minecraft:composite', 'models': [P('base'), scope_sel, muzzle_sel, grip_sel, mag_sel]}})
        java_hip.append(f'\t\tHIP.put("{gid}", new float[]{{{r["hip"][0]:.4f}F, {r["hip"][1]:.4f}F, {r["hip"][2]:.4f}F}});')
        for sid, v in r['ads'].items():
            java_ads.append(f'\t\tADS.put("{gid}|{sid}", new float[]{{{v[0]:.4f}F, {v[1]:.4f}F, {v[2]:.4f}F}});')

    # --- items simples (aditamentos sueltos, granadas, munición, piezas)
    simple = {}
    for sid, sc in D.SCOPES.items():
        simple[sid] = sc['boxes']
    for mid, m in D.MUZZLES.items():
        simple[mid] = m['boxes']
    for gid_, g in D.GRIPS.items():
        simple[gid_] = g['boxes']
    simple['extended_mag'] = D.cbox(3.0, -16, 0, -3, 3, 'black') + D.cbox(3.4, -17, -16, -3.2, 3.2, 'tan') + D.cbox(2.4, 0, 0.8, -2.6, 2.6, 'brass')
    simple['frag_grenade'] = D.frag()
    simple['smoke_grenade'] = D.smoke()
    simple['flashbang'] = D.flash()
    simple.update(D.AMMO)
    simple['gun_parts'] = D.gun_parts()
    for name, boxes in simple.items():
        pts = []
        for b in boxes:
            pts += box_corners(b, lambda p: p)
        pts = np.array(pts)
        lo, hi = pts.min(0), pts.max(0)
        C = (lo + hi) / 2
        ext = max(hi - lo)
        k = min(2.5, 13.0 / ext)
        xf = (lambda C, k: (lambda p: [8 + k * (p[0] - C[0]), 8 + k * (p[1] - C[1]), 8 + k * (p[2] - C[2])]))(C, k)
        long_z = (hi[2] - lo[2]) > (hi[1] - lo[1]) * 1.4
        gui_rot = euler_xyz(GUI_R) if long_z else [20, -35, 0]
        display = {
            'gui': {'rotation': gui_rot, 'translation': [0, 0, 0], 'scale': [1.0, 1.0, 1.0]},
            'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
            'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
            'thirdperson_righthand': {'rotation': [0, 0, 0], 'translation': [0, 1, 1], 'scale': [0.45, 0.45, 0.45]},
            'thirdperson_lefthand': {'rotation': [0, 0, 0], 'translation': [0, 1, 1], 'scale': [0.45, 0.45, 0.45]},
            'firstperson_righthand': {'rotation': [0, -20, 0], 'translation': [1, 2, -4], 'scale': [0.24, 0.24, 0.24]},
            'firstperson_lefthand': {'rotation': [0, -20, 0], 'translation': [1, 2, -4], 'scale': [0.24, 0.24, 0.24]},
        }
        write_json(os.path.join(models_dir, f'{name}.json'), model_json(boxes, xf, display))
        write_json(os.path.join(items_dir, f'{name}.json'), {'model': ref(name)})

    # --- GunModelData.java
    java = f'''package com.regenmax.arms.client.render;

import java.util.HashMap;
import java.util.Map;

/**
 * GENERADO por tools/gen_assets.py, no editar a mano.
 * Posiciones del arma en primera persona (bloques, espacio de cámara) desde la cadera y apuntando con cada mira.
 */
public final class GunModelData {{
	private static final Map<String, float[]> HIP = new HashMap<>();
	private static final Map<String, float[]> ADS = new HashMap<>();
	private static final float[] DEFAULT = {{0.2F, -0.2F, -0.4F}};

	static {{
{chr(10).join(java_hip)}
{chr(10).join(java_ads)}
	}}

	public static float[] hip(String gun) {{
		return HIP.getOrDefault(gun, DEFAULT);
	}}

	public static float[] ads(String gun, String scope) {{
		float[] v = ADS.get(gun + "|" + scope);
		return v != null ? v : ADS.getOrDefault(gun + "|", DEFAULT);
	}}

	private GunModelData() {{
	}}
}}
'''
    with open(os.path.join(ROOT, 'src/client/java/com/regenmax/arms/client/render/GunModelData.java'), 'w') as f:
        f.write(java)
    return results

# ------------------------------------------------------------------ VISTA PREVIA (rasterizador por software)
SHADE = {'up': 1.0, 'down': 0.5, 'north': 0.8, 'south': 0.8, 'east': 0.6, 'west': 0.6}

def element_quads(el):
    f, t = np.array(el['from']), np.array(el['to'])
    x0, y0, z0 = f; x1, y1, z1 = t
    faces = {
        'north': [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)],
        'south': [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)],
        'west': [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)],
        'east': [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)],
        'down': [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)],
        'up': [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
    }
    rot = el.get('rotation')
    out = []
    for name, q in faces.items():
        q = np.array(q, float)
        if rot:
            R = rot_axis(rot['axis'], rot['angle']); o = np.array(rot['origin'])
            q = (R @ (q - o).T).T + o
        out.append((name, q))
    return out

def mat_color(el):
    u, v = el['faces']['north']['uv'][:2]
    s = CELL * 16 / ATLAS
    i = int((v // s) * 8 + (u // s))
    for m, idx in MAT_INDEX.items():
        if idx == i:
            c = MATERIALS[m]
            return np.array([(c >> 16) & 255, (c >> 8) & 255, c & 255], float)
    return np.array([255, 0, 255], float)

def render(quads_world, W, H, project, bg=(150, 170, 190)):
    """quads_world: lista de (puntos Nx3 en espacio de cámara, color, normal_shade). project -> (x,y,depth)."""
    img = Image.new('RGB', (W, H), bg)
    dr = ImageDraw.Draw(img)
    polys = []
    for pts, col in quads_world:
        pr = [project(p) for p in pts]
        if any(p is None for p in pr):
            continue
        depth = np.mean([p[2] for p in pr])
        polys.append((depth, [(p[0], p[1]) for p in pr], col))
    polys.sort(key=lambda x: -x[0])
    for _, poly, col in polys:
        dr.polygon(poly, fill=tuple(int(c) for c in col), outline=tuple(int(c * 0.7) for c in col))
    return img

def lit(col, normal):
    light = np.array([0.3, 0.8, 0.5]); light /= np.linalg.norm(light)
    d = abs(float(np.dot(normal, light)))
    return np.clip(col * (0.45 + 0.65 * d) + 12, 0, 255)

def model_quads(model, M, offset):
    """Transforma un modelo (JSON) con la matriz 3x3 M y desplazamiento, en bloques."""
    out = []
    for el in model['elements']:
        col = mat_color(el)
        for name, q in element_quads(el):
            p = (M @ (q / 16.0 - 0.5).T).T + offset
            n = np.cross(p[1] - p[0], p[3] - p[0])
            nn = np.linalg.norm(n)
            if nn < 1e-9:
                continue
            n /= nn
            out.append((p, lit(col, n), n))
    return out

def perspective(W, H, fov):
    f = (H / 2) / math.tan(math.radians(fov) / 2)
    def pr(p):
        if p[2] > -0.02:
            return None
        return (W / 2 + f * p[0] / -p[2], H / 2 - f * p[1] / -p[2], -p[2])
    return pr

def load_model(path):
    with open(path) as f:
        return json.load(f)

def gun_models(gid, results, scope='', muzzle='', grip='', mag=''):
    md = os.path.join(ASSETS, 'models/item/gun')
    names = ['base']
    parts = results[gid]['parts']
    names.append(('scope_' + scope) if scope else 'irons_up')
    if scope:
        names.append('irons_down')
    names.append(('muzzle_' + muzzle) if muzzle else 'muzzle_default')
    if grip:
        names.append('grip_' + grip)
    names.append('mag_ext' if mag else 'mag')
    out = []
    for n in names:
        if parts.get(n):
            out.append(load_model(os.path.join(md, f'{gid}_{n}.json')))
    return out

def preview(results, outdir):
    os.makedirs(outdir, exist_ok=True)
    W, H = 960, 540
    sheets = []
    configs = {
        'p9': dict(scope='red_dot', muzzle='suppressor', mag='1'),
        'vx9': dict(scope='holo_sight', muzzle='suppressor', grip='angled_grip'),
        'xr4': dict(scope='acog_4x', muzzle='compensator', grip='vertical_grip', mag='1'),
        'k47': dict(scope='red_dot', grip='vertical_grip'),
        'lm556': dict(scope='holo_sight', grip='vertical_grip'),
        'sr338': dict(scope='scope_8x', muzzle='suppressor'),
        's12': dict(scope='red_dot', grip='vertical_grip'),
    }
    for gid, r in results.items():
        frames = []
        for label, cfg in (('base', {}), ('equipada', configs[gid])):
            models = gun_models(gid, results, **cfg)
            # Vista lateral (cámara ortográfica, lado derecho, cañón a la derecha)
            M = rot_axis('y', -90)
            quads = []
            for m in models:
                quads += model_quads(m, M, np.zeros(3))
            allp = np.concatenate([q for q, c, n in quads]); scale = 0.85 * W / (allp[:, 0].max() - allp[:, 0].min()); cx0 = (allp[:, 0].max() + allp[:, 0].min()) / 2; cy0 = (allp[:, 1].max() + allp[:, 1].min()) / 2
            def ortho(p):
                return (W / 2 + (p[0] - cx0) * scale, H / 2 - (p[1] - cy0) * scale, -p[2])
            frames.append(render([(q, c) for q, c, n in quads], W, H, ortho, bg=(205, 210, 215)))
        # Primera persona: cadera y apuntando
        for aim in (0.0, 1.0):
            sid = configs[gid].get('scope', '')
            if aim == 0.0:
                pos = np.array(r['hip']); models = gun_models(gid, results)
            else:
                pos = np.array(r['ads'].get(sid, r['ads'][''])); models = gun_models(gid, results, **configs[gid])
            disp = models[0]['display']['firstperson_righthand']
            s = disp['scale'][0]; t = np.array(disp['translation']) / 16.0
            quads = []
            for m in models:
                quads += model_quads(m, np.eye(3) * s, pos + t)
            img = render([(q, c) for q, c, n in quads], W, H, perspective(W, H, 70), bg=(120, 160, 200))
            d = ImageDraw.Draw(img)
            d.line([(W / 2 - 8, H / 2), (W / 2 + 8, H / 2)], fill=(255, 255, 255)); d.line([(W / 2, H / 2 - 8), (W / 2, H / 2 + 8)], fill=(255, 255, 255))
            frames.append(img)
        sheet = Image.new('RGB', (W * 2, H * 2))
        for i, fr in enumerate(frames):
            sheet.paste(fr, ((i % 2) * W, (i // 2) * H))
        dr = ImageDraw.Draw(sheet)
        dr.text((10, 10), f'{gid}: base / con aditamentos / 1a persona cadera / apuntando', fill=(0, 0, 0))
        sheet = sheet.resize((W, H))
        sheet.save(os.path.join(outdir, f'{gid}.png'))
        sheets.append(sheet)
    return sheets

def gui_icons(results, outdir, extra_names):
    """Iconos de inventario simulados (vista GUI)."""
    size = 128
    imgs = []
    md = os.path.join(ASSETS, 'models/item')
    entries = [(gid, gun_models(gid, results)) for gid in results] + [(n, [load_model(os.path.join(md, f'{n}.json'))]) for n in extra_names]
    for name, models in entries:
        disp = models[0]['display']['gui']
        R = rot_axis('x', disp['rotation'][0]) @ rot_axis('y', disp['rotation'][1]) @ rot_axis('z', disp['rotation'][2])
        s = disp['scale'][0]; t = np.array(disp['translation']) / 16.0
        quads = []
        for m in models:
            quads += model_quads(m, R * s, t)
        def ortho(p):
            return (size / 2 + p[0] * size, size / 2 - p[1] * size, -p[2])
        img = render([(q, c) for q, c, n in quads], size, size, ortho, bg=(139, 139, 139))
        imgs.append((name, img))
    cols = 8
    rows = (len(imgs) + cols - 1) // cols
    sheet = Image.new('RGB', (cols * size, rows * size), (100, 100, 100))
    for i, (n, im) in enumerate(imgs):
        sheet.paste(im, ((i % cols) * size, (i // cols) * size))
    sheet.save(os.path.join(outdir, 'icons.png'))

if __name__ == '__main__':
    results = generate()
    if '--preview' in sys.argv:
        out = os.path.join(ROOT, 'build/preview')
        preview(results, out)
        extra = list(D.SCOPES) + list(D.MUZZLES) + list(D.GRIPS) + ['extended_mag', 'frag_grenade', 'smoke_grenade', 'flashbang'] + list(D.AMMO) + ['gun_parts']
        gui_icons(results, out, extra)
    print('ok')
