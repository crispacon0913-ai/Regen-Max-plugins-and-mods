{
// ================= Colores y formas =================
const $ = s => document.querySelector(s);
const DYE = { white: '#e9ecec', orange: '#f07613', magenta: '#bd44b3', light_blue: '#3aafd9', yellow: '#f8c527', lime: '#70b919', pink: '#ed8dac', gray: '#3e4447', light_gray: '#8e8e86', cyan: '#158991', purple: '#792aac', blue: '#35399d', brown: '#724728', green: '#546d1b', red: '#a12722', black: '#141519' };
const TERRA = { white: '#d1b1a1', orange: '#a15325', magenta: '#95576c', light_blue: '#706c8a', yellow: '#ba8523', lime: '#677535', pink: '#a14e4e', gray: '#392a23', light_gray: '#876b62', cyan: '#575b5b', purple: '#764656', blue: '#4a3b5b', brown: '#4d3323', green: '#4c532a', red: '#8f3d2e', black: '#251610' };
const PLANK = { pale_oak: '#e5d7d2', dark_oak: '#432b14', oak: '#a2834f', spruce: '#725430', birch: '#c0af79', jungle: '#a07351', acacia: '#a85a32', mangrove: '#763631', cherry: '#e2b2ac', bamboo: '#c4b04f', crimson: '#653147', warped: '#2b6963' };
const BARK = { pale_oak: '#8a827d', dark_oak: '#3c2e1a', oak: '#6d5533', spruce: '#3a2611', birch: '#d8d7d2', jungle: '#554619', acacia: '#676157', mangrove: '#54432b', cherry: '#36202a', crimson: '#5c1d1e', warped: '#3a3a4d' };
// [palabra clave, color, textura, banderas] — se evalúa en orden, gana la primera coincidencia
const MAT = [
  ['water', '#3f76e4', 'water', 'tw'], ['lava', '#d96415', 'noise', 'e'], ['bubble_column', '#3f76e4', 'water', 'tw'],
  ['blue_ice', '#74a8fd', 'plain', ''], ['packed_ice', '#8db4fa', 'plain', ''], ['frosted_ice', '#91b7fd', 'glass', 't'], ['ice', '#91b7fd', 'glass', 't'],
  ['tinted_glass', '#2c2730', 'glass', 't'], ['glass', '#c6e7ef', 'glass', 't'],
  ['cherry_leaves', '#e8a5c4', 'leaves', 'l'], ['azalea_leaves', '#5e7a2e', 'leaves', 'l'], ['birch_leaves', '#80a755', 'leaves', 'l'], ['spruce_leaves', '#3d5e3d', 'leaves', 'l'], ['leaves', '#4a7a2a', 'leaves', 'l'],
  ['grass_block', '#5e9d34', 'grass', ''], ['moss_block', '#596e2d', 'noise', ''], ['moss_carpet', '#596e2d', 'noise', ''], ['mycelium', '#6f6265', 'noise', ''], ['podzol', '#5b3f18', 'noise', ''],
  ['dirt_path', '#947a41', 'noise', ''], ['coarse_dirt', '#77553b', 'noise', ''], ['rooted_dirt', '#90674c', 'noise', ''], ['farmland', '#5b3b20', 'noise', ''], ['packed_mud', '#8e6b50', 'noise', ''], ['mud_brick', '#89684f', 'bricks', ''], ['mud', '#3c393d', 'noise', ''], ['dirt', '#866043', 'noise', ''],
  ['cobbled_deepslate', '#4d4d50', 'cobble', ''], ['deepslate_tile', '#363637', 'tiles', ''], ['deepslate_brick', '#46464a', 'stonebrick', ''], ['polished_deepslate', '#48484b', 'plain', ''], ['deepslate', '#50505a', 'noise', ''],
  ['gilded_blackstone', '#3a2a22', 'ore', ''], ['blackstone_brick', '#2f292e', 'stonebrick', ''], ['polished_blackstone', '#35303a', 'plain', ''], ['blackstone', '#2a2328', 'noise', ''],
  ['basalt', '#4a4a4f', 'log', ''], ['tuff_brick', '#62665f', 'stonebrick', ''], ['tuff', '#6c6d66', 'noise', ''], ['calcite', '#dfe0dc', 'noise', ''], ['dripstone', '#866b5c', 'noise', ''],
  ['polished_andesite', '#848685', 'plain', ''], ['andesite', '#888889', 'noise', ''], ['polished_diorite', '#c0c0c1', 'plain', ''], ['diorite', '#bcbcbc', 'noise', ''], ['polished_granite', '#9a6a59', 'plain', ''], ['granite', '#956755', 'noise', ''],
  ['mossy_cobblestone', '#6e775f', 'cobble', ''], ['mossy_stone_brick', '#737a69', 'stonebrick', ''], ['cracked_stone_brick', '#767574', 'stonebrick', ''], ['chiseled_stone_brick', '#777676', 'tiles', ''], ['cobblestone', '#7f7f7f', 'cobble', ''], ['stone_brick', '#7a7979', 'stonebrick', ''], ['smooth_stone', '#9e9e9e', 'plain', ''], ['stone', '#7d7d7d', 'noise', ''],
  ['end_stone_brick', '#dae0a2', 'stonebrick', ''], ['end_stone', '#dbde9e', 'noise', ''], ['purpur', '#a97ea9', 'tiles', ''], ['end_rod', '#f0e8de', 'plain', 'e'],
  ['dark_prismarine', '#335b4b', 'tiles', ''], ['prismarine_brick', '#63ab9e', 'stonebrick', ''], ['prismarine', '#63a296', 'noise', ''], ['sea_lantern', '#acc8be', 'tiles', 'e'],
  ['red_sandstone', '#ba631d', 'sand', ''], ['sandstone', '#d8cb9b', 'sand', ''], ['red_sand', '#be6621', 'noise', ''], ['suspicious_sand', '#dbcfa3', 'noise', ''], ['sand', '#dbcfa3', 'noise', ''], ['gravel', '#837e7d', 'cobble', ''],
  ['red_nether_brick', '#450709', 'bricks', ''], ['nether_brick', '#2c161a', 'bricks', ''], ['nether_wart_block', '#7a0e0e', 'noise', ''], ['warped_wart', '#167e86', 'noise', ''], ['netherrack', '#612626', 'noise', ''], ['soul', '#513e32', 'noise', ''], ['shroomlight', '#f19a4a', 'noise', 'e'], ['nylium', '#7e3a56', 'noise', ''], ['magma', '#8e3f1d', 'noise', 'e'], ['glowstone', '#ac8255', 'noise', 'e'],
  ['quartz', '#ebe5de', 'plain', ''], ['bone_block', '#e3dbc4', 'log', ''], ['crying_obsidian', '#210a3c', 'noise', 'e'], ['obsidian', '#0f0b19', 'noise', ''], ['bedrock', '#555555', 'cobble', ''],
  ['bricks', '#976253', 'bricks', ''], ['brick', '#976253', 'bricks', ''], ['snow', '#f9fefe', 'plain', ''], ['clay', '#a0a6b3', 'plain', ''],
  ['iron_block', '#dcdcdc', 'tiles', ''], ['gold_block', '#f6d03d', 'tiles', ''], ['diamond_block', '#62ede4', 'tiles', ''], ['emerald_block', '#2ad25d', 'tiles', ''], ['lapis_block', '#1e43a0', 'noise', ''], ['netherite', '#423d3f', 'tiles', ''], ['redstone_block', '#af1a05', 'tiles', ''], ['coal_block', '#101010', 'noise', ''], ['amethyst', '#8562c1', 'noise', ''],
  ['oxidized', '#52a385', 'tiles', ''], ['weathered', '#6c996e', 'tiles', ''], ['exposed', '#a17e68', 'tiles', ''], ['copper', '#c06c50', 'tiles', ''], ['_ore', '#7d7d7d', 'ore', ''],
  ['hay', '#a68c0c', 'log', ''], ['jack_o_lantern', '#e3901d', 'plain', 'e'], ['pumpkin', '#c47719', 'log', ''], ['melon', '#6f9218', 'log', ''], ['sponge', '#c3c04a', 'noise', ''], ['slime', '#6fc05b', 'plain', 't'], ['honey', '#fbb93a', 'plain', 't'],
  ['bookshelf', '#6b5533', 'books', ''], ['tnt', '#db441a', 'plain', ''], ['barrel', '#86643b', 'planks', ''], ['crafting', '#8d6a3f', 'planks', ''], ['chest', '#a27a35', 'planks', ''], ['furnace', '#6f6f6f', 'cobble', ''], ['smoker', '#5a5149', 'cobble', ''], ['redstone_lamp', '#b2733f', 'tiles', ''],
  ['lantern', '#e9b558', 'plain', 'e'], ['torch', '#ffd75a', 'plain', 'e'], ['campfire', '#e48a2a', 'plain', 'e'], ['candle', '#e6d1a0', 'plain', 'e'], ['beacon', '#75e1ff', 'glass', 'e'], ['chain', '#3a3f4a', 'plain', ''], ['iron_bars', '#6d6d6d', 'plain', ''], ['anvil', '#444444', 'plain', ''], ['cauldron', '#3c3c3c', 'plain', ''], ['hopper', '#4a4a4a', 'plain', ''], ['flower_pot', '#7c4535', 'plain', ''], ['sculk', '#0d1e24', 'noise', ''], ['scaffolding', '#ac8b50', 'planks', ''],
  ['red_mushroom_block', '#c82e2d', 'noise', ''], ['brown_mushroom_block', '#95714f', 'noise', ''], ['mushroom_stem', '#cbc4b9', 'noise', ''],
  ['bamboo', '#6f9b25', 'plain', ''], ['cactus', '#5a8a2a', 'log', ''], ['sugar_cane', '#7fb04c', 'plain', ''], ['vine', '#4a7a2a', 'leaves', ''], ['lily_pad', '#208030', 'plain', ''], ['kelp', '#4f8a2a', 'plain', ''], ['seagrass', '#3f8a2a', 'plain', ''], ['coral', '#d0506a', 'noise', ''],
  ['dandelion', '#f5d630', 'plain', ''], ['sunflower', '#f5c330', 'plain', ''], ['cornflower', '#4f6fe0', 'plain', ''], ['blue_orchid', '#2aa0e0', 'plain', ''], ['allium', '#b070e0', 'plain', ''], ['lilac', '#c090d0', 'plain', ''], ['azure_bluet', '#e0e8f0', 'plain', ''], ['oxeye', '#eeeeee', 'plain', ''], ['lily_of', '#f5f5f5', 'plain', ''], ['tulip', '#e05040', 'plain', ''], ['poppy', '#d02a20', 'plain', ''], ['rose', '#c02a30', 'plain', ''], ['peony', '#e0a0d0', 'plain', ''], ['wither_rose', '#222222', 'plain', ''],
  ['dead_bush', '#94693a', 'plain', ''], ['fern', '#5e8a3a', 'plain', ''], ['short_grass', '#6a9d3a', 'plain', ''], ['tall_grass', '#6a9d3a', 'plain', ''], ['grass', '#6a9d3a', 'plain', ''], ['sapling', '#4f7a2a', 'plain', ''], ['wheat', '#c0a040', 'plain', ''], ['carrots', '#4f8a2a', 'plain', ''], ['potatoes', '#4f8a2a', 'plain', ''], ['bush', '#4a7a2a', 'leaves', ''],
  ['skull', '#c8c8c8', 'plain', ''], ['head', '#c8c8c8', 'plain', ''], ['rail', '#7a6a50', 'plain', ''], ['redstone', '#d01010', 'plain', ''], ['cobweb', '#e0e0e0', 'plain', 't'], ['barrier', '#ff0000', 'plain', 'h'], ['light', '#ffff00', 'plain', 'h'],
];
const DYED = ['wool', 'carpet', 'concrete', 'terracotta', 'glass', 'bed', 'banner', 'candle', 'shulker', 'powder', 'stained'];
const COLS = Object.keys(DYE).sort((a, b) => b.length - a.length);
const WOOD_K = Object.keys(PLANK).sort((a, b) => b.length - a.length);
function hashColor(s) { let h = 0; for (const c of s) h = Math.imul(h ^ c.charCodeAt(0), 16777619); const v = 90 + (h >>> 0) % 80; return `rgb(${v},${v - 4},${v - 10})`; }
const infoCache = new Map();
function blockInfo(id) {
  let r = infoCache.get(id); if (r) return r;
  const b = MC.baseName(id), st = MC.states(id);
  let color, tex = 'noise', fl = '';
  const col = COLS.find(c => b.startsWith(c + '_')), dyed = col && DYED.some(k => b.includes(k));
  if (dyed) {
    color = b.includes('terracotta') && !b.includes('glazed') ? TERRA[col] : DYE[col];
    tex = b.includes('glass') ? 'glass' : b.includes('wool') || b.includes('carpet') ? 'wool' : b.includes('glazed') ? 'tiles' : b.includes('powder') ? 'noise' : 'plain';
    if (b.includes('glass')) fl = 't';
  } else if (b === 'terracotta') { color = '#985e43'; tex = 'plain'; }
  else {
    const w = WOOD_K.find(k => b.includes(k));
    const woodish = w && /(planks|log|wood|stem|hyphae|stairs|slab|fence|door|sign|button|plate|trapdoor|gate|block)$/.test(b.replace(/\[.*/, '')) && !/leaves|sapling|propagule|roots/.test(b);
    if (woodish && (b.includes('_log') || b.endsWith('_wood') || b.endsWith('_stem') || b.endsWith('hyphae')) && !b.startsWith('stripped')) { color = BARK[w] || PLANK[w]; tex = 'log'; }
    else if (woodish && w !== 'bamboo' || (w === 'bamboo' && b.includes('planks'))) { color = PLANK[w]; tex = b.startsWith('stripped') ? 'log' : 'planks'; }
    else {
      const m = MAT.find(e => b.includes(e[0]));
      if (m) { color = m[1]; tex = m[2]; fl = m[3]; } else color = hashColor(b);
    }
  }
  const shape = shapeOf(b, st);
  const transparent = fl.includes('t'), leaves = fl.includes('l');
  r = { id, b, color, tex, emissive: fl.includes('e'), transparent, water: fl.includes('w'), hidden: fl.includes('h') || MC.isAir(id), shape, occ: shape === FULL && !transparent && !leaves && !fl.includes('h') && !MC.isAir(id) };
  infoCache.set(id, r); return r;
}
const FULL = [[0, 0, 0, 1, 1, 1]];
const PLANT = [[0.15, 0, 0.46, 0.85, 0.8, 0.54], [0.46, 0, 0.15, 0.54, 0.8, 0.85]];
function arms(st, w, y0, y1) {
  const a = [], h = w / 2, lo = 0.5 - h, hi = 0.5 + h, on = v => v && v !== 'false' && v !== 'none';
  if (on(st.north)) a.push([lo, y0, 0, hi, y1, 0.5]); if (on(st.south)) a.push([lo, y0, 0.5, hi, y1, 1]);
  if (on(st.west)) a.push([0, y0, lo, 0.5, y1, hi]); if (on(st.east)) a.push([0.5, y0, lo, 1, y1, hi]);
  return a;
}
function shapeOf(b, st) {
  if (b.endsWith('_slab')) return st.type === 'top' ? [[0, 0.5, 0, 1, 1, 1]] : st.type === 'double' ? FULL : [[0, 0, 0, 1, 0.5, 1]];
  if (b.endsWith('_stairs')) {
    const top = st.half === 'top', base = top ? [0, 0.5, 0, 1, 1, 1] : [0, 0, 0, 1, 0.5, 1], y0 = top ? 0 : 0.5, y1 = top ? 0.5 : 1;
    const f = st.facing || 'north';
    const step = f === 'north' ? [0, y0, 0, 1, y1, 0.5] : f === 'south' ? [0, y0, 0.5, 1, y1, 1] : f === 'west' ? [0, y0, 0, 0.5, y1, 1] : [0.5, y0, 0, 1, y1, 1];
    return [base, step];
  }
  if (b.endsWith('carpet')) return [[0, 0, 0, 1, 0.0625, 1]];
  if (b === 'snow') return [[0, 0, 0, 1, (+st.layers || 1) / 8, 1]];
  if (b.endsWith('pressure_plate')) return [[0.0625, 0, 0.0625, 0.9375, 0.0625, 0.9375]];
  if (b.includes('rail') || b === 'redstone_wire' || b === 'lily_pad' || b === 'tripwire') return [[0, 0, 0, 1, 0.03, 1]];
  if (b.endsWith('trapdoor')) {
    if (st.open === 'true') { const f = st.facing; return [f === 'north' ? [0, 0, 0.8125, 1, 1, 1] : f === 'south' ? [0, 0, 0, 1, 1, 0.1875] : f === 'west' ? [0.8125, 0, 0, 1, 1, 1] : [0, 0, 0, 0.1875, 1, 1]]; }
    return st.half === 'top' ? [[0, 0.8125, 0, 1, 1, 1]] : [[0, 0, 0, 1, 0.1875, 1]];
  }
  if (b.endsWith('_door')) { const f = st.facing || 'north'; return [f === 'north' ? [0, 0, 0.8125, 1, 1, 1] : f === 'south' ? [0, 0, 0, 1, 1, 0.1875] : f === 'west' ? [0.8125, 0, 0, 1, 1, 1] : [0, 0, 0, 0.1875, 1, 1]]; }
  if (b.endsWith('fence_gate')) { const ew = st.facing === 'east' || st.facing === 'west'; return [ew ? [0.4375, 0.3125, 0, 0.5625, 0.9375, 1] : [0, 0.3125, 0.4375, 1, 0.9375, 0.5625]]; }
  if (b.endsWith('fence')) return [[0.375, 0, 0.375, 0.625, 1, 0.625], ...arms(st, 0.125, 0.375, 0.9375)];
  if (b.endsWith('_wall') && !b.includes('sign') && !b.includes('banner') && !b.includes('torch') && !b.includes('head') && !b.includes('skull') && !b.includes('fan')) return [[0.25, 0, 0.25, 0.75, 1, 0.75], ...arms(st, 0.375, 0, 0.875)];
  if (b.endsWith('glass_pane') || b === 'iron_bars') { const a = arms(st, 0.125, 0, 1); return a.length ? [[0.4375, 0, 0.4375, 0.5625, 1, 0.5625], ...a] : [[0, 0, 0.4375, 1, 1, 0.5625]]; }
  if (b === 'chain' || b === 'end_rod' || b === 'lightning_rod') return [[0.4, 0, 0.4, 0.6, 1, 0.6]];
  if (b.includes('torch')) return [[0.4375, 0, 0.4375, 0.5625, 0.625, 0.5625]];
  if (b.includes('lantern') && !b.includes('jack') && !b.includes('sea')) return [[0.3125, 0, 0.3125, 0.6875, 0.5, 0.6875]];
  if (b.includes('candle') && !b.includes('cake')) return [[0.4, 0, 0.4, 0.6, 0.4, 0.6]];
  if (b.includes('button')) return [[0.3125, 0, 0.375, 0.6875, 0.125, 0.625]];
  if (b.endsWith('_sign') || b.endsWith('banner')) return [[0, 0.45, 0.45, 1, 1, 0.55], [0.45, 0, 0.47, 0.55, 0.45, 0.53]];
  if (b === 'ladder' || b === 'vine' || b.endsWith('glow_lichen')) { const f = st.facing; return [f === 'south' ? [0, 0, 0, 1, 1, 0.06] : f === 'west' ? [0.94, 0, 0, 1, 1, 1] : f === 'east' ? [0, 0, 0, 0.06, 1, 1] : [0, 0, 0.94, 1, 1, 1]]; }
  if (b === 'flower_pot' || b.startsWith('potted_')) return [[0.3125, 0, 0.3125, 0.6875, 0.375, 0.6875]];
  if (b.endsWith('_head') || b.endsWith('_skull')) return [[0.25, 0, 0.25, 0.75, 0.5, 0.75]];
  if (b.endsWith('_bed')) return [[0, 0, 0, 1, 0.5625, 1]];
  if (b.includes('chest') && !b.includes('ender') || b === 'ender_chest') return [[0.0625, 0, 0.0625, 0.9375, 0.875, 0.9375]];
  if (b === 'enchanting_table') return [[0, 0, 0, 1, 0.75, 1]];
  if (b.includes('daylight_detector')) return [[0, 0, 0, 1, 0.375, 1]];
  if (b === 'farmland' || b === 'dirt_path') return [[0, 0, 0, 1, 0.9375, 1]];
  if (b === 'cake' || b.includes('candle_cake')) return [[0.0625, 0, 0.0625, 0.9375, 0.5, 0.9375]];
  if (b.includes('campfire')) return [[0, 0, 0, 1, 0.4375, 1]];
  if (b === 'cactus') return [[0.0625, 0, 0.0625, 0.9375, 1, 0.9375]];
  if (b === 'water' || b === 'lava') { const lv = +st.level || 0; return [[0, 0, 0, 1, lv > 0 && lv < 8 ? Math.max(0.15, (8 - lv) / 9) : 0.875, 1]]; }
  if (/(sapling|flower$|^poppy|dandelion|tulip|orchid|allium|bluet|daisy|cornflower|lily_of|wither_rose|fern|short_grass|^grass$|tall_grass|dead_bush|mushroom$|fungus|roots|sprouts|wheat|carrots|potatoes|beetroots|sugar_cane|sweet_berry|kelp|seagrass|coral$|coral_fan|bamboo$|sunflower|lilac|rose_bush|peony|cobweb|torchflower|pitcher|bush$|nether_wart)/.test(b)) return PLANT;
  return FULL;
}

// ================= Texturas procedurales (sin texturas oficiales) =================
const texCache = new Map();
function makeTex(kind, color) {
  const k = kind + color; if (texCache.has(k)) return texCache.get(k);
  const c = document.createElement('canvas'); c.width = c.height = 16; const g = c.getContext('2d');
  const base = new THREE.Color(color);
  let seed = 0; for (const ch of k) seed = (seed * 31 + ch.charCodeAt(0)) | 0;
  const rnd = () => { seed = (seed * 1103515245 + 12345) & 0x7fffffff; return seed / 0x7fffffff; };
  const px = (x, y, f) => { const cc = base.clone().multiplyScalar(f); g.fillStyle = `rgb(${Math.min(255, cc.r * 255) | 0},${Math.min(255, cc.g * 255) | 0},${Math.min(255, cc.b * 255) | 0})`; g.fillRect(x, y, 1, 1); };
  for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
    let f = 1;
    switch (kind) {
      case 'noise': f = 0.86 + rnd() * 0.24; break;
      case 'cobble': f = 0.78 + rnd() * 0.3 - (((x * 7 + y * 3) % 5 === 0 || (x + y * 5) % 7 === 0) ? 0.18 : 0); break;
      case 'plain': f = 0.97 + rnd() * 0.06; break;
      case 'wool': f = 0.9 + rnd() * 0.12 + ((x + y) % 4 === 0 ? -0.05 : 0); break;
      case 'planks': f = (y % 4 === 3 ? 0.72 : 0.92 + rnd() * 0.14) - ((x === (y >> 2) * 5 % 16) && y % 4 !== 3 ? 0.15 : 0); break;
      case 'log': f = 0.8 + ((x * 5) % 3) * 0.08 + rnd() * 0.12; break;
      case 'bricks': { const row = y >> 2, off = row % 2 ? 4 : 0; f = (y % 4 === 3 || (x + off) % 8 === 7) ? 0.62 : 0.9 + rnd() * 0.15; break; }
      case 'stonebrick': { const row = y >> 3, off = row % 2 ? 4 : 0; f = (y % 8 === 7 || (x + off) % 8 === 7) ? 0.68 : 0.92 + rnd() * 0.12; break; }
      case 'tiles': f = (x % 8 === 0 || y % 8 === 0) ? 0.78 : (x % 8 === 7 || y % 8 === 7) ? 1.12 : 0.95 + rnd() * 0.08; break;
      case 'sand': f = (y === 0 || y === 15) ? 1.06 : 0.92 + rnd() * 0.1 - (y % 5 === 0 ? 0.05 : 0); break;
      case 'ore': f = 0.85 + rnd() * 0.2; break;
      case 'glass': f = (x === 0 || y === 0 || x === 15 || y === 15) ? 0.85 : (x === y + 3 || x === y + 4) && x < 12 ? 1.25 : 1.02; break;
      case 'leaves': f = rnd() < 0.18 ? 0.55 : 0.85 + rnd() * 0.3; break;
      case 'water': f = 0.9 + Math.sin((x + y * 2) * 0.7) * 0.06 + rnd() * 0.04; break;
      case 'books': f = (y % 8 < 1 || y % 8 === 7) ? 1.0 : 0.55 + ((x * 13 + (y >> 3) * 7) % 5) * 0.12; break;
      case 'grass': f = 0.85 + rnd() * 0.25; break;
    }
    px(x, y, f);
  }
  if (kind === 'ore') for (let i = 0; i < 5; i++) { const x = rnd() * 13 | 0, y = rnd() * 13 | 0; g.fillStyle = ['#d8af93', '#fcee4b', '#5decf5', '#17dd62', '#1d47a5', '#c20000', '#222'][(seed >> 3) % 7]; g.fillRect(x, y, 2, 2); }
  const t = new THREE.CanvasTexture(c); t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter; t.generateMipmaps = false;
  texCache.set(k, t); return t;
}

// ================= Escena 3D =================
const host = $('#view'), canvas = document.createElement('canvas'); host.prepend(canvas);
let renderer;
try { renderer = new THREE.WebGLRenderer({ canvas, antialias: true }); } catch (e) { $('#msg').textContent = 'Tu navegador no tiene WebGL; no puedo dibujar en 3D.'; }
renderer && renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
const scene = new THREE.Scene(); scene.background = new THREE.Color('#9cc3e6'); scene.fog = new THREE.Fog('#9cc3e6', 200, 900);
const camera = new THREE.PerspectiveCamera(55, 1, 0.1, 4000);
scene.add(new THREE.HemisphereLight('#ffffff', '#6b6355', 0.75));
const sun = new THREE.DirectionalLight('#fff6e0', 0.75); sun.position.set(0.6, 1, 0.35); scene.add(sun);
const fill2 = new THREE.DirectionalLight('#cfe0ff', 0.25); fill2.position.set(-0.7, 0.4, -0.5); scene.add(fill2);
const world = new THREE.Group(); scene.add(world);
let grid = null;
const box = new THREE.BoxGeometry(1, 1, 1);
const cam = { th: -0.8, ph: 1.0, r: 40, t: new THREE.Vector3() };
function placeCam() { camera.position.set(cam.t.x + cam.r * Math.sin(cam.ph) * Math.cos(cam.th), cam.t.y + cam.r * Math.cos(cam.ph), cam.t.z + cam.r * Math.sin(cam.ph) * Math.sin(cam.th)); camera.lookAt(cam.t); }
function resize() { const w = host.clientWidth, h = host.clientHeight; if (!renderer || !w || !h) return; renderer.setSize(w, h, false); camera.aspect = w / h; camera.updateProjectionMatrix(); dirty = true; }
const ro = new ResizeObserver(resize); ro.observe(host);
let dirty = true;
// controles: arrastrar = girar, derecho/shift = desplazar, rueda = zoom, WASD/QE = moverse (estilo FreeCam)
const ptrs = new Map(); let lastPinch = 0, moved = 0;
canvas.addEventListener('contextmenu', e => e.preventDefault());
canvas.addEventListener('pointerdown', e => { canvas.setPointerCapture(e.pointerId); ptrs.set(e.pointerId, { x: e.clientX, y: e.clientY, b: e.button, s: e.shiftKey }); moved = 0; canvas.focus(); });
canvas.addEventListener('pointerup', e => { const p = ptrs.get(e.pointerId); ptrs.delete(e.pointerId); if (p && moved < 4 && ptrs.size === 0) pick(e); });
canvas.addEventListener('pointercancel', e => ptrs.delete(e.pointerId));
canvas.addEventListener('pointermove', e => {
  const p = ptrs.get(e.pointerId); if (!p) return;
  const dx = e.clientX - p.x, dy = e.clientY - p.y; p.x = e.clientX; p.y = e.clientY; moved += Math.abs(dx) + Math.abs(dy);
  if (ptrs.size === 2) { const [a, b] = [...ptrs.values()]; const d = Math.hypot(a.x - b.x, a.y - b.y); if (lastPinch) cam.r = Math.max(2, Math.min(2000, cam.r * lastPinch / d)); lastPinch = d; dirty = true; return; }
  lastPinch = 0;
  if (p.b === 2 || p.s || p.b === 1) pan(-dx, dy);
  else { cam.th += dx * 0.008; cam.ph = Math.max(0.05, Math.min(Math.PI - 0.05, cam.ph - dy * 0.008)); }
  dirty = true;
});
function pan(dx, dy) {
  const k = cam.r * 0.0016, right = new THREE.Vector3(), up = new THREE.Vector3();
  camera.matrix.extractBasis(right, up, new THREE.Vector3());
  cam.t.addScaledVector(right, dx * k).addScaledVector(up, dy * k);
}
canvas.addEventListener('wheel', e => { e.preventDefault(); cam.r = Math.max(2, Math.min(2000, cam.r * Math.exp(e.deltaY * 0.0012))); dirty = true; }, { passive: false });
const keys = new Set();
canvas.tabIndex = 0;
canvas.addEventListener('keydown', e => { keys.add(e.key.toLowerCase()); if ('wasdqe '.includes(e.key.toLowerCase())) e.preventDefault(); });
canvas.addEventListener('keyup', e => keys.delete(e.key.toLowerCase()));
canvas.addEventListener('blur', () => keys.clear());
let last = performance.now();
function loop(now) {
  const dt = Math.min(0.05, (now - last) / 1000); last = now;
  if (keys.size) {
    const sp = (keys.has('shift') ? 3 : 1) * Math.max(8, cam.r * 0.6) * dt;
    const fw = new THREE.Vector3(-Math.cos(cam.th), 0, -Math.sin(cam.th)), rt = new THREE.Vector3(-fw.z, 0, fw.x);
    if (keys.has('w')) cam.t.addScaledVector(fw, sp); if (keys.has('s')) cam.t.addScaledVector(fw, -sp);
    if (keys.has('d')) cam.t.addScaledVector(rt, sp); if (keys.has('a')) cam.t.addScaledVector(rt, -sp);
    if (keys.has('e') || keys.has(' ')) cam.t.y += sp; if (keys.has('q')) cam.t.y -= sp;
    dirty = true;
  }
  if (dirty && renderer) { placeCam(); renderer.render(scene, camera); dirty = false; }
  requestAnimationFrame(loop);
}
requestAnimationFrame(loop);

// ================= Construir la malla =================
let S = null, cutY = null, showWater = true, meshes = [], ana = null;
const matCache = new Map();
function material(info) {
  const k = info.id.replace(/\[.*/, ''); if (matCache.has(k)) return matCache.get(k);
  const m = new THREE.MeshLambertMaterial({ map: makeTex(info.tex, info.color) });
  if (info.transparent || info.water) { m.transparent = true; m.opacity = info.water ? 0.65 : 0.5; m.depthWrite = false; }
  if (info.emissive) { m.emissive = new THREE.Color(info.color); m.emissiveIntensity = 0.45; }
  matCache.set(k, m); return m;
}
function clearWorld() { for (const m of meshes) { world.remove(m); m.dispose && m.dispose(); } meshes = []; }
function build() { if (Res.ready) return buildReal(); buildBoxes(); }
function buildBoxes() {
  clearWorld(); if (!S) return;
  const { W, H, L, palette, blocks } = S, WL = W * L, top = cutY == null ? H - 1 : cutY;
  const infos = palette.map(blockInfo), occ = infos.map(i => i.occ ? 1 : 0);
  const per = infos.map(() => []);
  let shown = 0;
  for (let y = 0; y <= top; y++) for (let z = 0; z < L; z++) for (let x = 0; x < W; x++) {
    const i = x + z * W + y * WL, p = blocks[i], inf = infos[p];
    if (inf.hidden || (inf.water && !showWater)) continue;
    if (occ[p] && x > 0 && x < W - 1 && z > 0 && z < L - 1 && y > 0 && y < top &&
      occ[blocks[i - 1]] && occ[blocks[i + 1]] && occ[blocks[i - W]] && occ[blocks[i + W]] && occ[blocks[i - WL]] && occ[blocks[i + WL]]) continue;
    per[p].push(x, y, z); shown++;
  }
  if (shown > 3e6) { $('#msg').textContent = `Hay ${shown.toLocaleString('es')} bloques visibles; usa el corte por altura para ver por partes.`; }
  const mtx = new THREE.Matrix4(), cx = W / 2, cz = L / 2;
  per.forEach((pts, p) => {
    if (!pts.length) return; const inf = infos[p], sh = inf.shape, n = pts.length / 3 * sh.length;
    const mesh = new THREE.InstancedMesh(box, material(inf), n); let k = 0;
    for (let j = 0; j < pts.length; j += 3) for (const s of sh) {
      mtx.makeScale(s[3] - s[0], s[4] - s[1], s[5] - s[2]);
      mtx.setPosition(pts[j] + (s[0] + s[3]) / 2 - cx, pts[j + 1] + (s[1] + s[4]) / 2, pts[j + 2] + (s[2] + s[5]) / 2 - cz);
      mesh.setMatrixAt(k++, mtx);
    }
    mesh.userData = { p, pts, parts: sh.length }; mesh.renderOrder = inf.transparent || inf.water ? 1 : 0;
    world.add(mesh); meshes.push(mesh);
  });
  if (grid) scene.remove(grid);
  const gs = Math.ceil(Math.max(W, L) / 8) * 8 + 16; grid = new THREE.GridHelper(gs, gs > 96 ? gs / 8 : gs, '#5f7a8f', '#7f9fb8'); grid.position.y = -0.01; scene.add(grid);
  $('#shown').textContent = shown.toLocaleString('es');
  dirty = true;
}
// ================= Malla con modelos reales =================
Res.setFallback((b, st) => shapeOf(b, st));
class Buf {
  constructor() { this.n = 0; this.ni = 0; this.p = new Float32Array(3 << 14); this.u = new Float32Array(2 << 14); this.c = new Float32Array(3 << 14); this.i = new Uint32Array(6 << 12); }
  grow() { const g = (a, k) => { const b = new a.constructor(a.length * 2); b.set(a); return b; }; this.p = g(this.p); this.u = g(this.u); this.c = g(this.c); }
  quad(P, U, C, flip) {
    if ((this.n + 4) * 3 > this.p.length) this.grow();
    if (this.ni + 6 > this.i.length) { const b = new Uint32Array(this.i.length * 2); b.set(this.i); this.i = b; }
    const v = this.n;
    for (let k = 0; k < 4; k++) { this.p.set(P[k], (v + k) * 3); this.u.set(U[k], (v + k) * 2); this.c.set(C[k], (v + k) * 3); }
    if (flip) this.i.set([v + 1, v, v + 3, v + 1, v + 3, v + 2], this.ni); else this.i.set([v, v + 3, v + 2, v, v + 2, v + 1], this.ni);
    this.n += 4; this.ni += 6;
  }
  mesh(mat) {
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.BufferAttribute(this.p.slice(0, this.n * 3), 3));
    g.setAttribute('uv', new THREE.BufferAttribute(this.u.slice(0, this.n * 2), 2));
    g.setAttribute('color', new THREE.BufferAttribute(this.c.slice(0, this.n * 3), 3));
    g.setIndex(new THREE.BufferAttribute(this.i.slice(0, this.ni), 1));
    g.computeBoundingSphere(); g.computeBoundingBox();
    return new THREE.Mesh(g, mat);
  }
}
let atlasTex = null, matSolid = null, matBlend = null;
function realMats() {
  if (atlasTex) atlasTex.dispose();
  atlasTex = new THREE.CanvasTexture(Res.atlas); atlasTex.magFilter = THREE.NearestFilter; atlasTex.minFilter = THREE.NearestFilter; atlasTex.generateMipmaps = false; atlasTex.flipY = false;
  matSolid = new THREE.MeshBasicMaterial({ map: atlasTex, vertexColors: true, alphaTest: 0.5 });
  matBlend = new THREE.MeshBasicMaterial({ map: atlasTex, vertexColors: true, transparent: true, depthWrite: false, side: THREE.DoubleSide });
}
const AO = [0.5, 0.68, 0.84, 1];
function buildReal() {
  clearWorld(); if (!S) return;
  if (!matSolid) realMats();
  const { W, H, L, palette, blocks } = S, WL = W * L, top = cutY == null ? H - 1 : cutY, cx = W / 2, cz = L / 2;
  const bk = palette.map(id => (MC.isAir(id) ? null : Res.bake(id)));
  const occ = bk.map(b => (b && b.occ ? 1 : 0));
  const fl = bk.map(b => (!b ? 0 : b.fluid === 'lava' ? 2 : b.fluid === 'water' || b.water ? 1 : 0));
  const at = (x, y, z) => (x < 0 || y < 0 || z < 0 || x >= W || z >= L || y > top ? -1 : blocks[x + z * W + y * WL]);
  const oc = (x, y, z) => { const p = at(x, y, z); return p < 0 ? 0 : occ[p]; };
  const solid = new Buf(), blend = new Buf(), D = Res.DIRS, SH = Res.SHADE, ONE = [1, 1, 1], white = Res.white();
  let shown = 0;
  const P = [[], [], [], []], U = [[], [], [], []], C = [[], [], [], []];
  for (let y = 0; y <= top; y++) for (let z = 0; z < L; z++) for (let x = 0; x < W; x++) {
    const p = blocks[x + z * W + y * WL], b = bk[p]; if (!b) continue;
    if (occ[p] && oc(x - 1, y, z) && oc(x + 1, y, z) && oc(x, y - 1, z) && oc(x, y + 1, z) && oc(x, y, z - 1) && oc(x, y, z + 1)) continue;
    shown++;
    const ox = x - cx, oz = z - cz;
    if (b.missing && !b.fluid) { // bloque que este .jar no conoce: caja de color
      const inf = blockInfo(palette[p]), col = new THREE.Color(inf.color);
      if (inf.hidden) continue;
      for (const s of inf.shape) for (const d in D) {
        const f = s.slice(0, 3), t = s.slice(3), sh = SH[d];
        const cs = d === 'north' ? [[t[0], t[1], f[2]], [f[0], t[1], f[2]], [f[0], f[1], f[2]], [t[0], f[1], f[2]]] : d === 'south' ? [[f[0], t[1], t[2]], [t[0], t[1], t[2]], [t[0], f[1], t[2]], [f[0], f[1], t[2]]] : d === 'west' ? [[f[0], t[1], f[2]], [f[0], t[1], t[2]], [f[0], f[1], t[2]], [f[0], f[1], f[2]]] : d === 'east' ? [[t[0], t[1], t[2]], [t[0], t[1], f[2]], [t[0], f[1], f[2]], [t[0], f[1], t[2]]] : d === 'up' ? [[f[0], t[1], f[2]], [t[0], t[1], f[2]], [t[0], t[1], t[2]], [f[0], t[1], t[2]]] : [[f[0], f[1], t[2]], [t[0], f[1], t[2]], [t[0], f[1], f[2]], [f[0], f[1], f[2]]];
        for (let k = 0; k < 4; k++) { P[k] = [cs[k][0] + ox, cs[k][1] + y, cs[k][2] + oz]; U[k] = [white.u0 + 0.5 * white.s, white.v0 + 0.5 * white.s]; C[k] = [col.r * sh, col.g * sh, col.b * sh]; }
        solid.quad(P, U, C);
      }
      continue;
    }
    if (b.variants.length) {
      const v = b.variants.length > 1 ? b.variants[(((x * 3129871) ^ (z * 116129781) ^ (y * 7)) >>> 0) % b.variants.length] : b.variants[0];
      for (const q of v) {
        if (q.cull) {
          const n = D[q.cull], np = at(x + n[0], y + n[1], z + n[2]);
          if (np >= 0 && (occ[np] || (np === p && q.cover && !b.b.includes('leaves')))) continue;
        }
        const sh = q.shade ? SH[q.dir] : 1, tc = q.tint ? b.tint : ONE, buf = q.mode === 2 ? blend : solid;
        let a = [3, 3, 3, 3];
        if (q.ao) {
          const n = D[q.dir], ax = n[0] ? 0 : n[1] ? 1 : 2, t1 = ax === 0 ? 1 : 0, t2 = ax === 2 ? 1 : 2, bx = x + n[0], by = y + n[1], bz = z + n[2];
          for (let k = 0; k < 4; k++) {
            const s1 = q.pos[k][t1] < 0.5 ? -1 : 1, s2 = q.pos[k][t2] < 0.5 ? -1 : 1, o1 = [0, 0, 0], o2 = [0, 0, 0]; o1[t1] = s1; o2[t2] = s2;
            const A = oc(bx + o1[0], by + o1[1], bz + o1[2]), B = oc(bx + o2[0], by + o2[1], bz + o2[2]), Cc = oc(bx + o1[0] + o2[0], by + o1[1] + o2[1], bz + o1[2] + o2[2]);
            a[k] = A && B ? 0 : 3 - A - B - Cc;
          }
        }
        for (let k = 0; k < 4; k++) { const qp = q.pos[k], f = sh * AO[a[k]]; P[k] = [qp[0] + ox, qp[1] + y, qp[2] + oz]; U[k] = q.uvs[k]; C[k] = [tc[0] * f, tc[1] * f, tc[2] * f]; }
        buf.quad(P, U, C, a[0] + a[2] < a[1] + a[3]);
      }
    }
    if (fl[p] && showWater) { // agua / lava / bloques con agua
      const kind = fl[p], tu = Res.fluidTex(kind === 2 ? 'lava' : 'water'), tint = kind === 2 ? ONE : [0.25, 0.46, 0.89];
      const st = MC.states(palette[p]), lv = +st.level || 0, above = at(x, y + 1, z);
      const h = above >= 0 && fl[above] === kind ? 1 : lv > 0 && lv < 8 ? Math.max(0.12, (8 - lv) / 9) : 0.875;
      const buf = kind === 2 ? solid : blend;
      for (const d in D) {
        const n = D[d], np = at(x + n[0], y + n[1], z + n[2]);
        if (np >= 0 && (fl[np] === kind || (occ[np] && d !== 'up'))) continue;
        if (d === 'up' && h === 1) continue;
        const f = [0, 0, 0], t = [1, h, 1];
        const cs = d === 'north' ? [[1, h, 0], [0, h, 0], [0, 0, 0], [1, 0, 0]] : d === 'south' ? [[0, h, 1], [1, h, 1], [1, 0, 1], [0, 0, 1]] : d === 'west' ? [[0, h, 0], [0, h, 1], [0, 0, 1], [0, 0, 0]] : d === 'east' ? [[1, h, 1], [1, h, 0], [1, 0, 0], [1, 0, 1]] : d === 'up' ? [[0, h, 0], [1, h, 0], [1, h, 1], [0, h, 1]] : [[0, 0, 1], [1, 0, 1], [1, 0, 0], [0, 0, 0]];
        const uvq = [[0, 0], [1, 0], [1, 1], [0, 1]], sh = SH[d];
        for (let k = 0; k < 4; k++) { P[k] = [cs[k][0] + ox, cs[k][1] + y, cs[k][2] + oz]; U[k] = [tu.u0 + uvq[k][0] * tu.s, tu.v0 + uvq[k][1] * tu.s]; C[k] = [tint[0] * sh, tint[1] * sh, tint[2] * sh]; }
        buf.quad(P, U, C);
      }
    }
  }
  for (const [buf, mat, ro] of [[solid, matSolid, 0], [blend, matBlend, 1]]) if (buf.n) { const m = buf.mesh(mat); m.renderOrder = ro; m.userData.real = true; world.add(m); meshes.push(m); }
  if (grid) scene.remove(grid);
  const gs = Math.ceil(Math.max(W, L) / 8) * 8 + 16; grid = new THREE.GridHelper(gs, gs > 96 ? gs / 8 : gs, '#5f7a8f', '#7f9fb8'); grid.position.y = -0.01; scene.add(grid);
  $('#shown').textContent = shown.toLocaleString('es');
  dirty = true;
}
function pickReal(hit) {
  const pt = hit.point.clone().addScaledVector(hit.face.normal, -0.02);
  const x = Math.floor(pt.x + S.W / 2), y = Math.floor(pt.y), z = Math.floor(pt.z + S.L / 2);
  return [x, y, z];
}

// ================= Cargar el .jar / resource packs =================
const IDB = {
  db: null,
  async open() { if (this.db) return this.db; return (this.db = await new Promise((res, rej) => { const r = indexedDB.open('mc-visor', 1); r.onupgradeneeded = () => r.result.createObjectStore('f'); r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error); })); },
  async put(k, v) { const db = await this.open(); return new Promise((res, rej) => { const t = db.transaction('f', 'readwrite'); t.objectStore('f').put(v, k); t.oncomplete = res; t.onerror = () => rej(t.error); }); },
  async get(k) { const db = await this.open(); return new Promise((res, rej) => { const r = db.transaction('f').objectStore('f').get(k); r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error); }); },
};
let packs = []; // [{name, blob, jar}]
async function applyPacks(save) {
  const st = $('#packst');
  try {
    st.textContent = 'Leyendo archivos…'; $('#jarbar').hidden = false; $('#jarmsg').textContent = 'Cargando bloques reales…';
    await new Promise(r => setTimeout(r, 30));
    Res.reset();
    for (const pk of packs) {
      const n = Res.ingest(new Uint8Array(await pk.blob.arrayBuffer()), pk.name);
      if (!n && pk.jar) throw new Error(`${pk.name} no tiene assets de Minecraft`);
      // se guarda solo lo que el visor usa (unos MB en vez de 30), así el navegador lo recuerda sin problema
      if (save && !pk.slim) { const z = Res.subsetZip(); if (z) { pk.blob = new Blob([z]); pk.slim = true; } }
    }
    const info = await Res.build(t => (st.textContent = t));
    matSolid = null; realMats();
    st.textContent = `Bloques reales activos${info.version ? ' · Minecraft ' + info.version : ''} · ${info.blockstates} bloques, ${info.textures} texturas${packs.length > 1 ? ' · ' + (packs.length - 1) + ' resource pack(s)' : ''}`;
    $('#jarbar').hidden = true; $('#mode').textContent = 'Bloques reales';
    if (save) { try { await IDB.put('packs', packs); } catch { st.textContent += ' (no se pudo recordar para la próxima visita)'; } }
    build();
  } catch (e) { st.textContent = 'No pude cargar: ' + e.message; $('#jarmsg').textContent = 'No pude cargar el .jar: ' + e.message; }
}
async function addPackFiles(files) {
  for (const f of files) {
    const isJar = /\.jar$/i.test(f.name);
    if (isJar) packs = [{ name: f.name, blob: f, jar: true }, ...packs.filter(p => !p.jar)];
    else packs.push({ name: f.name, blob: f, jar: false });
  }
  if (!packs.some(p => p.jar)) { $('#packst').textContent = 'Primero elige el .jar del juego; los resource packs van encima.'; return; }
  await applyPacks(true);
}
$('#later').addEventListener('click', () => ($('#jarbar').hidden = true));
for (const id of ['#jarfile', '#jarfile2']) $(id).addEventListener('change', e => { const fs = [...e.target.files]; e.target.value = ''; if (fs.length) addPackFiles(fs); });
$('#clearpacks').addEventListener('click', async () => { packs = []; Res.reset(); try { await IDB.put('packs', []); } catch {} $('#packst').textContent = 'Sin texturas: se usan colores.'; $('#mode').textContent = 'Colores'; $('#jarbar').hidden = false; $('#jarmsg').textContent = 'Carga el .jar de Minecraft para ver los bloques reales.'; build(); });

