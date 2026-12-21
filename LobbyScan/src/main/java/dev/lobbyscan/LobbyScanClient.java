package dev.lobbyscan;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * LobbyScan: escanea lo que tu cliente ya tiene cargado alrededor de la cámara (funciona con
 * Freecam) y lo guarda como .schem en .minecraft/lobbyscan/. No envía nada al servidor.
 */
public class LobbyScanClient implements ClientModInitializer {
	public static final int MAX_RADIUS = 4096;
	private static BlockPos pos1, pos2;
	private static boolean showBox = true;
	private static int tick;
	private static ScanJob job;

	public static Path folder() { return FabricLoader.getInstance().getGameDir().resolve("lobbyscan"); }

	@Override
	public void onInitializeClient() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
			literal("lscan")
				.then(argument("radio", IntegerArgumentType.integer(1, MAX_RADIUS))
					.executes(c -> radius(c, IntegerArgumentType.getInteger(c, "radio"), null))
					.then(argument("nombre", StringArgumentType.word())
						.executes(c -> radius(c, IntegerArgumentType.getInteger(c, "radio"), StringArgumentType.getString(c, "nombre")))))
				.then(literal("pos1").executes(c -> setPos(c, 1)))
				.then(literal("pos2").executes(c -> setPos(c, 2)))
				.then(literal("guardar")
					.executes(c -> saveSelection(c, null))
					.then(argument("nombre", StringArgumentType.word())
						.executes(c -> saveSelection(c, StringArgumentType.getString(c, "nombre")))))
				.then(literal("cancelar").executes(c -> { job = null; c.getSource().sendFeedback(msg("Escaneo cancelado.")); return 1; }))
				.then(literal("caja").executes(c -> { showBox = !showBox; c.getSource().sendFeedback(msg("Caja visible: " + (showBox ? "sí" : "no"))); return 1; }))
				.then(literal("borrar").executes(c -> { pos1 = pos2 = null; c.getSource().sendFeedback(msg("Selección borrada.")); return 1; }))
				.then(literal("carpeta").executes(c -> { c.getSource().sendFeedback(msg("Los archivos se guardan en: " + folder().toAbsolutePath())); return 1; }))
		));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (job != null && !job.tick(mc)) job = null;
			drawBox(mc);
		});
	}

	private static Component msg(String s) { return Component.literal("§b[LobbyScan]§r " + s); }

	private static BlockPos cameraPos() {
		Minecraft mc = Minecraft.getInstance();
		Entity cam = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
		return cam.blockPosition();
	}

	private static String autoName() {
		Minecraft mc = Minecraft.getInstance();
		String server = mc.getCurrentServer() != null ? mc.getCurrentServer().ip : "local";
		return server.replaceAll("[^A-Za-z0-9]+", "-") + "_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
	}

	/** /lscan <radio> [nombre]: todo lo cargado en ese radio alrededor de la cámara, de abajo a arriba del mundo. */
	private static int radius(CommandContext<FabricClientCommandSource> c, int r, String name) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return 0;
		BlockPos p = cameraPos();
		pos1 = new BlockPos(p.getX() - r, level.getMinY(), p.getZ() - r);
		pos2 = new BlockPos(p.getX() + r, level.getMaxY(), p.getZ() + r);
		return start(c, name);
	}

	private static int saveSelection(CommandContext<FabricClientCommandSource> c, String name) {
		if (pos1 == null || pos2 == null) {
			c.getSource().sendError(msg("Falta pos1 o pos2. O usa directamente /lscan <radio>."));
			return 0;
		}
		return start(c, name);
	}

	private static int start(CommandContext<FabricClientCommandSource> c, String name) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return 0;
		if (job != null) { c.getSource().sendError(msg("Ya hay un escaneo en marcha (/lscan cancelar).")); return 0; }
		int minX = Math.min(pos1.getX(), pos2.getX()), maxX = Math.max(pos1.getX(), pos2.getX());
		int minZ = Math.min(pos1.getZ(), pos2.getZ()), maxZ = Math.max(pos1.getZ(), pos2.getZ());
		int minY = Math.max(Math.min(pos1.getY(), pos2.getY()), level.getMinY());
		int maxY = Math.min(Math.max(pos1.getY(), pos2.getY()), level.getMaxY());
		if (minY > maxY) { c.getSource().sendError(msg("La selección está fuera del mundo.")); return 0; }
		if (maxX - minX + 1 > Capture.MAX_AXIS || maxZ - minZ + 1 > Capture.MAX_AXIS) {
			c.getSource().sendError(msg("Máximo " + Capture.MAX_AXIS + " bloques por lado (límite del formato .schem)."));
			return 0;
		}
		String safe = (name == null ? autoName() : name).replaceAll("[^A-Za-z0-9_\\-]", "_");
		job = new ScanJob(minX, minY, minZ, maxX, maxY, maxZ, safe, folder().resolve(safe + ".schem"));
		c.getSource().sendFeedback(msg("Escaneando " + (maxX - minX + 1) + " x " + (maxZ - minZ + 1)
			+ " bloques alrededor de la cámara... Solo se guarda lo que esté cargado."));
		return 1;
	}

	private static int setPos(CommandContext<FabricClientCommandSource> c, int which) {
		BlockPos p = cameraPos();
		if (which == 1) pos1 = p; else pos2 = p;
		c.getSource().sendFeedback(msg("pos" + which + " = " + p.getX() + " " + p.getY() + " " + p.getZ() + " (posición de la cámara)"));
		return 1;
	}

	/** Top de bloques por porcentaje, útil para comparar con las reglas de mezcla del estudio. */
	static void paletteSummary(Minecraft mc, Capture cap) {
		Map<String, Long> byBlock = new HashMap<>();
		for (int i = 1; i < cap.palette.size(); i++) {
			String s = cap.palette.get(i);
			int br = s.indexOf('[');
			byBlock.merge(br < 0 ? s : s.substring(0, br), cap.count(i), Long::sum);
		}
		long total = cap.nonAir();
		List<Map.Entry<String, Long>> list = new ArrayList<>(byBlock.entrySet());
		list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
		StringBuilder sb = new StringBuilder("Bloques principales: ");
		for (int i = 0; i < Math.min(8, list.size()); i++) {
			var e = list.get(i);
			if (i > 0) sb.append(", ");
			sb.append(e.getKey().replace("minecraft:", "")).append(' ')
				.append(String.format("%.1f%%", 100.0 * e.getValue() / Math.max(1, total)));
		}
		sb.append(" (").append(byBlock.size()).append(" tipos)");
		ScanJob.say(mc, sb.toString());
	}

	/** "minecraft:oak_stairs[facing=north,half=bottom,...]" igual que los comandos y WorldEdit. */
	static String stateString(BlockState s) {
		StringBuilder sb = new StringBuilder(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString());
		if (!s.getProperties().isEmpty()) {
			sb.append('[');
			boolean first = true;
			for (Property<?> p : s.getProperties()) {
				if (!first) sb.append(',');
				first = false;
				sb.append(p.getName()).append('=').append(valueName(s, p));
			}
			sb.append(']');
		}
		return sb.toString();
	}

	private static <T extends Comparable<T>> String valueName(BlockState s, Property<T> p) {
		return p.getName(s.getValue(p));
	}

	/** Dibuja las aristas de la selección con partículas (solo las ves tú). Desactivado en zonas enormes. */
	private static void drawBox(Minecraft mc) {
		if (!showBox || pos1 == null || pos2 == null || mc.level == null || ++tick % 10 != 0) return;
		double x0 = Math.min(pos1.getX(), pos2.getX()), x1 = Math.max(pos1.getX(), pos2.getX()) + 1;
		double y0 = Math.min(pos1.getY(), pos2.getY()), y1 = Math.max(pos1.getY(), pos2.getY()) + 1;
		double z0 = Math.min(pos1.getZ(), pos2.getZ()), z1 = Math.max(pos1.getZ(), pos2.getZ()) + 1;
		double step = Math.max(1.0, Math.max(x1 - x0, Math.max(y1 - y0, z1 - z0)) / 48.0);
		for (double t = 0; t <= 1.0001; t += step / Math.max(1, x1 - x0)) {
			double x = x0 + t * (x1 - x0);
			p(mc, x, y0, z0); p(mc, x, y1, z0); p(mc, x, y0, z1); p(mc, x, y1, z1);
		}
		for (double t = 0; t <= 1.0001; t += step / Math.max(1, y1 - y0)) {
			double y = y0 + t * (y1 - y0);
			p(mc, x0, y, z0); p(mc, x1, y, z0); p(mc, x0, y, z1); p(mc, x1, y, z1);
		}
		for (double t = 0; t <= 1.0001; t += step / Math.max(1, z1 - z0)) {
			double z = z0 + t * (z1 - z0);
			p(mc, x0, y0, z); p(mc, x1, y0, z); p(mc, x0, y1, z); p(mc, x1, y1, z);
		}
	}

	private static void p(Minecraft mc, double x, double y, double z) {
		mc.level.addParticle(ParticleTypes.END_ROD, x, y, z, 0, 0, 0);
	}
}
