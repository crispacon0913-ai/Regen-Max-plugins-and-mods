package dev.lobbyscan;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;

/**
 * Una captura: caja W x H x L guardada como paleta + índices (2 bytes por bloque).
 * Orden de índices igual que Sponge: (y * L + z) * W + x. El índice 0 es siempre aire.
 */
public final class Capture {
	public static final int MAX_AXIS = 32767; // Width/Height/Length son "short" en el formato
	public final int width, height, length;
	public final int originX, originY, originZ;
	public final List<String> palette = new ArrayList<>();
	public final char[] blocks;
	private long[] counts = new long[64];

	public Capture(int ox, int oy, int oz, int w, int h, int l) {
		originX = ox; originY = oy; originZ = oz; width = w; height = h; length = l;
		blocks = new char[Math.toIntExact((long) w * h * l)];
		palette.add("minecraft:air");
	}

	/** Añade un estado a la paleta (el llamador cachea el id). */
	public int addPalette(String state) {
		int id = palette.size();
		if (id > 65535) throw new IllegalStateException("Demasiados estados de bloque distintos");
		palette.add(state);
		if (id >= counts.length) counts = java.util.Arrays.copyOf(counts, counts.length * 2);
		return id;
	}

	public void set(int x, int y, int z, int id) {
		blocks[(y * length + z) * width + x] = (char) id;
		counts[id]++;
	}

	public long count(int id) { return id < counts.length ? counts[id] : 0; }

	public long nonAir() {
		long n = 0;
		for (int i = 1; i < palette.size(); i++) n += count(i);
		return n;
	}

	private static int varintLen(int v) { return v < 0x80 ? 1 : v < 0x4000 ? 2 : 3; }

	/**
	 * Escribe un Sponge Schematic v3 (.schem) en streaming, sin copiar todo a memoria.
	 * Lo abren WorldEdit 7.3+, Amulet, el visor 3D web, etc.
	 */
	public void writeSchem(OutputStream raw, int dataVersion, String name) throws IOException {
		long dataLen = 0;
		for (char c : blocks) dataLen += varintLen(c);
		if (dataLen > Integer.MAX_VALUE - 16) throw new IOException("Captura demasiado grande para un .schem");
		final int len = (int) dataLen;

		Nbt.Compound paletteTag = new Nbt.Compound();
		for (int i = 0; i < palette.size(); i++) paletteTag.putInt(palette.get(i), i);

		Nbt.Tag data = new Nbt.Tag() {
			public byte id() { return 7; }
			public void write(DataOutputStream o) throws IOException {
				o.writeInt(len);
				for (char c : blocks) {
					int v = c;
					while ((v & ~0x7F) != 0) { o.write((v & 0x7F) | 0x80); v >>>= 7; }
					o.write(v);
				}
			}
		};

		Nbt.Compound blocksTag = new Nbt.Compound()
			.put("Palette", paletteTag)
			.put("Data", data)
			.put("BlockEntities", new Nbt.ListTag((byte) 10));

		Nbt.Compound meta = new Nbt.Compound()
			.putString("Name", name)
			.putString("Author", "LobbyScan")
			.put("Date", new Nbt.IntTag((int) (System.currentTimeMillis() / 1000L)))
			.put("OriginalX", new Nbt.IntTag(originX))
			.put("OriginalY", new Nbt.IntTag(originY))
			.put("OriginalZ", new Nbt.IntTag(originZ));

		Nbt.Compound schem = new Nbt.Compound()
			.putInt("Version", 3)
			.putInt("DataVersion", dataVersion)
			.put("Metadata", meta)
			.putShort("Width", width)
			.putShort("Height", height)
			.putShort("Length", length)
			.put("Offset", new Nbt.IntArrayTag(new int[]{0, 0, 0}))
			.put("Blocks", blocksTag);

		try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(raw, 1 << 16), 1 << 16))) {
			o.writeByte(10); o.writeUTF("");
			new Nbt.Compound().put("Schematic", schem).write(o);
		}
	}
}