// ---- Modo app de escritorio: lee el .jar directo de .minecraft, sin elegir nada ----
let desk = null;
const verKey = v => v.split('.').map(n => n.padStart(4, '0')).join('.');
async function mcVersionsDir() {
  const plat = await desk.os.platform();
  return plat === 'win32' ? '~/AppData/Roaming/.minecraft/versions' : plat === 'darwin' ? '~/Library/Application Support/minecraft/versions' : '~/.minecraft/versions';
}
async function findJars() {
  const dir = await mcVersionsDir(), out = [];
  for (const e of await desk.fs.readdir(dir)) {
    if (!e.isDirectory || !/^\d+\.\d+(\.\d+)?$/.test(e.name)) continue;  // solo versiones oficiales (sin snapshots ni loaders)
    const jar = `${dir}/${e.name}/${e.name}.jar`;
    if (await desk.fs.exists(jar)) out.push({ v: e.name, jar });
  }
  return out.sort((a, b) => (verKey(b.v) > verKey(a.v) ? 1 : -1));
}
async function autoJar(pick) {
  try {
    const jars = await findJars();
    if (!jars.length) { $('#packst').textContent = 'No encontré versiones de Minecraft instaladas en .minecraft/versions.'; return false; }
    const sel = $('#mcver'); sel.innerHTML = jars.map(j => `<option value="${esc(j.v)}">${esc(j.v)}</option>`).join(''); $('#verrow').hidden = false;
    let want = pick || (() => { try { return localStorage.getItem('mc-ver'); } catch { return null; } })();
    const j = jars.find(x => x.v === want) || jars[0]; sel.value = j.v;
    $('#packst').textContent = `Leyendo ${j.v}.jar de tu Minecraft…`;
    const data = await desk.fs.readFile(j.jar);
    packs = [{ name: j.v + '.jar', blob: new Blob([data]), jar: true }, ...packs.filter(p => !p.jar)];
    try { localStorage.setItem('mc-ver', j.v); } catch {}
    await applyPacks(true); return true;
  } catch (e) { $('#packst').textContent = 'No pude leer .minecraft: ' + e.message; return false; }
}
$('#mcver').addEventListener('change', e => autoJar(e.target.value));
$('#autojar').addEventListener('click', async () => {
  try { const st = await desk.permissions.request(['full-access']); if (st['full-access'] !== 'granted') { $('#jarmsg').textContent = 'Sin permiso no puedo leer .minecraft; puedes elegir el .jar a mano.'; return; } } catch (e) { $('#jarmsg').textContent = e.message; return; }
  $('#autojar').hidden = true; autoJar();
});
$('#install').addEventListener('click', async () => { try { const st = await desk.install.state(); const r = await (st === 'installed' && desk.install.open ? desk.install.open() : desk.install.request()); if (r === 'installed') $('#install').textContent = 'Abrir la app'; } catch (e) { $('#packst').textContent = 'No se pudo instalar: ' + e.message; } });
(async () => {
  let restored = false;
  try { const saved = await IDB.get('packs'); if (saved && saved.length) { packs = saved; await applyPacks(false); restored = true; } } catch {}
  try { desk = await window.claude?.use?.('desktop'); } catch {}
  if (desk?.fs) {   // dentro de la app de escritorio
    try { const c = document.createElement('canvas'); c.width = c.height = 256; const g = c.getContext('2d');
      g.fillStyle = '#1b1d21'; g.fillRect(0, 0, 256, 256);
      const face = (pts, col) => { g.fillStyle = col; g.beginPath(); pts.forEach(([x, y], i) => (i ? g.lineTo(x, y) : g.moveTo(x, y))); g.closePath(); g.fill(); };
      face([[128, 40], [216, 84], [128, 128], [40, 84]], '#7cc443'); face([[40, 84], [128, 128], [128, 220], [40, 176]], '#866043'); face([[128, 128], [216, 84], [216, 176], [128, 220]], '#6b4c35');
      face([[40, 84], [128, 128], [128, 146], [40, 102]], '#5e9d34'); face([[128, 128], [216, 84], [216, 102], [128, 146]], '#4f8a2a');
      desk.app.dock.setIcon(c.toDataURL('image/png')).catch(() => {}); } catch {}
    let ok = 'prompt'; try { ok = await desk.permissions.state('full-access'); } catch {}
    if (ok === 'granted') { if (!restored || !packs.some(p => p.jar)) autoJar(); else findJars().then(js => { $('#mcver').innerHTML = js.map(j => `<option value="${esc(j.v)}">${esc(j.v)}</option>`).join(''); $('#verrow').hidden = false; try { $('#mcver').value = localStorage.getItem('mc-ver') || ''; } catch {} }).catch(() => {}); }
    else if (!restored) { $('#autojar').hidden = false; $('#jarmsg').textContent = 'Puedo leer el .jar directo de tu carpeta .minecraft. Dale permiso una vez y ya no tendrás que elegir nada.'; }
  } else if (desk?.install) {
    const st = await desk.install.state().catch(() => 'unavailable');
    if (st === 'available' || st === 'installed') { $('#installrow').hidden = false; $('#install').textContent = st === 'installed' ? 'Abrir la app' : 'Instalar como app'; }
  }
})();

