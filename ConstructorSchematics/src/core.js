// ===== Núcleo: NBT, schematics, constructor, colores =====
const MC = (() => {
// ---------- NBT ----------
const td = new TextDecoder(), te = new TextEncoder();
function readNBT(buf) {
  const dv = new DataView(buf.buffer, buf.byteOffset, buf.byteLength);
  let p = 0;
  const str = () => { const n = dv.getUint16(p); p += 2; const s = td.decode(buf.subarray(p, p + n)); p += n; return s; };
  function pay(t) {
    switch (t) {
      case 1: { const v = dv.getInt8(p); p += 1; return v; }
      case 2: { const v = dv.getInt16(p); p += 2; return v; }
      case 3: { const v = dv.getInt32(p); p += 4; return v; }
      case 4: { const v = dv.getBigInt64(p); p += 8; return v; }
      case 5: { const v = dv.getFloat32(p); p += 4; return v; }
      case 6: { const v = dv.getFloat64(p); p += 8; return v; }
      case 7: { const n = dv.getInt32(p); p += 4; const v = new Int8Array(buf.slice(p, p + n).buffer); p += n; return v; }
      case 8: return str();
      case 9: { const et = dv.getUint8(p); p += 1; const n = dv.getInt32(p); p += 4; const items = []; for (let i = 0; i < n; i++) items.push(pay(et)); return { et, items }; }
      case 10: { const o = {}; for (;;) { const tt = dv.getUint8(p); p += 1; if (!tt) break; const k = str(); o[k] = { t: tt, v: pay(tt) }; } return o; }
      case 11: { const n = dv.getInt32(p); p += 4; const a = new Int32Array(n); for (let i = 0; i < n; i++) { a[i] = dv.getInt32(p); p += 4; } return a; }
      case 12: { const n = dv.getInt32(p); p += 4; const a = new BigInt64Array(n); for (let i = 0; i < n; i++) { a[i] = dv.getBigInt64(p); p += 8; } return a; }
      default: throw new Error('Etiqueta NBT desconocida: ' + t);
    }
  }
  const t = dv.getUint8(p); p += 1;
  if (t !== 10) throw new Error('El archivo no empieza con un compuesto NBT');
  const name = str();
  return { name, t, v: pay(t) };
}
class W {
  constructor() { this.b = new Uint8Array(1 << 16); this.dv = new DataView(this.b.buffer); this.n = 0; }
  need(k) { if (this.n + k <= this.b.length) return; let m = this.b.length * 2; while (m < this.n + k) m *= 2; const nb = new Uint8Array(m); nb.set(this.b); this.b = nb; this.dv = new DataView(nb.buffer); }
  u8(v) { this.need(1); this.dv.setUint8(this.n, v); this.n += 1; }
  i8(v) { this.need(1); this.dv.setInt8(this.n, v); this.n += 1; }
  i16(v) { this.need(2); this.dv.setInt16(this.n, v); this.n += 2; }
  u16(v) { this.need(2); this.dv.setUint16(this.n, v); this.n += 2; }
  i32(v) { this.need(4); this.dv.setInt32(this.n, v); this.n += 4; }
  i64(v) { this.need(8); this.dv.setBigInt64(this.n, BigInt(v)); this.n += 8; }
  f32(v) { this.need(4); this.dv.setFloat32(this.n, v); this.n += 4; }
  f64(v) { this.need(8); this.dv.setFloat64(this.n, v); this.n += 8; }
  raw(a) { this.need(a.length); this.b.set(a, this.n); this.n += a.length; }
  str(s) { const e = te.encode(s); this.u16(e.length); this.raw(e); }
  out() { return this.b.slice(0, this.n); }
}
function writeNBT(rootName, comp) {
  const w = new W();
  function pay(t, v) {
    switch (t) {
      case 1: w.i8(v); break; case 2: w.i16(v); break; case 3: w.i32(v); break; case 4: w.i64(v); break;
      case 5: w.f32(v); break; case 6: w.f64(v); break;
      case 7: w.i32(v.length); w.raw(new Uint8Array(v.buffer, v.byteOffset, v.length)); break;
      case 8: w.str(v); break;
      case 9: w.u8(v.items.length ? v.et : (v.et || 0)); w.i32(v.items.length); for (const it of v.items) pay(v.et, it); break;
      case 10: for (const k in v) { const c = v[k]; w.u8(c.t); w.str(k); pay(c.t, c.v); } w.u8(0); break;
      case 11: w.i32(v.length); for (const x of v) w.i32(x); break;
      case 12: w.i32(v.length); for (const x of v) w.i64(x); break;
    }
  }
  w.u8(10); w.str(rootName); pay(10, comp);
  return w.out();
}
const N = {
  byte: v => ({ t: 1, v }), short: v => ({ t: 2, v }), int: v => ({ t: 3, v }), long: v => ({ t: 4, v: BigInt(v) }),
  str: v => ({ t: 8, v }), bytes: v => ({ t: 7, v }), ints: v => ({ t: 11, v: Int32Array.from(v) }),
  comp: v => ({ t: 10, v }), list: (et, items) => ({ t: 9, v: { et, items } }),
};

// ---------- utilidades ----------
const isGz = b => b.length > 2 && b[0] === 0x1f && b[1] === 0x8b;
const gunzip = b => (globalThis.pako ? pako.ungzip(b) : null);
const gzip = b => pako.gzip(b);
function full(name) { name = String(name).trim().toLowerCase(); if (!name) return 'minecraft:air'; return name.includes(':') ? name : 'minecraft:' + name; }
function baseName(id) { const i = id.indexOf('['); return (i < 0 ? id : id.slice(0, i)).replace(/^minecraft:/, ''); }
function states(id) { const m = /\[(.*)\]/.exec(id); const o = {}; if (m) for (const kv of m[1].split(',')) { const [k, v] = kv.split('='); if (k) o[k.trim()] = (v || '').trim(); } return o; }
const AIR = new Set(['air', 'cave_air', 'void_air', 'structure_void']);
const isAir = id => AIR.has(baseName(id));

// ---------- Estructura ----------
// blocks: Uint32Array de índices de paleta, orden x + z*W + y*W*L (igual que Sponge)
class Structure {
  constructor(W, H, L, palette, blocks) {
    this.W = W; this.H = H; this.L = L;
    this.palette = palette || ['minecraft:air'];
    this.blocks = blocks || new Uint32Array(W * H * L);
    this.blockEntities = []; this.dataVersion = null; this.offset = [0, 0, 0]; this.source = 'código';
  }
  idx(x, y, z) { return x + z * this.W + y * this.W * this.L; }
  get(x, y, z) { if (x < 0 || y < 0 || z < 0 || x >= this.W || y >= this.H || z >= this.L) return 'minecraft:air'; return this.palette[this.blocks[this.idx(x, y, z)]]; }
  counts() {
    const c = new Map();
    for (let i = 0; i < this.blocks.length; i++) { const p = this.blocks[i]; c.set(p, (c.get(p) || 0) + 1); }
    const out = [];
    for (const [p, n] of c) { const id = this.palette[p]; if (!isAir(id)) out.push([id, n]); }
    return out.sort((a, b) => b[1] - a[1]);
  }
}

// ---------- varint ----------
function readVarints(bytes, count) {
  const out = new Uint32Array(count); let p = 0;
  for (let i = 0; i < count; i++) {
    let v = 0, s = 0, b;
    do { if (p >= bytes.length) throw new Error('BlockData más corto de lo esperado'); b = bytes[p++] & 0xff; v |= (b & 0x7f) << s; s += 7; } while (b & 0x80);
    out[i] = v >>> 0;
  }
  return out;
}
function writeVarints(arr) {
  const w = []; for (let i = 0; i < arr.length; i++) { let v = arr[i] >>> 0; while (v & ~0x7f) { w.push((v & 0x7f) | 0x80); v >>>= 7; } w.push(v); }
  return Int8Array.from(w, x => (x << 24) >> 24);
}

// ---------- Legacy (MCEdit .schematic, 1.12 y antes) ----------
const COLORS = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black'];
const WOODS = ['oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak'];
const LEG = 'air stone grass_block dirt cobblestone oak_planks oak_sapling bedrock water water lava lava sand gravel gold_ore iron_ore coal_ore oak_log oak_leaves sponge glass lapis_ore lapis_block dispenser sandstone note_block red_bed powered_rail detector_rail sticky_piston cobweb short_grass dead_bush piston piston_head white_wool moving_piston dandelion poppy brown_mushroom red_mushroom gold_block iron_block smooth_stone smooth_stone_slab bricks tnt bookshelf mossy_cobblestone obsidian torch fire spawner oak_stairs chest redstone_wire diamond_ore diamond_block crafting_table wheat farmland furnace furnace oak_sign oak_door ladder rail cobblestone_stairs oak_wall_sign lever stone_pressure_plate iron_door oak_pressure_plate redstone_ore redstone_ore redstone_torch redstone_torch stone_button snow ice snow_block cactus clay sugar_cane jukebox oak_fence carved_pumpkin netherrack soul_sand glowstone nether_portal jack_o_lantern cake repeater repeater white_stained_glass oak_trapdoor infested_stone stone_bricks brown_mushroom_block red_mushroom_block iron_bars glass_pane melon pumpkin_stem melon_stem vine oak_fence_gate brick_stairs stone_brick_stairs mycelium lily_pad nether_bricks nether_brick_fence nether_brick_stairs nether_wart enchanting_table brewing_stand cauldron end_portal end_portal_frame end_stone dragon_egg redstone_lamp redstone_lamp oak_planks oak_slab cocoa sandstone_stairs emerald_ore ender_chest tripwire_hook tripwire emerald_block spruce_stairs birch_stairs jungle_stairs command_block beacon cobblestone_wall flower_pot carrots potatoes oak_button skeleton_skull anvil trapped_chest light_weighted_pressure_plate heavy_weighted_pressure_plate comparator comparator daylight_detector redstone_block nether_quartz_ore hopper quartz_block quartz_stairs activator_rail dropper white_terracotta white_stained_glass_pane acacia_leaves acacia_log acacia_stairs dark_oak_stairs slime_block barrier iron_trapdoor prismarine sea_lantern hay_block white_carpet terracotta coal_block packed_ice sunflower white_banner white_wall_banner daylight_detector red_sandstone red_sandstone_stairs red_sandstone red_sandstone_slab spruce_fence_gate birch_fence_gate jungle_fence_gate dark_oak_fence_gate acacia_fence_gate spruce_fence birch_fence jungle_fence dark_oak_fence acacia_fence spruce_door birch_door jungle_door acacia_door dark_oak_door end_rod chorus_plant chorus_flower purpur_block purpur_pillar purpur_stairs purpur_block purpur_slab end_stone_bricks beetroots dirt_path end_gateway repeating_command_block chain_command_block frosted_ice magma_block nether_wart_block red_nether_bricks bone_block structure_void observer'.split(' ');
for (const c of COLORS) LEG.push(c + '_shulker_box');
for (const c of COLORS) LEG.push((c === 'light_gray' ? 'light_gray' : c) + '_glazed_terracotta');
LEG.push('white_concrete', 'white_concrete_powder', 'air', 'air', 'structure_block');
const STAIR_FACING = ['east', 'west', 'south', 'north'];
function legacyName(id, d) {
  const n = LEG[id] || 'stone';
  const col = c => COLORS[d & 15] + '_' + c;
  switch (id) {
    case 1: return ['stone', 'granite', 'polished_granite', 'diorite', 'polished_diorite', 'andesite', 'polished_andesite'][d] || 'stone';
    case 3: return ['dirt', 'coarse_dirt', 'podzol'][d] || 'dirt';
    case 5: case 125: return (WOODS[d & 7] || 'oak') + '_planks';
    case 6: return (WOODS[d & 7] || 'oak') + '_sapling';
    case 17: return WOODS[d & 3] + '_log';
    case 162: return (WOODS[4 + (d & 1)]) + '_log';
    case 18: return WOODS[d & 3] + '_leaves';
    case 161: return WOODS[4 + (d & 1)] + '_leaves';
    case 12: return d === 1 ? 'red_sand' : 'sand';
    case 24: return ['sandstone', 'chiseled_sandstone', 'cut_sandstone'][d] || 'sandstone';
    case 179: return ['red_sandstone', 'chiseled_red_sandstone', 'cut_red_sandstone'][d] || 'red_sandstone';
    case 31: return d === 2 ? 'fern' : d === 0 ? 'dead_bush' : 'short_grass';
    case 35: return col('wool');
    case 38: return ['poppy', 'blue_orchid', 'allium', 'azure_bluet', 'red_tulip', 'orange_tulip', 'white_tulip', 'pink_tulip', 'oxeye_daisy'][d] || 'poppy';
    case 43: return ['smooth_stone', 'sandstone', 'oak_planks', 'cobblestone', 'bricks', 'stone_bricks', 'nether_bricks', 'quartz_block'][d & 7];
    case 44: return ['smooth_stone_slab', 'sandstone_slab', 'petrified_oak_slab', 'cobblestone_slab', 'brick_slab', 'stone_brick_slab', 'nether_brick_slab', 'quartz_slab'][d & 7] + (d & 8 ? '[type=top]' : '[type=bottom]');
    case 126: return (WOODS[d & 7] || 'oak') + '_slab' + (d & 8 ? '[type=top]' : '[type=bottom]');
    case 182: return 'red_sandstone_slab' + (d & 8 ? '[type=top]' : '[type=bottom]');
    case 205: return 'purpur_slab' + (d & 8 ? '[type=top]' : '[type=bottom]');
    case 95: return col('stained_glass');
    case 160: return col('stained_glass_pane');
    case 159: return col('terracotta');
    case 171: return col('carpet');
    case 251: return col('concrete');
    case 252: return col('concrete_powder');
    case 97: return ['infested_stone', 'infested_cobblestone', 'infested_stone_bricks', 'infested_mossy_stone_bricks', 'infested_cracked_stone_bricks', 'infested_chiseled_stone_bricks'][d] || 'infested_stone';
    case 98: return ['stone_bricks', 'mossy_stone_bricks', 'cracked_stone_bricks', 'chiseled_stone_bricks'][d] || 'stone_bricks';
    case 139: return d === 1 ? 'mossy_cobblestone_wall' : 'cobblestone_wall';
    case 155: return ['quartz_block', 'chiseled_quartz_block', 'quartz_pillar'][d] || 'quartz_block';
    case 168: return ['prismarine', 'prismarine_bricks', 'dark_prismarine'][d] || 'prismarine';
    case 19: return d === 1 ? 'wet_sponge' : 'sponge';
    case 175: return ['sunflower', 'lilac', 'tall_grass', 'large_fern', 'rose_bush', 'peony'][d & 7] || 'sunflower';
    case 53: case 67: case 108: case 109: case 114: case 128: case 134: case 135: case 136: case 156: case 163: case 164: case 180: case 203:
      return n + `[facing=${STAIR_FACING[d & 3]},half=${d & 4 ? 'top' : 'bottom'}]`;
  }
  return n;
}

// ---------- Lectura ----------
function parse(bytes) {
  if (isGz(bytes)) { const u = gunzip(bytes); if (!u) throw new Error('Falta el descompresor gzip'); bytes = u; }
  const root = readNBT(bytes);
  let c = root.v;
  if (c.Schematic && c.Schematic.t === 10) c = c.Schematic.v;
  if (c.Regions) throw new Error('Esto parece un archivo de Litematica (.litematic). Por ahora el visor lee .schem y .schematic.');
  const u16 = k => (c[k] ? c[k].v & 0xffff : 0);
  const W = u16('Width'), H = u16('Height'), L = u16('Length');
  if (!W || !H || !L) throw new Error('No encontré Width/Height/Length en el archivo');
  const vol = W * H * L;
  let s;
  if (c.Blocks && c.Blocks.t === 10) {
    const b = c.Blocks.v; s = fromPalette(W, H, L, b.Palette.v, b.Data.v);
    s.format = 'Sponge v3';
    if (b.BlockEntities) s.blockEntities = b.BlockEntities.v.items.map(e => v3toV2Entity(e));
  } else if (c.Palette && c.BlockData) {
    s = fromPalette(W, H, L, c.Palette.v, c.BlockData.v);
    s.format = 'Sponge v' + (c.Version ? c.Version.v : 2);
    const be = c.BlockEntities || c.TileEntities; if (be) s.blockEntities = be.v.items;
  } else if (c.Blocks && c.Blocks.t === 7) {
    const ids = c.Blocks.v, data = c.Data ? c.Data.v : new Int8Array(vol), add = c.AddBlocks ? c.AddBlocks.v : null;
    const pal = [], map = new Map(), blocks = new Uint32Array(vol);
    for (let i = 0; i < vol; i++) {
      let id = ids[i] & 0xff;
      if (add) { const a = add[i >> 1] & 0xff; id |= ((i & 1) ? (a & 0x0f) : (a >> 4)) << 8; }
      const d = data[i] & 0x0f, key = id * 16 + d;
      let p = map.get(key);
      if (p === undefined) { p = pal.length; pal.push(full(legacyName(id, d))); map.set(key, p); }
      blocks[i] = p;
    }
    s = new Structure(W, H, L, pal, blocks);
    s.format = 'MCEdit (.schematic, legado)';
  } else throw new Error('Formato no reconocido');
  if (c.DataVersion) s.dataVersion = c.DataVersion.v;
  // s.offset = vector desde el origen de pegado hasta la esquina mínima (convención de WorldEdit)
  const md = c.Metadata ? c.Metadata.v : c;
  if (md.WEOffsetX) s.offset = [md.WEOffsetX.v, md.WEOffsetY.v, md.WEOffsetZ.v];
  else if (s.format === 'Sponge v3' && c.Offset && c.Offset.t === 11) s.offset = Array.from(c.Offset.v);
  else s.offset = [0, 0, 0];
  return s;
}
function fromPalette(W, H, L, palComp, data) {
  const pal = []; for (const k in palComp) pal[palComp[k].v] = k;
  for (let i = 0; i < pal.length; i++) if (pal[i] === undefined) pal[i] = 'minecraft:air';
  const blocks = readVarints(data, W * H * L);
  return new Structure(W, H, L, pal, blocks);
}
function v3toV2Entity(e) {
  const o = {}; for (const k in e) if (k !== 'Data') o[k] = e[k];
  if (e.Data && e.Data.t === 10) for (const k in e.Data.v) if (!(k in o)) o[k] = e.Data.v[k];
  return o;
}
function v2toV3Entity(e) {
  const o = {}, d = {};
  for (const k in e) { if (k === 'Pos' || k === 'Id') o[k] = e[k]; else d[k] = e[k]; }
  if (!o.Id && d.id) o.Id = d.id;
  delete d.id; o.Data = N.comp(d); return o;
}

// ---------- Escritura (Sponge v2 / v3) ----------
function compact(s) {
  // quita entradas de paleta sin uso y fuerza air en índice 0
  const used = new Uint8Array(s.palette.length); for (let i = 0; i < s.blocks.length; i++) used[s.blocks[i]] = 1;
  const remap = new Int32Array(s.palette.length).fill(-1), pal = ['minecraft:air'], seen = new Map([['minecraft:air', 0]]);
  for (let p = 0; p < s.palette.length; p++) {
    if (!used[p]) continue; let id = s.palette[p]; if (isAir(id) && baseName(id) === 'air') id = 'minecraft:air';
    let q = seen.get(id); if (q === undefined) { q = pal.length; pal.push(id); seen.set(id, q); } remap[p] = q;
  }
  const blocks = new Uint32Array(s.blocks.length); for (let i = 0; i < blocks.length; i++) blocks[i] = remap[s.blocks[i]];
  return { pal, blocks };
}
function exportSchem(s, { version = 2, dataVersion = 3955, offset } = {}) {
  const { pal, blocks } = compact(s);
  const palC = {}; pal.forEach((id, i) => (palC[id] = N.int(i)));
  const data = N.bytes(writeVarints(blocks));
  const off = N.ints(offset || s.offset || [0, 0, 0]);  // v2: Offset = min (aquí relativo) + WEOffset; v3: Offset = min - origen
  let root;
  const o = offset || s.offset || [0, 0, 0];
  const meta = N.comp({ Name: N.str(s.name || 'construccion'), Author: N.str('Constructor schematics'), Date: N.long(Date.now()),
    WEOffsetX: N.int(o[0]), WEOffsetY: N.int(o[1]), WEOffsetZ: N.int(o[2]) });
  if (version === 3) {
    const be = s.blockEntities.map(e => v2toV3Entity(e));
    const inner = {
      Version: N.int(3), DataVersion: N.int(dataVersion), Metadata: meta,
      Width: N.short(s.W), Height: N.short(s.H), Length: N.short(s.L), Offset: off,
      Blocks: N.comp({ Palette: N.comp(palC), Data: data, BlockEntities: N.list(10, be) }),
    };
    root = writeNBT('', { Schematic: N.comp(inner) });
  } else {
    root = writeNBT('Schematic', {
      Version: N.int(2), DataVersion: N.int(dataVersion), Metadata: meta,
      Width: N.short(s.W), Height: N.short(s.H), Length: N.short(s.L), Offset: off,
      PaletteMax: N.int(pal.length), Palette: N.comp(palC), BlockData: data,
      BlockEntities: N.list(10, s.blockEntities),
    });
  }
  return gzip(root);
}

// ---------- ZIP (sin compresión) para poder descargar el .schem ----------
const CRC = (() => { const t = new Uint32Array(256); for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; } return t; })();
function crc32(a) { let c = 0xffffffff; for (let i = 0; i < a.length; i++) c = CRC[(c ^ a[i]) & 0xff] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; }
function zip(files) {
  const parts = [], cen = []; let off = 0;
  for (const f of files) {
    const name = te.encode(f.name), d = f.data, crc = crc32(d);
    const h = new DataView(new ArrayBuffer(30));
    h.setUint32(0, 0x04034b50, true); h.setUint16(4, 20, true); h.setUint16(8, 0, true);
    h.setUint32(14, crc, true); h.setUint32(18, d.length, true); h.setUint32(22, d.length, true); h.setUint16(26, name.length, true);
    parts.push(new Uint8Array(h.buffer), name, d);
    const c = new DataView(new ArrayBuffer(46));
    c.setUint32(0, 0x02014b50, true); c.setUint16(4, 20, true); c.setUint16(6, 20, true);
    c.setUint32(16, crc, true); c.setUint32(20, d.length, true); c.setUint32(24, d.length, true); c.setUint16(28, name.length, true); c.setUint32(42, off, true);
    cen.push(new Uint8Array(c.buffer), name);
    off += 30 + name.length + d.length;
  }
  const cenSize = cen.reduce((a, b) => a + b.length, 0);
  const e = new DataView(new ArrayBuffer(22));
  e.setUint32(0, 0x06054b50, true); e.setUint16(8, files.length, true); e.setUint16(10, files.length, true); e.setUint32(12, cenSize, true); e.setUint32(16, off, true);
  const all = [...parts, ...cen, new Uint8Array(e.buffer)], out = new Uint8Array(all.reduce((a, b) => a + b.length, 0));
  let p = 0; for (const a of all) { out.set(a, p); p += a.length; }
  return out;
}

// ---------- Constructor por código ----------
function rng(seed) { let a = seed >>> 0 || 1; return () => { a |= 0; a = (a + 0x6d2b79f5) | 0; let t = Math.imul(a ^ (a >>> 15), 1 | a); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; }; }
function makeBuilder(seed = 1) {
  const m = new Map(); let R = rng(seed);
  const K = (x, y, z) => ((x + 1024) * 2048 + (y + 1024)) * 2048 + (z + 1024);
  const hashN = (x, z, s) => { let h = Math.imul(x | 0, 374761393) + Math.imul(z | 0, 668265263) + Math.imul(s | 0, 982451653); h = Math.imul(h ^ (h >>> 13), 1274126177); return ((h ^ (h >>> 16)) >>> 0) / 4294967296; };
  function noise(x, z, scale = 8, s = 0) {
    x /= scale; z /= scale; const xi = Math.floor(x), zi = Math.floor(z), xf = x - xi, zf = z - zi;
    const f = t => t * t * (3 - 2 * t), u = f(xf), v = f(zf);
    const a = hashN(xi, zi, s), b = hashN(xi + 1, zi, s), c = hashN(xi, zi + 1, s), d = hashN(xi + 1, zi + 1, s);
    return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
  }
  function resolve(b, x, y, z) {
    if (typeof b === 'function') return resolve(b(x, y, z), x, y, z);
    if (Array.isArray(b)) return resolve(b[Math.floor(R() * b.length)], x, y, z);
    return b == null ? null : full(b);
  }
  function set(x, y, z, b) {
    x = Math.round(x); y = Math.round(y); z = Math.round(z);
    if (x < -1024 || x > 1023 || y < -1024 || y > 1023 || z < -1024 || z > 1023) throw new Error(`Coordenada fuera de rango (${x},${y},${z}); usa -1024..1023`);
    const id = resolve(b, x, y, z); if (id == null) return;
    if (baseName(id) === 'air') m.delete(K(x, y, z)); else m.set(K(x, y, z), id);
  }
  const rangeO = (a, b) => [Math.min(a, b), Math.max(a, b)];
  function fill(x1, y1, z1, x2, y2, z2, b) {
    const [ax, bx] = rangeO(x1, x2), [ay, by] = rangeO(y1, y2), [az, bz] = rangeO(z1, z2);
    for (let y = ay; y <= by; y++) for (let z = az; z <= bz; z++) for (let x = ax; x <= bx; x++) set(x, y, z, b);
  }
  function walls(x1, y1, z1, x2, y2, z2, b) {
    const [ax, bx] = rangeO(x1, x2), [ay, by] = rangeO(y1, y2), [az, bz] = rangeO(z1, z2);
    for (let y = ay; y <= by; y++) for (let z = az; z <= bz; z++) for (let x = ax; x <= bx; x++) if (x === ax || x === bx || z === az || z === bz) set(x, y, z, b);
  }
  function hollow(x1, y1, z1, x2, y2, z2, b) {
    const [ax, bx] = rangeO(x1, x2), [ay, by] = rangeO(y1, y2), [az, bz] = rangeO(z1, z2);
    for (let y = ay; y <= by; y++) for (let z = az; z <= bz; z++) for (let x = ax; x <= bx; x++) if (x === ax || x === bx || z === az || z === bz || y === ay || y === by) set(x, y, z, b); else set(x, y, z, 'air');
  }
  function sphere(cx, cy, cz, r, b, o = {}) {
    const ry = o.ry || r, R2 = r + 0.5;
    for (let y = -Math.ceil(ry); y <= Math.ceil(ry); y++) for (let z = -Math.ceil(r); z <= Math.ceil(r); z++) for (let x = -Math.ceil(r); x <= Math.ceil(r); x++) {
      const d = Math.sqrt((x / R2) ** 2 + (y / (ry + 0.5)) ** 2 + (z / R2) ** 2);
      if (d > 1) continue; if (o.hollow && d < 1 - 1.5 / R2) continue; if (o.half && y < 0) continue;
      set(cx + x, cy + y, cz + z, b);
    }
  }
  function cylinder(cx, cy, cz, r, h, b, o = {}) {
    for (let y = 0; y < h; y++) for (let z = -Math.ceil(r); z <= Math.ceil(r); z++) for (let x = -Math.ceil(r); x <= Math.ceil(r); x++) {
      const d = Math.sqrt(x * x + z * z); if (d > r + 0.4) continue; if (o.hollow && d < r - 0.6) continue;
      set(cx + x, cy + y, cz + z, b);
    }
  }
  function line(x1, y1, z1, x2, y2, z2, b) {
    const n = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1), Math.abs(z2 - z1), 1);
    for (let i = 0; i <= n; i++) set(x1 + (x2 - x1) * i / n, y1 + (y2 - y1) * i / n, z1 + (z2 - z1) * i / n, b);
  }
  function get(x, y, z) { return m.get(K(Math.round(x), Math.round(y), Math.round(z))) || 'minecraft:air'; }
  function replace(from, to) { const f = full(from); for (const [k, id] of m) if (id === f || baseName(id) === baseName(f) && !from.includes('[')) { const z = k % 2048 - 1024, y = Math.floor(k / 2048) % 2048 - 1024, x = Math.floor(k / 2048 / 2048) - 1024; set(x, y, z, to); } }
  function mix(list) { // [['stone',5],['andesite',3]] o {stone:5, andesite:3}
    const arr = Array.isArray(list) ? list : Object.entries(list); const tot = arr.reduce((a, e) => a + e[1], 0);
    return () => { let r = R() * tot; for (const [b, w] of arr) { if ((r -= w) <= 0) return b; } return arr[arr.length - 1][0]; };
  }
  function top(x, z) { for (let y = 1023; y >= -1024; y--) if (m.has(K(x, y, z))) return y; return null; }
  function toStructure() {
    if (!m.size) return new Structure(1, 1, 1);
    let mn = [1e9, 1e9, 1e9], mx = [-1e9, -1e9, -1e9]; const pts = [];
    for (const [k, id] of m) { const z = k % 2048 - 1024, y = Math.floor(k / 2048) % 2048 - 1024, x = Math.floor(k / 4194304) - 1024; pts.push([x, y, z, id]); mn = [Math.min(mn[0], x), Math.min(mn[1], y), Math.min(mn[2], z)]; mx = [Math.max(mx[0], x), Math.max(mx[1], y), Math.max(mx[2], z)]; }
    const W = mx[0] - mn[0] + 1, H = mx[1] - mn[1] + 1, L = mx[2] - mn[2] + 1;
    if (W > 4096 || H > 4096 || L > 4096 || W * H * L > 64e6) throw new Error(`Demasiado grande: ${W}×${H}×${L}`);
    const pal = ['minecraft:air'], pm = new Map([['minecraft:air', 0]]), s = new Structure(W, H, L, pal);
    for (const [x, y, z, id] of pts) { let p = pm.get(id); if (p === undefined) { p = pal.length; pal.push(id); pm.set(id, p); } s.blocks[s.idx(x - mn[0], y - mn[1], z - mn[2])] = p; }
    s.offset = mn; s.origin = mn; return s;
  }
  const api = {
    set, setBlock: set, fill, walls, hollow, sphere, cylinder, line, get, replace, mix, noise, top,
    rand: () => R(), randInt: (a, b) => a + Math.floor(R() * (b - a + 1)), pick: a => a[Math.floor(R() * a.length)],
    seed: n => { R = rng(n); }, clear: () => m.clear(), count: () => m.size,
  };
  return { api, toStructure };
}
function runCode(code, seed = 1, log = () => {}) {
  const b = makeBuilder(seed);
  const names = Object.keys(b.api);
  const fn = new Function(...names, 'log', '"use strict";\n' + code);
  fn(...names.map(n => b.api[n]), log);
  return b.toStructure();
}

