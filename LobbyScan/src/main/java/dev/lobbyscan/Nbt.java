package dev.lobbyscan;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * NBT mínimo y sin dependencias de Minecraft, solo para escribir archivos .schem.
 * Así el formato no se rompe cuando Mojang cambia sus clases internas.
 */
public final class Nbt {
	private Nbt() {}

	public interface Tag { byte id(); void write(DataOutputStream out) throws IOException; }

	public record IntTag(int v) implements Tag {
		public byte id() { return 3; }
		public void write(DataOutputStream o) throws IOException { o.writeInt(v); }
	}
	public record ShortTag(short v) implements Tag {
		public byte id() { return 2; }
		public void write(DataOutputStream o) throws IOException { o.writeShort(v); }
	}
	public record StringTag(String v) implements Tag {
		public byte id() { return 8; }
		public void write(DataOutputStream o) throws IOException { o.writeUTF(v); }
	}
	public record ByteArrayTag(byte[] v) implements Tag {
		public byte id() { return 7; }
		public void write(DataOutputStream o) throws IOException { o.writeInt(v.length); o.write(v); }
	}
	public record IntArrayTag(int[] v) implements Tag {
		public byte id() { return 11; }
		public void write(DataOutputStream o) throws IOException { o.writeInt(v.length); for (int i : v) o.writeInt(i); }
	}
	public static final class ListTag implements Tag {
		public final byte elementType; public final List<Tag> items = new ArrayList<>();
		public ListTag(byte elementType) { this.elementType = elementType; }
		public byte id() { return 9; }
		public void write(DataOutputStream o) throws IOException {
			o.writeByte(items.isEmpty() ? 0 : elementType); o.writeInt(items.size());
			for (Tag t : items) t.write(o);
		}
	}
	public static final class Compound implements Tag {
		public final Map<String, Tag> map = new LinkedHashMap<>();
		public byte id() { return 10; }
		public Compound put(String k, Tag t) { map.put(k, t); return this; }
		public Compound putInt(String k, int v) { return put(k, new IntTag(v)); }
		public Compound putShort(String k, int v) { return put(k, new ShortTag((short) v)); }
		public Compound putString(String k, String v) { return put(k, new StringTag(v)); }
		public void write(DataOutputStream o) throws IOException {
			for (Map.Entry<String, Tag> e : map.entrySet()) {
				o.writeByte(e.getValue().id()); o.writeUTF(e.getKey()); e.getValue().write(o);
			}
			o.writeByte(0);
		}
	}

	/** Escribe un compound raíz con nombre vacío, comprimido con gzip (lo que espera WorldEdit). */
	public static void writeGzipped(Compound root, OutputStream raw) throws IOException {
		try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(raw))) {
			o.writeByte(10); o.writeUTF(""); root.write(o);
		}
	}
}