function frame() {
  if (!S) return; cam.t.set(0, S.H * 0.35, 0); cam.r = Math.max(12, Math.hypot(S.W, S.H, S.L) * 0.8); cam.th = -0.8; cam.ph = 1.0; dirty = true;
}
const ray = new THREE.Raycaster(), v2 = new THREE.Vector2();
function pick(e) {
  if (!S) return; const r = canvas.getBoundingClientRect();
  v2.set((e.clientX - r.left) / r.width * 2 - 1, -(e.clientY - r.top) / r.height * 2 + 1); ray.setFromCamera(v2, camera);
  const hit = ray.intersectObjects(meshes, false)[0];
  if (!hit) { $('#hover').textContent = 'Toca un bloque para ver qué es.'; return; }
  const ud = hit.object.userData, o = S.offset || [0, 0, 0];
  let x, y, z, id;
  if (ud.real) { [x, y, z] = pickReal(hit); id = S.get(x, y, z); }
  else { const j = Math.floor(hit.instanceId / ud.parts) * 3; x = ud.pts[j]; y = ud.pts[j + 1]; z = ud.pts[j + 2]; id = S.palette[ud.p]; }
  $('#hover').textContent = `${id.replace('minecraft:', '')}  ·  x ${x + o[0]}, y ${y + o[1]}, z ${z + o[2]}`;
}