// ---------- Análisis (métricas del estudio) ----------
function analyze(s) {
  const counts = s.counts(); const total = counts.reduce((a, c) => a + c[1], 0);
  // simetría espejo X y Z sobre bloques no-aire
  let sx = 0, sz = 0;
  for (let y = 0; y < s.H; y++) for (let z = 0; z < s.L; z++) for (let x = 0; x < s.W; x++) {
    const p = s.blocks[s.idx(x, y, z)]; if (isAir(s.palette[p])) continue;
    if (baseName(s.palette[s.blocks[s.idx(s.W - 1 - x, y, z)]]) === baseName(s.palette[p])) sx++;
    if (baseName(s.palette[s.blocks[s.idx(x, y, s.L - 1 - z)]]) === baseName(s.palette[p])) sz++;
  }
  // superficie: bloque más alto de cada columna; variedad por celdas 8x8
  const surf = new Array(s.W * s.L);
  for (let z = 0; z < s.L; z++) for (let x = 0; x < s.W; x++) { for (let y = s.H - 1; y >= 0; y--) { const id = s.palette[s.blocks[s.idx(x, y, z)]]; if (!isAir(id)) { surf[x + z * s.W] = baseName(id); break; } } }
  let cells = 0, varSum = 0;
  for (let cz = 0; cz < s.L; cz += 8) for (let cx = 0; cx < s.W; cx += 8) {
    const set = new Set(); for (let z = cz; z < Math.min(cz + 8, s.L); z++) for (let x = cx; x < Math.min(cx + 8, s.W); x++) if (surf[x + z * s.W]) set.add(surf[x + z * s.W]);
    if (set.size) { cells++; varSum += set.size; }
  }
  const surfCount = new Map(); let sTot = 0; for (const b of surf) if (b) { surfCount.set(b, (surfCount.get(b) || 0) + 1); sTot++; }
  const surfTop = Math.max(0, ...surfCount.values());
  return {
    total, counts, types: counts.length,
    symX: total ? sx / total : 0, symZ: total ? sz / total : 0,
    variety8: cells ? varSum / cells : 0,
    surfaceMix: sTot ? 1 - surfTop / sTot : 0,
    dominant: counts[0] ? [counts[0][0], counts[0][1] / total] : null,
  };
}

return { readNBT, writeNBT, N, parse, exportSchem, zip, crc32, runCode, analyze, Structure, baseName, states, isAir, full, legacyName, COLORS, WOODS };
})();
if (typeof module !== 'undefined') module.exports = MC;
