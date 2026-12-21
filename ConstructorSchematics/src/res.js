// ===== Recursos reales de Minecraft leídos del .jar del usuario (o resource packs) =====
const Res = (() => {
const td = new TextDecoder();
let bs = new Map(), models = new Map(), texFiles = new Map(), ready = false, atlas = null, tile = 16, texUV = new Map(), version = '';
const modelCache = new Map(), bakeCache = new Map();
let lastSubset = null;
const norm = n => { n = String(n).replace(/^minecraft:/, ''); return n; };
function ingest(buf, label) {
  const files = fflate.unzipSync(buf, { filter: f => f.name.startsWith('assets/minecraft/') && (f.name.startsWith('assets/minecraft/blockstates/') || f.name.startsWith('assets/minecraft/models/block/') || (f.name.startsWith('assets/minecraft/textures/block/') && f.name.endsWith('.png')) || f.name.startsWith('assets/minecraft/textures/entity/chest/')) || f.name === 'version.json' || f.name === 'pack.mcmeta' });
  let n = 0; lastSubset = files;
  for (const name in files) {
    const d = files[name];
    if (name === 'version.json') { try { version = JSON.parse(td.decode(d)).name || version; } catch {} continue; }
    if (name === 'pack.mcmeta') continue;
    const rel = name.slice('assets/minecraft/'.length);
    try {
      if (rel.startsWith('blockstates/')) { bs.set(rel.slice(12, -5), JSON.parse(td.decode(d))); n++; }
      else if (rel.startsWith('models/')) { models.set(rel.slice(7, -5), JSON.parse(td.decode(d))); n++; }
      else if (rel.startsWith('textures/')) { texFiles.set(rel.slice(9, -4), d); n++; }
    } catch (e) { /* json raro: se ignora */ }
  }
  return n;
}
async function build(onProgress) {
  // atlas con todas las texturas de bloque (primer cuadro de las animadas)
  const names = [...texFiles.keys()].sort();
  const imgs = [];
  let i = 0;
  for (const n of names) {
    try { const bmp = await createImageBitmap(new Blob([texFiles.get(n)], { type: 'image/png' })); imgs.push([n, bmp]); } catch {}
    if (++i % 100 === 0) onProgress && onProgress(`Texturas ${i}/${names.length}`);
  }
  const ws = {}; for (const [, b] of imgs) ws[b.width] = (ws[b.width] || 0) + 1;
  tile = Math.min(64, +Object.entries(ws).sort((a, b) => b[1] - a[1])[0][0] || 16);
  const count = imgs.length + 1, cols = Math.ceil(Math.sqrt(count));
  const c = document.createElement('canvas'); c.width = c.height = cols * tile;
  const g = c.getContext('2d', { willReadFrequently: true }); g.imageSmoothingEnabled = false;
  texUV.clear();
  const put = (k, idx, draw) => {
    const x = (idx % cols) * tile, y = Math.floor(idx / cols) * tile; draw(x, y);
    const px = g.getImageData(x, y, tile, tile).data; let cut = false, blend = false;
    for (let j = 3; j < px.length; j += 4) { const a = px[j]; if (a === 0) cut = true; else if (a < 250) blend = true; }
    texUV.set(k, { u0: (x + 0.01) / c.width, v0: (y + 0.01) / c.height, s: (tile - 0.02) / c.width, mode: blend ? 2 : cut ? 1 : 0 });
  };
  put('#white', 0, (x, y) => { g.fillStyle = '#fff'; g.fillRect(x, y, tile, tile); });
  imgs.forEach(([n, b], k) => put(n, k + 1, (x, y) => { const s = Math.min(b.width, b.height); g.drawImage(b, 0, 0, s, s, x, y, tile, tile); b.close && b.close(); }));
  atlas = c; modelCache.clear(); bakeCache.clear(); ready = true;
  return { textures: imgs.length, blockstates: bs.size, models: models.size, version };
}
function reset() { bs = new Map(); models = new Map(); texFiles = new Map(); ready = false; version = ''; modelCache.clear(); bakeCache.clear(); }

// ---------- modelos ----------
function getModel(name) {
  name = norm(name); if (!name.includes('/')) name = 'block/' + name;
  if (modelCache.has(name)) return modelCache.get(name);
  const j = models.get(name); let m = null;
  if (j) {
    const p = j.parent ? getModel(j.parent) : null;
    m = { textures: { ...(p ? p.textures : {}), ...(j.textures || {}) }, elements: j.elements || (p ? p.elements : null) || [], ao: j.ambientocclusion ?? (p ? p.ao : true) };
  }
  modelCache.set(name, m); return m;
}
const spr = r => (r && typeof r === 'object' ? r.sprite : r); // 26.x: {sprite, force_translucent}
function resolveTex(t, ref) {
  ref = spr(ref);
  for (let i = 0; i < 12 && typeof ref === 'string' && ref.startsWith('#'); i++) ref = spr(t[ref.slice(1)]);
  if (typeof ref !== 'string') return null;
  if (!ref) return null; ref = norm(ref); return texUV.has(ref) ? ref : null;
}
const DIRS = { down: [0, -1, 0], up: [0, 1, 0], north: [0, 0, -1], south: [0, 0, 1], west: [-1, 0, 0], east: [1, 0, 0] };
const SHADE = { up: 1, down: 0.5, north: 0.8, south: 0.8, west: 0.6, east: 0.6 };
function corners(f, t, d) {
  const [x0, y0, z0] = f, [x1, y1, z1] = t;
  switch (d) {
    case 'north': return [[x1, y1, z0], [x0, y1, z0], [x0, y0, z0], [x1, y0, z0]];
    case 'south': return [[x0, y1, z1], [x1, y1, z1], [x1, y0, z1], [x0, y0, z1]];
    case 'west': return [[x0, y1, z0], [x0, y1, z1], [x0, y0, z1], [x0, y0, z0]];
    case 'east': return [[x1, y1, z1], [x1, y1, z0], [x1, y0, z0], [x1, y0, z1]];
    case 'up': return [[x0, y1, z0], [x1, y1, z0], [x1, y1, z1], [x0, y1, z1]];
    case 'down': return [[x0, y0, z1], [x1, y0, z1], [x1, y0, z0], [x0, y0, z0]];
  }
}
function defUV(f, t, d) {
  const [x0, y0, z0] = f.map(v => v * 16), [x1, y1, z1] = t.map(v => v * 16);
  switch (d) {
    case 'north': return [16 - x1, 16 - y1, 16 - x0, 16 - y0];
    case 'south': return [x0, 16 - y1, x1, 16 - y0];
    case 'west': return [z0, 16 - y1, z1, 16 - y0];
    case 'east': return [16 - z1, 16 - y1, 16 - z0, 16 - y0];
    case 'up': return [x0, z0, x1, z1];
    case 'down': return [x0, 16 - z1, x1, 16 - z0];
  }
}
function rotAxis(p, axis, deg, o) {
  const a = deg * Math.PI / 180, c = Math.cos(a), s = Math.sin(a), x = p[0] - o[0], y = p[1] - o[1], z = p[2] - o[2];
  if (axis === 'y') return [x * c + z * s + o[0], y + o[1], -x * s + z * c + o[2]];
  if (axis === 'x') return [x + o[0], y * c - z * s + o[1], y * s + z * c + o[2]];
  return [x * c - y * s + o[0], x * s + y * c + o[1], z + o[2]];
}
// rotación del blockstate: x primero, luego y (y=90: norte -> este)
function rotModel(p, rx, ry) {
  let [x, y, z] = [p[0] - 0.5, p[1] - 0.5, p[2] - 0.5];
  if (rx) { const a = rx * Math.PI / 180, c = Math.round(Math.cos(a)), s = Math.round(Math.sin(a)); [y, z] = [y * c + z * s, -y * s + z * c]; }
  if (ry) { const a = ry * Math.PI / 180, c = Math.round(Math.cos(a)), s = Math.round(Math.sin(a)); [x, z] = [x * c - z * s, x * s + z * c]; }
  return [x + 0.5, y + 0.5, z + 0.5];
}
function rotDir(d, rx, ry) { const v = rotModel([DIRS[d][0] + 0.5, DIRS[d][1] + 0.5, DIRS[d][2] + 0.5], rx, ry).map(q => Math.round(q - 0.5)); return Object.keys(DIRS).find(k => DIRS[k][0] === v[0] && DIRS[k][1] === v[1] && DIRS[k][2] === v[2]); }

// Convierte (modelo, x, y) en una lista de caras listas para dibujar
function bakeModel(ref) {
  const m = getModel(ref.model); if (!m) return null;
  const rx = ref.x || 0, ry = ref.y || 0, out = [];
  for (const el of m.elements) {
    const f = el.from.map(v => v / 16), t = el.to.map(v => v / 16), r = el.rotation;
    for (const d in el.faces || {}) {
      const fc = el.faces[d], tex = resolveTex(m.textures, fc.texture); if (!tex) continue;
      const tu = texUV.get(tex), uv = fc.uv || defUV(f, t, d);
      const uvc = [[uv[0], uv[1]], [uv[2], uv[1]], [uv[2], uv[3]], [uv[0], uv[3]]];
      const k = ((fc.rotation || 0) / 90) & 3;
      let pos = corners(f, t, d);
      if (r && r.angle) {
        const o = r.origin.map(v => v / 16);
        pos = pos.map(p => rotAxis(p, r.axis, r.angle, o));
        if (r.rescale) { const sc = 1 / Math.cos(Math.abs(r.angle) * Math.PI / 180); pos = pos.map(p => p.map((v, i) => ('xyz'[i] === r.axis ? v : o[i] + (v - o[i]) * sc))); }
      }
      pos = pos.map(p => rotModel(p, rx, ry));
      const uvs = [0, 1, 2, 3].map(i => { const q = uvc[(i - k + 4) & 3]; return [tu.u0 + q[0] / 16 * tu.s, tu.v0 + q[1] / 16 * tu.s]; });
      const dir = rotDir(d, rx, ry), cull = fc.cullface ? rotDir(fc.cullface === 'bottom' ? 'down' : fc.cullface, rx, ry) : null;
      // ¿la cara está pegada al borde del bloque? (para oclusión ambiental)
      const n = DIRS[dir], axis = n[0] ? 0 : n[1] ? 1 : 2, edge = n[axis] > 0 ? 1 : 0;
      const onEdge = !(r && r.angle) && pos.every(p => Math.abs(p[axis] - edge) < 1e-4);
      out.push({ pos, uvs, dir, cull, tint: fc.tintindex != null && fc.tintindex >= 0, mode: tu.mode, shade: el.shade !== false, ao: m.ao !== false && onEdge,
        cover: onEdge && pos.every(p => p.every((v, i) => i === axis || Math.abs(v) < 1e-4 || Math.abs(v - 1) < 1e-4)) });
      out[out.length - 1].full = out[out.length - 1].cover && tu.mode === 0;
    }
  }
  return out;
}

// ---------- blockstates ----------
const DEF = { axis: ['y'], half: ['bottom', 'lower'], type: ['bottom', 'single'], facing: ['north', 'down'], shape: ['straight', 'north_south'], face: ['floor', 'wall'], part: ['foot', 'base'], snowy: ['false'], waterlogged: ['false'], lit: ['false'], open: ['false'], powered: ['false'], hanging: ['false'], attachment: ['floor'], hinge: ['left'], in_wall: ['false'], up: ['true'], north: ['false', 'none'], south: ['false', 'none'], east: ['false', 'none'], west: ['false', 'none'] };
function parseKey(k) { const o = {}; if (k) for (const kv of k.split(',')) { const [a, b] = kv.split('='); o[a] = b; } return o; }
function pickVariant(variants, st) {
  let best = null, bs_ = -1;
  for (const k in variants) {
    const kv = parseKey(k); let score = 0, ok = true;
    for (const p in kv) {
      if (p in st) { if (st[p] === kv[p]) score += 10; else { ok = false; break; } }
      else if (DEF[p] && DEF[p].includes(kv[p])) score += 1;
      else if (/^\d+$/.test(kv[p]) && +kv[p] === 0) score += 1;
    }
    if (ok && score > bs_) { bs_ = score; best = variants[k]; }
  }
  return best;
}
function matchWhen(w, st) {
  if (!w) return true;
  if (w.OR) return w.OR.some(x => matchWhen(x, st));
  if (w.AND) return w.AND.every(x => matchWhen(x, st));
  for (const k in w) { const opts = String(w[k]).split('|'); if (!opts.includes(st[k] ?? '')) return false; }
  return true;
}
const ALIAS = { grass: 'short_grass', short_grass: 'grass', dirt_path: 'grass_path', grass_path: 'dirt_path', chain: 'iron_chain', iron_chain: 'chain' };
// Devuelve { variants: [[caras...], ...] , occ, fluid, missing }
function bake(id) {
  if (bakeCache.has(id)) return bakeCache.get(id);
  let b = MC.baseName(id); const st = MC.states(id);
  let j = bs.get(b); if (!j && ALIAS[b] && bs.get(ALIAS[b])) { b = ALIAS[b]; j = bs.get(b); }
  let res = { variants: [], occ: false, fluid: null, missing: !j, water: st.waterlogged === 'true', b };
  if (b === 'water' || b === 'bubble_column') res.fluid = 'water';
  if (b === 'lava') res.fluid = 'lava';
  if (b === 'seagrass' || b === 'tall_seagrass' || b === 'kelp' || b === 'kelp_plant' || b === 'bubble_column') res.water = true;
  if (j && !res.fluid) {
    let lists = [];
    if (j.variants) { const v = pickVariant(j.variants, st); if (v) lists = [Array.isArray(v) ? v : [v]]; }
    else if (j.multipart) {
      // cada parte puede ser una lista con peso: se toma la primera para que el resultado sea estable
      const parts = j.multipart.filter(p => matchWhen(p.when, st)).map(p => (Array.isArray(p.apply) ? p.apply[0] : p.apply));
      lists = [[{ __multi: parts }]];
    }
    const vs = [];
    for (const opts of lists) for (const ref of opts) {
      if (ref.__multi) { let q = []; for (const r of ref.__multi) q = q.concat(bakeModel(r) || []); vs.push(q); }
      else vs.push(bakeModel(ref) || []);
    }
    res.variants = vs.filter(v => v.length);
    // modelos sin geometría (cofres, camas, carteles…): caja con la textura de partícula
    if (!res.variants.length) {
      const ref = (j.variants ? Object.values(j.variants)[0] : null); const r0 = Array.isArray(ref) ? ref[0] : ref;
      const m = r0 && getModel(r0.model); const tex = m && resolveTex(m.textures, m.textures.particle);
      if (tex) res.variants = [boxes(tex, FALLBACK(b, st))];
      else res.missing = true;
    }
    const v0 = res.variants[0] || [];
    const sides = new Set(v0.filter(q => q.full).map(q => q.dir));
    res.occ = sides.size === 6;
    res.mode = Math.max(0, ...v0.map(q => q.mode));
  }
  res.tint = tintFor(b, st);
  bakeCache.set(id, res); return res;
}
function boxes(tex, list) {
  const tu = texUV.get(tex), out = [];
  for (const bx of list) {
    const f = bx.slice(0, 3), t = bx.slice(3);
    for (const d in DIRS) {
      const uv = defUV(f, t, d), uvc = [[uv[0], uv[1]], [uv[2], uv[1]], [uv[2], uv[3]], [uv[0], uv[3]]];
      out.push({ pos: corners(f, t, d), uvs: uvc.map(q => [tu.u0 + q[0] / 16 * tu.s, tu.v0 + q[1] / 16 * tu.s]), dir: d, cull: null, tint: false, mode: tu.mode, shade: true, ao: false, full: false, cover: false });
    }
  }
  return out;
}
let FALLBACK = () => [[0, 0, 0, 1, 1, 1]];
const GRASS = [0x91 / 255, 0xbd / 255, 0x59 / 255], FOLIAGE = [0x77 / 255, 0xab / 255, 0x2f / 255], hex = h => [(h >> 16 & 255) / 255, (h >> 8 & 255) / 255, (h & 255) / 255];
function tintFor(b, st) {
  if (b === 'birch_leaves') return hex(0x80a755);
  if (b === 'spruce_leaves') return hex(0x619961);
  if (b === 'mangrove_leaves') return hex(0x8db127);
  if (/leaves|vine$/.test(b)) return FOLIAGE;
  if (b === 'lily_pad') return hex(0x208030);
  if (b === 'redstone_wire') { const p = +st.power || 0; return [0.3 + p / 15 * 0.7, p ? 0.03 : 0, 0]; }
  if (/stem/.test(b) && /melon|pumpkin/.test(b)) return hex(0xe0c71c);
  if (b === 'water' || b === 'bubble_column') return hex(0x3f76e4);
  return GRASS;
}
function fluidTex(kind) { const k = kind === 'lava' ? 'block/lava_still' : 'block/water_still'; return texUV.get(k) || texUV.get('#white'); }
return { subsetZip: () => (lastSubset ? fflate.zipSync(lastSubset, { level: 0 }) : null), ingest, build, reset, bake, fluidTex, get ready() { return ready; }, get atlas() { return atlas; }, get version() { return version; }, DIRS, SHADE, setFallback: f => (FALLBACK = f), white: () => texUV.get('#white'), stats: () => ({ blockstates: bs.size, models: models.size, textures: texFiles.size }) };
})();