// ================= Cargar / mostrar =================
function show(s, keepCam) {
  S = s; ana = MC.analyze(s);
  const cut = $('#cut'); cut.max = s.H - 1; cut.value = s.H - 1; cutY = null; $('#cutv').textContent = 'todo';
  build(); if (!keepCam) frame();
  $('#dims').textContent = $('#dims2').textContent = `${s.W} × ${s.H} × ${s.L}`;
  $('#src').textContent = s.format ? `${s.name || 'archivo'} · ${s.format}${s.dataVersion ? ' · DataVersion ' + s.dataVersion : ''}` : `${s.name || 'construcción'} · creada con código`;
  $('#total').textContent = ana.total.toLocaleString('es'); $('#types').textContent = ana.types;
  renderAnalysis(); $('#msg').textContent = '';
}
function esc(t) { return String(t).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])); }
function renderAnalysis() {
  const a = ana, pct = v => (v * 100).toFixed(0) + ' %';
  const dom = a.dominant ? a.dominant[1] : 0;
  const rules = [
    ['Bloque dominante', a.dominant ? `${MC.baseName(a.dominant[0])} · ${pct(dom)}` : '—', 'Ninguno por encima del 10 % (salvo pasto o agua)', a.dominant ? (dom <= 0.1 || /grass_block|water/.test(a.dominant[0])) : null],
    ['Mezcla en superficie', pct(a.surfaceMix), 'Entre 30 y 40 % (o más en zonas naturales)', a.surfaceMix >= 0.3],
    ['Bloques distintos por 8×8', a.variety8.toFixed(1), 'Entre 5 y 7', a.variety8 >= 5 && a.variety8 <= 7.5],
    ['Simetría espejo X / Z', `${pct(a.symX)} / ${pct(a.symZ)}`, 'Mientras más baja, menos "robot"', Math.max(a.symX, a.symZ) < 0.5],
  ];
  $('#rules').innerHTML = rules.map(r => `<div class="rule ${r[3] == null ? '' : r[3] ? 'ok' : 'warn'}"><b>${esc(r[0])}</b><span class="big">${esc(r[1])}</span><small>${esc(r[2])}</small></div>`).join('');
  const max = a.counts[0] ? a.counts[0][1] : 1;
  $('#blist').innerHTML = a.counts.slice(0, 60).map(([id, n]) => { const inf = blockInfo(id); return `<li><i style="background:${esc(inf.color)}"></i><span class="nm" title="${esc(id)}">${esc(id.replace('minecraft:', ''))}</span><span class="bar"><em style="width:${(n / max * 100).toFixed(1)}%"></em></span><span class="n">${n.toLocaleString('es')}</span></li>`; }).join('') + (a.counts.length > 60 ? `<li class="more">y ${a.counts.length - 60} tipos más</li>` : '');
}
async function loadFile(f) {
  try {
    $('#msg').textContent = `Leyendo ${f.name}…`;
    const buf = new Uint8Array(await f.arrayBuffer());
    const s = MC.parse(buf); s.name = f.name.replace(/\.(schem|schematic|nbt)$/i, '');
    show(s); $('#fname').value = s.name; $('#cmd').textContent = cmd().text; tab('analisis');
  } catch (e) { $('#msg').textContent = 'No pude leer el archivo: ' + e.message; }
}
$('#file').addEventListener('change', e => { const f = e.target.files[0]; if (f) loadFile(f); e.target.value = ''; });
// Lobbies del proyecto guardados junto a la página (se abren con un botón o con #akipvp)
const LOBBIES = { akipvp: { file: 'lobbies/AkiPvp_lobby.b64.txt', name: 'AkiPvp_lobby', t: 'Lobby AkiPvp' } };
for (const [k, t] of [['bosque', 'Bosque'], ['desierto', 'Desierto'], ['taiga', 'Taiga'], ['jungla', 'Jungla'], ['cerezo', 'Cerezo'], ['sabana', 'Sabana'], ['badlands', 'Badlands'], ['bosque_oscuro', 'Bosque oscuro'], ['manglar', 'Manglar'], ['tundra', 'Tundra']]) LOBBIES['hg_' + k] = { file: `lobbies/hg_${k}.b64.txt`, name: 'hg_' + k, t, g: 'Juegos del Hambre' };
LOBBIES.terreno_invernal = { file: 'lobbies/Terreno_Invernal.b64.txt', name: 'Terreno_Invernal', t: 'Terreno invernal 200x200 (pieza 1)', inv: 1 };
LOBBIES.captura_190750 = { file: 'lobbies/captura_190750.b64.txt', name: 'captura_209-222-97-184-4567_20261213_190750', t: 'Captura 13 dic 19:07 (islas con dirigibles)', c: 1 };
{ const box = $('#mapas'); if (box) { box.innerHTML = '<h2>Capturas del servidor</h2><div class="row" style="flex-wrap:wrap;gap:6px">' + Object.entries(LOBBIES).filter(([, L]) => L.c).map(([k, L]) => `<button data-lob="${k}">${L.t}</button>`).join('') + '</div><h2>Mapa invernal</h2><div class="row" style="flex-wrap:wrap;gap:6px">' + Object.entries(LOBBIES).filter(([, L]) => L.inv).map(([k, L]) => `<button data-lob="${k}">${L.t}</button>`).join('') + '</div><h2>Juegos del Hambre (10 mapas)</h2><div class="row" style="flex-wrap:wrap;gap:6px">' + Object.entries(LOBBIES).filter(([, L]) => L.g).map(([k, L]) => `<button data-lob="${k}">${L.t}</button>`).join('') + '</div>'; box.addEventListener('click', e => { const b = e.target.closest('[data-lob]'); if (b) openLobby(b.dataset.lob); }); } }
async function openLobby(id) {
  const L = LOBBIES[id]; if (!L) return;
  try { $('#msg').textContent = 'Abriendo ' + L.name + '…'; const r = await fetch(L.file); if (!r.ok) throw new Error('HTTP ' + r.status);
    const bin = atob((await r.text()).trim()); const buf = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) buf[i] = bin.charCodeAt(i); const s = MC.parse(buf); s.name = L.name; show(s); $('#fname').value = s.name; $('#cmd').textContent = cmd().text; tab('analisis');
  } catch (e) { $('#msg').textContent = 'No pude abrir ' + L.name + ': ' + e.message; }
}
$('#openAki') && $('#openAki').addEventListener('click', () => openLobby('akipvp'));
{ const h = location.hash.replace('#', ''); if (!h || h === 'akipvp') setTimeout(() => openLobby('akipvp'), 300); else if (LOBBIES[h]) setTimeout(() => openLobby(h), 300); }
host.addEventListener('dragover', e => { e.preventDefault(); host.classList.add('drop'); });
host.addEventListener('dragleave', () => host.classList.remove('drop'));
host.addEventListener('drop', e => { e.preventDefault(); host.classList.remove('drop'); const f = e.dataTransfer.files[0]; if (f) loadFile(f); });
$('#cut').addEventListener('input', e => { const v = +e.target.value; cutY = S && v >= S.H - 1 ? null : v; $('#cutv').textContent = cutY == null ? 'todo' : 'y ≤ ' + v; clearTimeout(build.t); build.t = setTimeout(build, 60); });
$('#water').addEventListener('change', e => { showWater = e.target.checked; build(); });
$('#reset').addEventListener('click', frame);

