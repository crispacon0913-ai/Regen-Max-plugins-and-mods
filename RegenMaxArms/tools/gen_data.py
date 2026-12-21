#!/usr/bin/env python3
"""Genera sounds.json, idiomas, recetas, tipo de daño, etiquetas, texturas de mira e icono."""
import json, math, os
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..'))
RES = os.path.join(ROOT, 'src/main/resources')
A = os.path.join(RES, 'assets/regenmaxarms')
DATA = os.path.join(RES, 'data')
NS = 'regenmaxarms'
GUNS = ['p9', 'vx9', 'xr4', 'k47', 'lm556', 'sr338', 's12']

def w(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8') as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)

# ---------------- sounds.json
def snd(names, subtitle, **kw):
    return {'sounds': [dict({'name': f'{NS}:{n}'}, **kw) for n in names], 'subtitle': f'subtitles.{NS}.{subtitle}'}

sounds = {}
for g in GUNS:
    sounds[f'gun.{g}.shot'] = snd([f'gun/{g}_shot1', f'gun/{g}_shot2'], 'gun_shot')
sounds['gun.suppressed'] = snd(['gun/suppressed1', 'gun/suppressed2'], 'gun_suppressed')
sounds['gun.dry_fire'] = snd(['gun/dry_fire'], 'gun_dry')
sounds['gun.reload_mag'] = snd(['gun/reload_mag'], 'gun_reload')
sounds['gun.reload_lmg'] = snd(['gun/reload_lmg'], 'gun_reload')
sounds['gun.reload_shell'] = snd(['gun/reload_shell'], 'gun_reload')
sounds['gun.bolt'] = snd(['gun/bolt'], 'gun_bolt')
sounds['gun.pump'] = snd(['gun/pump'], 'gun_pump')
sounds['gun.fire_mode'] = snd(['gun/fire_mode'], 'gun_fire_mode')
sounds['gun.attach'] = snd(['gun/attach'], 'gun_attach')
sounds['gun.impact'] = snd(['gun/impact1', 'gun/impact2', 'gun/impact3'], 'gun_impact')
sounds['gun.whiz'] = snd(['gun/whiz1', 'gun/whiz2'], 'gun_whiz')
sounds['gun.hitmarker'] = snd(['gun/hitmarker'], 'gun_hit')
sounds['gun.headshot'] = snd(['gun/headshot'], 'gun_headshot')
sounds['grenade.pin'] = snd(['grenade/pin'], 'grenade_pin')
sounds['grenade.bounce'] = snd(['grenade/bounce1', 'grenade/bounce2'], 'grenade_bounce')
sounds['grenade.flash'] = snd(['grenade/flash'], 'grenade_flash')
sounds['grenade.smoke'] = snd(['grenade/smoke'], 'grenade_smoke')
sounds['grenade.frag'] = snd(['grenade/frag'], 'grenade_frag')
sounds['player.slide'] = snd(['player/slide'], 'player_slide')
w(os.path.join(A, 'sounds.json'), sounds)

# ---------------- idiomas
ES = {
    'itemGroup.regenmaxarms': 'RegenMax Arms',
    'item.regenmaxarms.p9': 'Pistola P9',
    'item.regenmaxarms.vx9': 'Subfusil VX-9',
    'item.regenmaxarms.xr4': 'Fusil de asalto XR-4',
    'item.regenmaxarms.k47': 'Fusil de asalto K-47',
    'item.regenmaxarms.lm556': 'Ametralladora LM-556',
    'item.regenmaxarms.sr338': 'Francotirador SR-338',
    'item.regenmaxarms.s12': 'Escopeta S-12',
    'item.regenmaxarms.ammo_9mm': 'Munición 9 mm',
    'item.regenmaxarms.ammo_556': 'Munición 5.56 mm',
    'item.regenmaxarms.ammo_762': 'Munición 7.62 mm',
    'item.regenmaxarms.ammo_338': 'Munición .338',
    'item.regenmaxarms.ammo_12g': 'Cartuchos calibre 12',
    'item.regenmaxarms.red_dot': 'Mira de punto rojo',
    'item.regenmaxarms.holo_sight': 'Mira holográfica',
    'item.regenmaxarms.acog_4x': 'Mira 4x',
    'item.regenmaxarms.scope_8x': 'Mira telescópica 8x',
    'item.regenmaxarms.suppressor': 'Silenciador',
    'item.regenmaxarms.compensator': 'Compensador',
    'item.regenmaxarms.vertical_grip': 'Empuñadura vertical',
    'item.regenmaxarms.angled_grip': 'Empuñadura angulada',
    'item.regenmaxarms.extended_mag': 'Cargador ampliado',
    'item.regenmaxarms.frag_grenade': 'Granada de fragmentación',
    'item.regenmaxarms.smoke_grenade': 'Granada de humo',
    'item.regenmaxarms.flashbang': 'Granada cegadora',
    'item.regenmaxarms.gun_parts': 'Piezas de arma',
    'entity.regenmaxarms.grenade': 'Granada',
    'key.category.regenmaxarms.main': 'RegenMax Arms',
    'key.regenmaxarms.reload': 'Recargar',
    'key.regenmaxarms.fire_mode': 'Cambiar modo de disparo',
    'firemode.regenmaxarms.semi': 'Semiautomático',
    'firemode.regenmaxarms.burst': 'Ráfaga',
    'firemode.regenmaxarms.auto': 'Automático',
    'tooltip.regenmaxarms.category.pistol': 'Pistola',
    'tooltip.regenmaxarms.category.smg': 'Subfusil',
    'tooltip.regenmaxarms.category.rifle': 'Fusil de asalto',
    'tooltip.regenmaxarms.category.lmg': 'Ametralladora ligera',
    'tooltip.regenmaxarms.category.sniper': 'Fusil de francotirador',
    'tooltip.regenmaxarms.category.shotgun': 'Escopeta',
    'tooltip.regenmaxarms.ammo': 'Munición: %s / %s (%s)',
    'tooltip.regenmaxarms.fire_mode': 'Modo: %s',
    'tooltip.regenmaxarms.stats': 'Daño %s · %s DPM · Alcance %s',
    'tooltip.regenmaxarms.attachments': 'Aditamentos:',
    'tooltip.regenmaxarms.gun_hint': 'Clic izq. disparar · clic der. apuntar · R recargar · B modo',
    'tooltip.regenmaxarms.attach_hint': 'Arrástralo sobre un arma en el inventario para instalarlo',
    'tooltip.regenmaxarms.slot.scope': 'Ranura: mira',
    'tooltip.regenmaxarms.slot.muzzle': 'Ranura: bocacha',
    'tooltip.regenmaxarms.slot.grip': 'Ranura: empuñadura',
    'tooltip.regenmaxarms.slot.magazine': 'Ranura: cargador',
    'tooltip.regenmaxarms.attachment.red_dot': 'Zoom 1.2x, apuntado limpio',
    'tooltip.regenmaxarms.attachment.holo_sight': 'Zoom 1.35x, retícula circular',
    'tooltip.regenmaxarms.attachment.acog_4x': 'Zoom 4x · apuntar un poco más lento',
    'tooltip.regenmaxarms.attachment.scope_8x': 'Zoom 8x · solo francotirador',
    'tooltip.regenmaxarms.attachment.suppressor': 'Sin fogonazo ni trazadora, sonido corto · -10% retroceso · -4% daño',
    'tooltip.regenmaxarms.attachment.compensator': '-28% retroceso vertical · -20% horizontal',
    'tooltip.regenmaxarms.attachment.vertical_grip': '-22% retroceso vertical · -12% dispersión desde la cadera',
    'tooltip.regenmaxarms.attachment.angled_grip': 'Apunta un 30% más rápido · -30% retroceso horizontal',
    'tooltip.regenmaxarms.attachment.extended_mag': '+50% capacidad · recarga un 12% más lenta',
    'tooltip.regenmaxarms.frag_grenade': 'Explota a los 3 s. Rebota en las paredes.',
    'tooltip.regenmaxarms.smoke_grenade': 'Crea una nube de humo durante 20 s.',
    'tooltip.regenmaxarms.flashbang': 'Ciega a quien la mire de frente.',
    'tooltip.regenmaxarms.grenade_hint': 'Clic der. lanzar · agachado: lanzamiento rodado',
    'message.regenmaxarms.incompatible': 'Ese aditamento no es compatible con esta arma',
    'message.regenmaxarms.no_ammo': 'Sin munición: %s',
    'message.regenmaxarms.fire_mode': 'Modo de disparo: %s',
    'hud.regenmaxarms.reloading': 'Recargando…',
    'hud.regenmaxarms.press_reload': 'Pulsa %s para recargar',
    'death.attack.regenmaxarms.bullet': '%1$s fue abatido a tiros',
    'death.attack.regenmaxarms.bullet.player': '%1$s fue abatido por %2$s',
    'death.attack.regenmaxarms.bullet.item': '%1$s fue abatido por %2$s con %3$s',
    'subtitles.regenmaxarms.gun_shot': 'Disparo',
    'subtitles.regenmaxarms.gun_suppressed': 'Disparo silenciado',
    'subtitles.regenmaxarms.gun_dry': 'Arma sin balas',
    'subtitles.regenmaxarms.gun_reload': 'Recarga',
    'subtitles.regenmaxarms.gun_bolt': 'Cerrojo',
    'subtitles.regenmaxarms.gun_pump': 'Escopeta bombeada',
    'subtitles.regenmaxarms.gun_fire_mode': 'Selector de tiro',
    'subtitles.regenmaxarms.gun_attach': 'Aditamento instalado',
    'subtitles.regenmaxarms.gun_impact': 'Impacto de bala',
    'subtitles.regenmaxarms.gun_whiz': 'Bala pasa cerca',
    'subtitles.regenmaxarms.gun_hit': 'Impacto',
    'subtitles.regenmaxarms.gun_headshot': 'Tiro a la cabeza',
    'subtitles.regenmaxarms.grenade_pin': 'Anilla de granada',
    'subtitles.regenmaxarms.grenade_bounce': 'Granada rebota',
    'subtitles.regenmaxarms.grenade_flash': 'Granada cegadora',
    'subtitles.regenmaxarms.grenade_smoke': 'Granada de humo',
    'subtitles.regenmaxarms.grenade_frag': 'Explosión de granada',
    'subtitles.regenmaxarms.player_slide': 'Jugador se desliza',
}
EN = dict(ES)
EN.update({
    'item.regenmaxarms.p9': 'P9 Pistol', 'item.regenmaxarms.vx9': 'VX-9 SMG', 'item.regenmaxarms.xr4': 'XR-4 Assault Rifle',
    'item.regenmaxarms.k47': 'K-47 Assault Rifle', 'item.regenmaxarms.lm556': 'LM-556 Machine Gun', 'item.regenmaxarms.sr338': 'SR-338 Sniper Rifle',
    'item.regenmaxarms.s12': 'S-12 Shotgun', 'item.regenmaxarms.ammo_9mm': '9mm Ammo', 'item.regenmaxarms.ammo_556': '5.56mm Ammo',
    'item.regenmaxarms.ammo_762': '7.62mm Ammo', 'item.regenmaxarms.ammo_338': '.338 Ammo', 'item.regenmaxarms.ammo_12g': '12 Gauge Shells',
    'item.regenmaxarms.red_dot': 'Red Dot Sight', 'item.regenmaxarms.holo_sight': 'Holographic Sight', 'item.regenmaxarms.acog_4x': '4x Scope',
    'item.regenmaxarms.scope_8x': '8x Sniper Scope', 'item.regenmaxarms.suppressor': 'Suppressor', 'item.regenmaxarms.compensator': 'Compensator',
    'item.regenmaxarms.vertical_grip': 'Vertical Grip', 'item.regenmaxarms.angled_grip': 'Angled Grip', 'item.regenmaxarms.extended_mag': 'Extended Magazine',
    'item.regenmaxarms.frag_grenade': 'Frag Grenade', 'item.regenmaxarms.smoke_grenade': 'Smoke Grenade', 'item.regenmaxarms.flashbang': 'Flashbang',
    'item.regenmaxarms.gun_parts': 'Gun Parts', 'entity.regenmaxarms.grenade': 'Grenade',
    'key.regenmaxarms.reload': 'Reload', 'key.regenmaxarms.fire_mode': 'Switch fire mode',
    'firemode.regenmaxarms.semi': 'Semi-auto', 'firemode.regenmaxarms.burst': 'Burst', 'firemode.regenmaxarms.auto': 'Full auto',
    'tooltip.regenmaxarms.category.pistol': 'Pistol', 'tooltip.regenmaxarms.category.smg': 'SMG', 'tooltip.regenmaxarms.category.rifle': 'Assault rifle',
    'tooltip.regenmaxarms.category.lmg': 'Light machine gun', 'tooltip.regenmaxarms.category.sniper': 'Sniper rifle', 'tooltip.regenmaxarms.category.shotgun': 'Shotgun',
    'tooltip.regenmaxarms.ammo': 'Ammo: %s / %s (%s)', 'tooltip.regenmaxarms.fire_mode': 'Mode: %s',
    'tooltip.regenmaxarms.stats': 'Damage %s · %s RPM · Range %s', 'tooltip.regenmaxarms.attachments': 'Attachments:',
    'tooltip.regenmaxarms.gun_hint': 'LMB fire · RMB aim · R reload · B fire mode',
    'tooltip.regenmaxarms.attach_hint': 'Drop it onto a gun in your inventory to install',
    'tooltip.regenmaxarms.slot.scope': 'Slot: optic', 'tooltip.regenmaxarms.slot.muzzle': 'Slot: muzzle',
    'tooltip.regenmaxarms.slot.grip': 'Slot: grip', 'tooltip.regenmaxarms.slot.magazine': 'Slot: magazine',
    'tooltip.regenmaxarms.frag_grenade': 'Explodes after 3 s. Bounces off walls.',
    'tooltip.regenmaxarms.smoke_grenade': 'Creates a smoke cloud for 20 s.',
    'tooltip.regenmaxarms.flashbang': 'Blinds anyone looking at it.',
    'tooltip.regenmaxarms.grenade_hint': 'RMB throw · sneak: underhand roll',
    'message.regenmaxarms.incompatible': 'That attachment does not fit this gun', 'message.regenmaxarms.no_ammo': 'No ammo: %s',
    'message.regenmaxarms.fire_mode': 'Fire mode: %s', 'hud.regenmaxarms.reloading': 'Reloading…', 'hud.regenmaxarms.press_reload': 'Press %s to reload',
    'death.attack.regenmaxarms.bullet': '%1$s was shot', 'death.attack.regenmaxarms.bullet.player': '%1$s was shot by %2$s',
    'death.attack.regenmaxarms.bullet.item': '%1$s was shot by %2$s using %3$s',
})
for t_, v in [('red_dot', '1.2x zoom, clean sight picture'), ('holo_sight', '1.35x zoom, circle reticle'), ('acog_4x', '4x zoom · slightly slower ADS'),
              ('scope_8x', '8x zoom · sniper only'), ('suppressor', 'No flash or tracer, quiet · -10% recoil · -4% damage'),
              ('compensator', '-28% vertical recoil · -20% horizontal'), ('vertical_grip', '-22% vertical recoil · -12% hip spread'),
              ('angled_grip', '30% faster ADS · -30% horizontal recoil'), ('extended_mag', '+50% capacity · 12% slower reload')]:
    EN[f'tooltip.regenmaxarms.attachment.{t_}'] = v
for k in [k for k in EN if k.startswith('subtitles.')]:
    pass
EN.update({'subtitles.regenmaxarms.gun_shot': 'Gunshot', 'subtitles.regenmaxarms.gun_suppressed': 'Suppressed shot', 'subtitles.regenmaxarms.gun_dry': 'Gun clicks empty',
           'subtitles.regenmaxarms.gun_reload': 'Reloading', 'subtitles.regenmaxarms.gun_bolt': 'Bolt cycles', 'subtitles.regenmaxarms.gun_pump': 'Shotgun pumps',
           'subtitles.regenmaxarms.gun_fire_mode': 'Fire selector clicks', 'subtitles.regenmaxarms.gun_attach': 'Attachment installed',
           'subtitles.regenmaxarms.gun_impact': 'Bullet impact', 'subtitles.regenmaxarms.gun_whiz': 'Bullet whizzes', 'subtitles.regenmaxarms.gun_hit': 'Hit',
           'subtitles.regenmaxarms.gun_headshot': 'Headshot', 'subtitles.regenmaxarms.grenade_pin': 'Grenade pin pulled', 'subtitles.regenmaxarms.grenade_bounce': 'Grenade bounces',
           'subtitles.regenmaxarms.grenade_flash': 'Flashbang bangs', 'subtitles.regenmaxarms.grenade_smoke': 'Smoke hisses', 'subtitles.regenmaxarms.grenade_frag': 'Grenade explodes',
           'subtitles.regenmaxarms.player_slide': 'Player slides'})
w(os.path.join(A, 'lang/en_us.json'), EN)
for loc in ('es_es', 'es_mx', 'es_ar', 'es_cl', 'es_ec', 'es_uy', 'es_ve'):
    w(os.path.join(A, f'lang/{loc}.json'), ES)

# ---------------- recetas
R = os.path.join(DATA, NS, 'recipe')
def shaped(name, pattern, key, result, count=1, cat='equipment'):
    w(os.path.join(R, name + '.json'), {'type': 'minecraft:crafting_shaped', 'category': cat, 'key': key, 'pattern': pattern,
                                        'result': {'id': result, 'count': count}})
def shapeless(name, ingredients, result, count=1, cat='equipment'):
    w(os.path.join(R, name + '.json'), {'type': 'minecraft:crafting_shapeless', 'category': cat, 'ingredients': ingredients,
                                        'result': {'id': result, 'count': count}})
X = lambda n: f'{NS}:{n}'
M = lambda n: f'minecraft:{n}'
P = X('gun_parts')
shaped('gun_parts', ['II', 'IC'], {'I': M('iron_ingot'), 'C': M('copper_ingot')}, P, 2, 'misc')
shaped('p9', ['PPI', ' TI'], {'P': P, 'I': M('iron_ingot'), 'T': M('tripwire_hook')}, X('p9'))
shaped('vx9', ['IPP', 'PT ', 'I  '], {'P': P, 'I': M('iron_ingot'), 'T': M('tripwire_hook')}, X('vx9'))
shaped('xr4', ['PPP', 'ITC', 'I  '], {'P': P, 'I': M('iron_ingot'), 'T': M('tripwire_hook'), 'C': M('copper_ingot')}, X('xr4'))
shaped('k47', ['PPP', 'WTI', 'W  '], {'P': P, 'I': M('iron_ingot'), 'T': M('tripwire_hook'), 'W': '#minecraft:planks'}, X('k47'))
shaped('lm556', ['PPP', 'ITP', 'BIB'], {'P': P, 'I': M('iron_ingot'), 'T': M('tripwire_hook'), 'B': M('iron_block')}, X('lm556'))
shaped('sr338', ['PPP', 'GTP', 'D  '], {'P': P, 'G': M('spyglass'), 'T': M('tripwire_hook'), 'D': M('diamond')}, X('sr338'))
shaped('s12', ['PPP', 'WT ', 'W  '], {'P': P, 'T': M('tripwire_hook'), 'W': '#minecraft:planks'}, X('s12'))
shapeless('ammo_9mm', [M('copper_ingot'), M('gunpowder'), M('iron_nugget')], X('ammo_9mm'), 16)
shapeless('ammo_556', [M('copper_ingot'), M('gunpowder'), M('gunpowder'), M('iron_nugget')], X('ammo_556'), 16)
shapeless('ammo_762', [M('copper_ingot'), M('gunpowder'), M('gunpowder'), M('iron_ingot')], X('ammo_762'), 16)
shapeless('ammo_338', [M('copper_ingot'), M('copper_ingot'), M('gunpowder'), M('gunpowder'), M('gunpowder'), M('iron_ingot')], X('ammo_338'), 8)
shapeless('ammo_12g', [M('paper'), M('gunpowder'), M('iron_nugget'), M('iron_nugget'), M('red_dye')], X('ammo_12g'), 8)
shaped('red_dot', ['IGI', ' R '], {'I': M('iron_ingot'), 'G': M('glass_pane'), 'R': M('redstone')}, X('red_dot'))
shaped('holo_sight', ['IGI', 'IRI'], {'I': M('iron_ingot'), 'G': M('glass_pane'), 'R': M('redstone')}, X('holo_sight'))
shaped('acog_4x', ['ISI', 'IRI'], {'I': M('iron_ingot'), 'S': M('spyglass'), 'R': M('redstone')}, X('acog_4x'))
shaped('scope_8x', ['SIS', 'IDI'], {'I': M('iron_ingot'), 'S': M('spyglass'), 'D': M('diamond')}, X('scope_8x'))
shaped('suppressor', ['I  ', ' W ', '  I'], {'I': M('iron_ingot'), 'W': '#minecraft:wool'}, X('suppressor'))
shaped('compensator', ['I I', ' P '], {'I': M('iron_ingot'), 'P': P}, X('compensator'))
shaped('vertical_grip', ['P', 'I', 'I'], {'I': M('iron_ingot'), 'P': P}, X('vertical_grip'))
shaped('angled_grip', ['P ', 'II'], {'I': M('iron_ingot'), 'P': P}, X('angled_grip'))
shaped('extended_mag', ['I I', 'IPI', 'I I'], {'I': M('iron_ingot'), 'P': P}, X('extended_mag'))
shapeless('frag_grenade', [M('iron_ingot'), M('gunpowder'), M('gunpowder'), M('iron_nugget')], X('frag_grenade'), 2)
shapeless('smoke_grenade', [M('iron_nugget'), M('gunpowder'), M('charcoal'), M('paper')], X('smoke_grenade'), 2)
shapeless('flashbang', [M('iron_nugget'), M('gunpowder'), M('glowstone_dust'), M('gold_nugget')], X('flashbang'), 2)

# ---------------- tipo de daño y etiquetas
w(os.path.join(DATA, NS, 'damage_type/bullet.json'), {'exhaustion': 0.1, 'message_id': 'regenmaxarms.bullet', 'scaling': 'never'})
for tag in ('is_projectile', 'no_knockback'):
    w(os.path.join(DATA, 'minecraft/tags/damage_type', tag + '.json'), {'replace': False, 'values': [f'{NS}:bullet']})

# ---------------- texturas de mira telescópica (256x256, transparente en el centro)
def scope_tex(path, kind):
    S = 512
    img = Image.new('RGBA', (S, S), (0, 0, 0, 255))
    yy, xx = np.mgrid[0:S, 0:S]
    r = np.sqrt((xx - S / 2 + 0.5) ** 2 + (yy - S / 2 + 0.5) ** 2) / (S / 2)
    a = np.clip((r - 0.94) / 0.05, 0, 1)          # borde suave
    vign = np.clip((r - 0.6) / 0.34, 0, 1) ** 2 * 0.55
    alpha = np.maximum(a, vign)
    arr = np.zeros((S, S, 4), np.uint8)
    arr[..., 3] = (alpha * 255).astype(np.uint8)
    img = Image.fromarray(arr, 'RGBA')
    d = ImageDraw.Draw(img)
    c = S // 2
    black = (0, 0, 0, 255)
    if kind == '8x':
        d.line([(int(S * 0.04), c), (c - 8, c)], fill=black, width=2)
        d.line([(c + 8, c), (int(S * 0.96), c)], fill=black, width=2)
        d.line([(c, int(S * 0.04)), (c, c - 8)], fill=black, width=2)
        d.line([(c, c + 8), (c, int(S * 0.96))], fill=black, width=2)
        for side in (-1, 1):  # trazos gruesos exteriores
            a0, a1 = sorted((c + side * int(S * 0.3), c + side * int(S * 0.48)))
            d.rectangle([a0, c - 3, a1, c + 3], fill=black)
            d.rectangle([c - 3, a0, c + 3, a1], fill=black)
        for i in range(1, 6):  # marcas mil-dot
            for side in (-1, 1):
                d.ellipse([c + side * i * 18 - 2, c - 2, c + side * i * 18 + 2, c + 2], fill=black)
                d.ellipse([c - 2, c + side * i * 18 - 2, c + 2, c + side * i * 18 + 2], fill=black)
        d.ellipse([c - 2, c - 2, c + 2, c + 2], fill=(230, 30, 30, 255))
    else:
        # retícula tipo ACOG: chevron rojo + caída de bala
        red = (230, 40, 30, 255)
        d.polygon([(c, c - 1), (c - 14, c + 16), (c - 10, c + 16), (c, c + 5), (c + 10, c + 16), (c + 14, c + 16)], fill=red)
        d.line([(c, c + 18), (c, c + 120)], fill=black, width=2)
        for i, wdt in enumerate((14, 11, 9, 7)):
            y = c + 34 + i * 22
            d.line([(c - wdt, y), (c + wdt, y)], fill=black, width=2)
        d.line([(int(S * 0.05), c), (c - 60, c)], fill=black, width=3)
        d.line([(c + 60, c), (int(S * 0.95), c)], fill=black, width=3)
    img.save(path)

os.makedirs(os.path.join(A, 'textures/gui'), exist_ok=True)
scope_tex(os.path.join(A, 'textures/gui/scope_4x.png'), '4x')
scope_tex(os.path.join(A, 'textures/gui/scope_8x.png'), '8x')
print('ok')
