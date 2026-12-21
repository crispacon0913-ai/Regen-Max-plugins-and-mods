package dev.lobbyscan;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Escaneo repartido entre ticks (unos ms por tick) para que el juego no se congele:
 * 1) busca el volumen que ocupan los bloques que no son aire, 2) copia los bloques,
 * 3) escribe el archivo en otro hilo.
 */
final class ScanJob {
	private static final long BUDGET_NS = 12_000_000L;

	private final int minX, minY, minZ, maxX, maxY, maxZ;
	private final int cx0, cz0, cx1, cz1;
	final String name;
	private final Path file;
	private int phase = 0; // 0 = límites, 1 = copia, 2 = escribiendo, 3 = terminado
	private int cx, cz;
	private int bx0 = Integer.MAX_VALUE, by0 = Integer.MAX_VALUE, bz0 = Integer.MAX_VALUE;
	private int bx1 = Integer.MIN_VALUE, by1 = Integer.MIN_VALUE, bz1 = Integer.MIN_VALUE;
	private int unloadedChunks = 0;
	private Capture cap;
	private final Map<BlockState, Integer> ids = new IdentityHashMap<>();
	private int lastPct = -1;

	ScanJob(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, String name, Path file) {
		this.minX = minX; this.minY = minY; this.minZ = minZ; this.maxX = maxX; this.maxY = maxY; this.maxZ = maxZ;
		this.name = name; this.file = file;
		cx0 = minX >> 4; cz0 = minZ >> 4; cx1 = maxX >> 4; cz1 = maxZ >> 4;
		cx = cx0; cz = cz0;
	}

	boolean done() { return phase >= 2; }

	/** Avanza el trabajo. Devuelve false si terminó o falló. */
	boolean tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) { say(mc, "§cEscaneo cancelado: saliste del mundo."); phase = 3; return false; }
		long start = System.nanoTime();
		while (System.nanoTime() - start < BUDGET_NS) {
			if (cx > cx1) {
				if (phase == 0) { if (!startCopy(mc)) return false; }
				else { finishAsync(mc); return false; }
				continue;
			}
			doChunk(level, cx, cz);
			if (++cz > cz1) { cz = cz0; cx++; }
		}
		int total = (cx1 - cx0 + 1) * (cz1 - cz0 + 1);
		int pct = (int) (100L * ((cx - cx0) * (cz1 - cz0 + 1) + (cz - cz0)) / Math.max(1, total));
		if (pct != lastPct && mc.player != null) {
			lastPct = pct;
			mc.player.sendOverlayMessage(Component.literal("§b[LobbyScan]§r " + (phase == 0 ? "Midiendo" : "Copiando") + " " + pct + "%"));
		}
		return true;
	}

	private void doChunk(ClientLevel level, int cx, int cz) {
		if (!level.getChunkSource().hasChunk(cx, cz)) { if (phase == 0) unloadedChunks++; return; }
		LevelChunk chunk = level.getChunk(cx, cz);
		LevelChunkSection[] sections = chunk.getSections();
		int xa = Math.max(minX, cx << 4), xb = Math.min(maxX, (cx << 4) + 15);
		int za = Math.max(minZ, cz << 4), zb = Math.min(maxZ, (cz << 4) + 15);
		int ya0 = phase == 0 ? minY : by0, yb0 = phase == 0 ? maxY : by1;
		if (phase == 1) { xa = Math.max(xa, bx0); xb = Math.min(xb, bx1); za = Math.max(za, bz0); zb = Math.min(zb, bz1); if (xa > xb || za > zb) return; }
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection s = sections[i];
			if (s == null || s.hasOnlyAir()) continue;
			int sy = level.getSectionYFromSectionIndex(i) << 4;
			int ya = Math.max(ya0, sy), yb = Math.min(yb0, sy + 15);
			if (ya > yb) continue;
			for (int y = ya; y <= yb; y++) for (int z = za; z <= zb; z++) for (int x = xa; x <= xb; x++) {
				BlockState st = s.getBlockState(x & 15, y & 15, z & 15);
				if (st.isAir()) continue;
				if (phase == 0) {
					if (x < bx0) bx0 = x; if (x > bx1) bx1 = x;
					if (y < by0) by0 = y; if (y > by1) by1 = y;
					if (z < bz0) bz0 = z; if (z > bz1) bz1 = z;
				} else {
					Integer id = ids.get(st);
					if (id == null) { id = cap.addPalette(LobbyScanClient.stateString(st)); ids.put(st, id); }
					cap.set(x - bx0, y - by0, z - bz0, id);
				}
			}
		}
	}

	private boolean startCopy(Minecraft mc) {
		if (bx1 < bx0) {
			say(mc, "§cNo encontré bloques. Acércate con la cámara para que se carguen los chunks.");
			phase = 3; return false;
		}
		int w = bx1 - bx0 + 1, h = by1 - by0 + 1, l = bz1 - bz0 + 1;
		long vol = (long) w * h * l;
		Runtime rt = Runtime.getRuntime();
		long free = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory());
		if (w > Capture.MAX_AXIS || l > Capture.MAX_AXIS || vol > Integer.MAX_VALUE - 16 || vol * 2 > free * 0.6) {
			say(mc, "§cLa zona ocupa " + w + " x " + h + " x " + l + " bloques y no cabe en la RAM de Minecraft ("
				+ (free >> 20) + " MB libres, necesita ~" + ((vol * 2) >> 20) + " MB). Baja el radio o dale más RAM al juego.");
			phase = 3; return false;
		}
		cap = new Capture(bx0, by0, bz0, w, h, l);
		phase = 1; cx = Math.max(cx0, bx0 >> 4); cz = cz0;
		return true;
	}

	private void finishAsync(Minecraft mc) {
		phase = 2;
		final Capture c = cap;
		final int unloaded = unloadedChunks;
		final int dv = net.minecraft.SharedConstants.WORLD_VERSION;
		Thread t = new Thread(() -> {
			String err = null;
			try {
				Files.createDirectories(file.getParent());
				try (OutputStream os = Files.newOutputStream(file)) { c.writeSchem(os, dv, name); }
			} catch (Throwable e) { err = String.valueOf(e.getMessage()); }
			final String fe = err;
			mc.execute(() -> {
				phase = 3;
				if (fe != null) { say(mc, "§cNo se pudo guardar: " + fe); return; }
				long kb = 0; try { kb = Files.size(file) >> 10; } catch (Exception ignored) {}
				say(mc, "Guardado §a" + file.getFileName() + "§r (" + c.width + " x " + c.height + " x " + c.length + ", "
					+ c.nonAir() + " bloques, " + kb + " KB)");
				say(mc, "Carpeta: " + file.getParent().toAbsolutePath());
				if (unloaded > 0) say(mc, "§eAviso:§r " + unloaded + " chunks no estaban cargados y quedaron vacíos.");
				LobbyScanClient.paletteSummary(mc, c);
			});
		}, "LobbyScan-writer");
		t.setDaemon(true);
		t.start();
	}

	static void say(Minecraft mc, String s) {
		if (mc.player != null) mc.player.sendSystemMessage(Component.literal("§b[LobbyScan]§r " + s));
	}
}