// ================= Código =================
const EX = {
  plaza: `// Plaza de spawn orgánica: sigue las reglas del estudio
// (mezcla de 3-6 bloques por material, hito descentrado, nada simétrico, objetos en racimos)
seed(42);
const R = 22;                                   // radio de la isla
const piedra = mix({stone: 4, andesite: 3, cobblestone: 2, tuff: 1});
const camino = mix({dirt_path: 5, coarse_dirt: 2, gravel: 1, packed_mud: 1});
const pasto  = mix({grass_block: 12, moss_block: 1, podzol: 1});
const suelo  = mix({polished_andesite: 4, stone_bricks: 3, cracked_stone_bricks: 1, mossy_stone_bricks: 1, andesite: 1});
const P = {x: 4, z: -3, r: 7};                  // plaza fuera del centro
const alto = {};
for (let x = -R - 5; x <= R + 5; x++) for (let z = -R - 5; z <= R + 5; z++) {
  const d = Math.hypot(x, z * 1.15) + (noise(x, z, 7) - 0.5) * 9;   // borde irregular
  if (d > R) continue;
  const dp = Math.hypot(x - P.x, z - P.z);
  let h = Math.round(1 + noise(x, z, 9, 3) * 5 - (d / R) * 2);     // pendiente suave
  if (dp < P.r + 2) h = dp < P.r ? 2 : Math.round((h + 2) / 2);
  alto[x + ',' + z] = h;
  const fondo = Math.round((R - d) * 0.7 + noise(x, z, 4, 9) * 4); // base de roca invertida
  fill(x, -fondo, z, x, h - 1, z, piedra);
  set(x, h, z, dp < P.r ? suelo : pasto);
  if (dp >= P.r + 1 && rand() < 0.07) set(x, h + 1, z, pick(['short_grass', 'short_grass', 'poppy', 'dandelion', 'fern']));
}
const H = (x, z) => alto[x + ',' + z];

// camino curvo desde la plaza hacia el borde
for (let t = 0; t < 1; t += 0.01) {
  const x = Math.round(P.x - t * 22 + Math.sin(t * 5) * 3), z = Math.round(P.z + 2 + t * 16);
  for (let dx = -1; dx <= 1; dx++) for (let dz = -1; dz <= 1; dz++) {
    const h = H(x + dx, z + dz);
    if (h != null && Math.hypot(x + dx - P.x, z + dz - P.z) > P.r && rand() < 0.85) { set(x + dx, h, z + dz, camino); set(x + dx, h + 1, z + dz, 'air'); }
  }
}

// fuente descentrada dentro de la plaza
cylinder(P.x + 1, 3, P.z - 1, 2.4, 1, mix({stone_bricks: 3, mossy_stone_bricks: 1}), {hollow: true});
cylinder(P.x + 1, 3, P.z - 1, 1.4, 1, 'water');
fill(P.x + 1, 3, P.z - 1, P.x + 1, 5, P.z - 1, 'stone_brick_wall');
set(P.x + 1, 6, P.z - 1, 'lantern');

// farolas en posiciones irregulares
for (const [x, z] of [[P.x - 6, P.z + 2], [P.x + 5, P.z + 5], [P.x + 6, P.z - 5]]) {
  const h = H(x, z) ?? 2; fill(x, h + 1, z, x, h + 3, z, 'spruce_fence'); set(x, h + 4, z, 'lantern');
}

// hito: torre fuera del eje
const T = {x: -9, z: -8}, th = H(-9, -8) ?? 3;
cylinder(T.x, th + 1, T.z, 3, 14, mix({stone_bricks: 5, andesite: 2, cobblestone: 2, mossy_stone_bricks: 1}), {hollow: true});
for (let i = 0; i < 5; i++) cylinder(T.x, th + 15 + i, T.z, 4.2 - i, 1, mix({dark_oak_planks: 3, spruce_planks: 2}));
set(T.x, th + 20, T.z, 'lantern');
for (const y of [5, 9, 12]) set(T.x + 3, th + y, T.z, 'glass_pane'), set(T.x, th + y + 1, T.z - 3, 'glass_pane');
set(T.x + 1, th + 1, T.z + 3, 'air'); set(T.x + 1, th + 2, T.z + 3, 'air');

// árboles en racimos
function arbol(x, z) {
  const h = H(x, z); if (h == null) return;
  const t = randInt(4, 6), r = randInt(2, 3);
  sphere(x, h + t, z, r, () => (rand() < 0.85 ? 'oak_leaves[persistent=true]' : null));
  fill(x, h + 1, z, x, h + t, z, 'oak_log');
}
for (const [x, z] of [[-15, 6], [-12, 10], [-17, 11], [13, 10], [15, 13], [9, -16]]) arbol(x, z);

// rocas en burbujas medio enterradas
for (const [x, z, r] of [[16, -6, 2], [-4, 17, 1.6], [-18, -2, 1.8]]) { const h = H(x, z); if (h != null) sphere(x, h, z, r, piedra); }
`,
  casa: `// Casa medieval pequeña con tejado a dos aguas
seed(3);
const W = 9, L = 7;
fill(0, 0, 0, W - 1, 0, L - 1, mix({cobblestone: 3, stone_bricks: 2, andesite: 1}));   // base
walls(0, 1, 0, W - 1, 4, L - 1, mix({spruce_planks: 4, stripped_spruce_log: 1}));
for (const [x, z] of [[0, 0], [W - 1, 0], [0, L - 1], [W - 1, L - 1]]) fill(x, 1, z, x, 4, z, 'spruce_log');
fill(1, 1, 1, W - 2, 4, L - 2, 'air');
set(4, 1, 0, 'spruce_door[half=lower,facing=south]'); set(4, 2, 0, 'spruce_door[half=upper,facing=south]');
for (const x of [2, 6]) { set(x, 2, 0, 'glass_pane'); set(x, 2, L - 1, 'glass_pane'); }
set(0, 2, 3, 'glass_pane'); set(W - 1, 2, 3, 'glass_pane');
// tejado
for (let i = 0; i < 4; i++) {
  fill(-1, 5 + i, i - 1, W, 5 + i, i - 1, 'dark_oak_stairs[facing=south]');
  fill(-1, 5 + i, L - i, W, 5 + i, L - i, 'dark_oak_stairs[facing=north]');
  if (i < 3) { fill(0, 5 + i, i, 0, 5 + i, L - 1 - i, 'spruce_planks'); fill(W - 1, 5 + i, i, W - 1, 5 + i, L - 1 - i, 'spruce_planks'); }
}
fill(-1, 8, 3, W, 8, 3, 'dark_oak_slab[type=bottom]');
// chimenea y detalles
fill(6, 5, 4, 6, 10, 4, mix({bricks: 3, cobblestone: 1}));
set(2, 1, 1, 'crafting_table'); set(6, 1, 5, 'barrel'); set(1, 1, 5, 'red_bed[part=foot]');
set(3, 1, -1, 'oak_leaves[persistent=true]'); set(5, 1, -1, 'oak_leaves[persistent=true]'); set(-1, 1, 2, 'lantern');
`,
  isla: `// Isla flotante con cristales de amatista
seed(7);
for (let x = -14; x <= 14; x++) for (let z = -14; z <= 14; z++) {
  const d = Math.hypot(x, z) + (noise(x, z, 5) - 0.5) * 6;
  if (d > 12) continue;
  const hondo = Math.round((12 - d) * 1.1 + noise(x, z, 3, 2) * 5);
  fill(x, -hondo, z, x, -1, z, mix({stone: 5, andesite: 2, dirt: 2, calcite: 1}));
  set(x, 0, z, d > 10 ? 'coarse_dirt' : mix({grass_block: 8, moss_block: 1}));
}
sphere(3, 1, -2, 3, mix({amethyst_block: 3, budding_amethyst: 1}), {half: true});
set(3, 5, -2, 'amethyst_cluster');
cylinder(-4, 1, 3, 1, 6, 'birch_log');
sphere(-4, 7, 3, 3, () => (rand() < 0.8 ? 'birch_leaves[persistent=true]' : null));
`,
  vacio: `// Escribe aquí tu construcción. (0,0,0) es donde estarás parado al hacer //paste.
// set(x,y,z,'bloque')                      un bloque (acepta estados: 'oak_stairs[facing=north]')
// fill(x1,y1,z1,x2,y2,z2,'bloque')         caja sólida
// walls(...) / hollow(...)                 solo paredes / caja hueca
// sphere(cx,cy,cz,r,'bloque',{hollow,half,ry})   cylinder(cx,cy,cz,r,alto,'bloque',{hollow})
// line(x1,y1,z1,x2,y2,z2,'bloque')         replace('de','a')   get(x,y,z)   top(x,z)
// mix({stone:5, andesite:3})               mezcla aleatoria con pesos
// noise(x,z,escala,semilla) -> 0..1        rand()  randInt(a,b)  pick([...])  seed(n)
// Un bloque también puede ser una lista ['a','b'] o una función (x,y,z) => 'bloque' | null
fill(0, 0, 0, 4, 0, 4, mix({stone: 3, andesite: 2, cobblestone: 1}));
`,
};
const ed = $('#code');
try { ed.value = localStorage.getItem('mc-code') || EX.plaza; } catch { ed.value = EX.plaza; }
ed.addEventListener('input', () => { try { localStorage.setItem('mc-code', ed.value); } catch {} });
ed.addEventListener('keydown', e => {
  if (e.key === 'Tab') { e.preventDefault(); const s = ed.selectionStart; ed.setRangeText('  ', s, ed.selectionEnd, 'end'); }
  if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) { e.preventDefault(); run(); }
});
$('#ex').addEventListener('change', e => { if (EX[e.target.value]) { ed.value = EX[e.target.value]; try { localStorage.setItem('mc-code', ed.value); } catch {} run(); } e.target.value = ''; });
function run() {
  const out = $('#log'); out.textContent = ''; const logs = [];
  try {
    const t0 = performance.now();
    const s = MC.runCode(ed.value, 1, (...a) => logs.push(a.join(' ')));
    s.name = $('#fname').value || 'construccion';
    show(s, !!S && S.format == null && S.W === s.W && S.H === s.H && S.L === s.L);
    out.textContent = [...logs, `Listo en ${Math.round(performance.now() - t0)} ms · ${s.W}×${s.H}×${s.L}`].join('\n');
    out.className = '';
  } catch (e) { out.textContent = 'Error: ' + e.message; out.className = 'err'; }
}
$('#run').addEventListener('click', run);

