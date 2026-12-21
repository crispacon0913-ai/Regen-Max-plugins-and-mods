package com.regenmax.arms.client.render;

import java.util.HashMap;
import java.util.Map;

/**
 * GENERADO por tools/gen_assets.py, no editar a mano.
 * Posiciones del arma en primera persona (bloques, espacio de cámara) desde la cadera y apuntando con cada mira.
 */
public final class GunModelData {
	private static final Map<String, float[]> HIP = new HashMap<>();
	private static final Map<String, float[]> ADS = new HashMap<>();
	private static final float[] DEFAULT = {0.2F, -0.2F, -0.4F};

	static {
		HIP.put("p9", new float[]{0.2000F, -0.2000F, -0.5200F});
		HIP.put("vx9", new float[]{0.2000F, -0.2300F, -0.5800F});
		HIP.put("xr4", new float[]{0.2000F, -0.2500F, -0.4800F});
		HIP.put("k47", new float[]{0.2000F, -0.2500F, -0.4800F});
		HIP.put("lm556", new float[]{0.2100F, -0.2700F, -0.4600F});
		HIP.put("sr338", new float[]{0.2000F, -0.2500F, -0.4600F});
		HIP.put("s12", new float[]{0.2000F, -0.2500F, -0.4800F});
		ADS.put("p9|", new float[]{-0.0000F, -0.1051F, -0.2637F});
		ADS.put("p9|red_dot", new float[]{-0.0000F, -0.1354F, -0.2424F});
		ADS.put("vx9|", new float[]{-0.0000F, -0.1187F, -0.2590F});
		ADS.put("vx9|red_dot", new float[]{-0.0000F, -0.1456F, -0.1891F});
		ADS.put("vx9|holo_sight", new float[]{-0.0000F, -0.1466F, -0.1791F});
		ADS.put("xr4|", new float[]{-0.0000F, -0.1368F, -0.2400F});
		ADS.put("xr4|red_dot", new float[]{-0.0000F, -0.1491F, -0.1963F});
		ADS.put("xr4|holo_sight", new float[]{-0.0000F, -0.1501F, -0.1858F});
		ADS.put("xr4|acog_4x", new float[]{-0.0000F, -0.1530F, -0.1456F});
		ADS.put("k47|", new float[]{-0.0000F, -0.1121F, -0.0262F});
		ADS.put("k47|red_dot", new float[]{-0.0000F, -0.1330F, -0.1916F});
		ADS.put("k47|holo_sight", new float[]{-0.0000F, -0.1340F, -0.1810F});
		ADS.put("k47|acog_4x", new float[]{-0.0000F, -0.1368F, -0.1409F});
		ADS.put("lm556|", new float[]{-0.0000F, -0.1416F, -0.2143F});
		ADS.put("lm556|red_dot", new float[]{-0.0000F, -0.1663F, -0.1678F});
		ADS.put("lm556|holo_sight", new float[]{-0.0000F, -0.1672F, -0.1573F});
		ADS.put("lm556|acog_4x", new float[]{-0.0000F, -0.1701F, -0.1171F});
		ADS.put("sr338|", new float[]{-0.0000F, -0.1273F, -0.2319F});
		ADS.put("sr338|red_dot", new float[]{-0.0000F, -0.1444F, -0.1669F});
		ADS.put("sr338|holo_sight", new float[]{-0.0000F, -0.1453F, -0.1559F});
		ADS.put("sr338|acog_4x", new float[]{-0.0000F, -0.1480F, -0.1128F});
		ADS.put("sr338|scope_8x", new float[]{-0.0000F, -0.1534F, -0.2012F});
		ADS.put("s12|", new float[]{-0.0000F, -0.1026F, -0.2067F});
		ADS.put("s12|red_dot", new float[]{-0.0000F, -0.1282F, -0.1678F});
		ADS.put("s12|holo_sight", new float[]{-0.0000F, -0.1292F, -0.1573F});
	}

	public static float[] hip(String gun) {
		return HIP.getOrDefault(gun, DEFAULT);
	}

	public static float[] ads(String gun, String scope) {
		float[] v = ADS.get(gun + "|" + scope);
		return v != null ? v : ADS.getOrDefault(gun + "|", DEFAULT);
	}

	private GunModelData() {
	}
}