// ================= Pedirle la construcción a Claude =================
const API_DOC = EX.vacio.split('\n').filter(l => l.startsWith('//')).join('\n');
const RULES = `Reglas para que no se vea "robot" (estudio de 11 lobbies profesionales): simetría baja (evita espejos perfectos); en la superficie mezcla 30-40 % de variantes; 5-7 bloques distintos por cada 8x8; cada material como familia de 3-6 bloques mezclados con mix() y ninguno por encima del 10 % salvo pasto o agua; máximo 3 familias de color; rocas en burbujas o estratos; bordes del terreno escondidos o irregulares; pendiente mayor a 1 fuera de la plaza; objetos en racimos; el hito principal descentrado.`;
let sample = null;
(async () => { try { sample = await window.claude?.use?.('sample'); } catch {} if (sample) $('#askbox').hidden = false; })();
$('#ask').addEventListener('click', async () => {
  const q = $('#prompt').value.trim(); if (!q || !sample) return;
  const btn = $('#ask'); btn.disabled = true; btn.textContent = 'Pensando…'; $('#log').textContent = ''; $('#log').className = '';
  const input = `Eres un constructor experto de Minecraft (Java 1.20+). Escribe SOLO código JavaScript (sin explicaciones, sin \`\`\`) que use esta API para crear la construcción pedida. Usa nombres de bloque de Java Edition y estados cuando importe (escaleras con facing/half, losas con type, hojas con persistent=true). Tamaño razonable: hasta 120 bloques por lado. (0,0,0) es el punto de pegado, el suelo está en y=0.\n\nAPI:\n${API_DOC}\n\n${RULES}\n\nCódigo actual del editor (puedes modificarlo si el pedido es un cambio):\n${ed.value.slice(0, 6000)}\n\nPedido: ${q}`;
  try {
    const r = await sample(input, { modelTier: 'complex', onText: ({ text }) => { $('#log').textContent = text.slice(-400); } });
    let code = r.text.trim().replace(/^```[a-z]*\n?/i, '').replace(/```\s*$/, '');
    ed.value = code; try { localStorage.setItem('mc-code', code); } catch {}
    run();
  } catch (e) { $('#log').textContent = e.code === 'not_granted' ? 'Claude no está disponible en esta vista.' : 'No se pudo: ' + (e.message || e.code); $('#log').className = 'err'; if (e.code === 'not_granted') $('#askbox').hidden = true; }
  btn.disabled = false; btn.textContent = 'Pedir a Claude';
});

// ================= Exportar =================
let downloads = null;
(async () => { try { downloads = await window.claude?.use?.('downloads'); } catch {} $('#dlnote').textContent = downloads ? '' : 'La descarga no está disponible en esta vista; abre la página en claude.ai.'; })();
function cmd() { const n = ($('#fname').value || 'construccion').replace(/[^\w\-]+/g, '_'); return { n, text: `//schem load ${n}\n//paste -a` }; }
$('#fname').addEventListener('input', () => { $('#cmd').textContent = cmd().text; });
$('#export').addEventListener('click', async () => {
  if (!S) return; const st = $('#xstatus');
  if (!downloads) { st.textContent = 'La descarga no está disponible aquí.'; return; }
  const { n } = cmd(), version = +$('#fmt').value, dataVersion = +$('#dv').value;
  try {
    S.name = n;
    const gz = MC.exportSchem(S, { version, dataVersion });
    const z = MC.zip([{ name: n + '.schem', data: gz }]);
    await downloads.save({ filename: n + '.zip', data: z });
    st.textContent = `Guardado ${n}.zip (${(gz.length / 1024).toFixed(1)} KB). Descomprímelo y pon ${n}.schem en la carpeta de schematics de WorldEdit.`;
  } catch (e) { st.textContent = e.code === 'declined' ? 'Descarga cancelada.' : 'No se pudo guardar: ' + (e.message || e.code); }
});
$('#copy').addEventListener('click', async () => { try { await navigator.clipboard.writeText(cmd().text); $('#copy').textContent = 'Copiado'; setTimeout(() => ($('#copy').textContent = 'Copiar'), 1500); } catch { $('#copy').textContent = 'Selecciónalo y copia'; } });

// ================= Pestañas =================
function tab(name) { document.querySelectorAll('[role=tab]').forEach(b => b.setAttribute('aria-selected', b.dataset.t === name)); document.querySelectorAll('.pane').forEach(p => (p.hidden = p.id !== 'p-' + name)); }
document.querySelectorAll('[role=tab]').forEach(b => b.addEventListener('click', () => tab(b.dataset.t)));
tab('codigo');
$('#cmd').textContent = cmd().text;
run();
}
