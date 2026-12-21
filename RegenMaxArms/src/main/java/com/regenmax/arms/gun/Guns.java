package com.regenmax.arms.gun;

import static com.regenmax.arms.gun.AttachmentType.*;
import static com.regenmax.arms.gun.FireMode.*;

import com.regenmax.arms.gun.GunStats.GunCategory;
import java.util.List;

/** Definición de todas las armas del mod. Ajusta aquí el balance. */
public final class Guns {
	public static final GunStats P9 = new GunStats("p9", GunCategory.PISTOL, AmmoType.NINE_MM,
		5.0F, 420, 15, 30, 2.0F, 0.55F, 2.4F, 0.9F, 45F, 1, 4, 0.9F, 1.8F, 0.88F, false,
		List.of(SEMI), GunStats.set(RED_DOT, SUPPRESSOR, COMPENSATOR, EXTENDED_MAG));

	public static final GunStats VX9 = new GunStats("vx9", GunCategory.SMG, AmmoType.NINE_MM,
		4.5F, 850, 30, 38, 2.6F, 0.75F, 0.95F, 0.7F, 50F, 1, 5, 0.85F, 1.6F, 0.85F, false,
		List.of(AUTO, BURST, SEMI), GunStats.set(RED_DOT, HOLO, SUPPRESSOR, COMPENSATOR, VERTICAL_GRIP, ANGLED_GRIP, EXTENDED_MAG));

	public static final GunStats XR4 = new GunStats("xr4", GunCategory.RIFLE, AmmoType.FIVE_56,
		6.0F, 740, 30, 46, 3.0F, 0.3F, 1.25F, 0.75F, 110F, 1, 6, 0.7F, 1.8F, 0.82F, false,
		List.of(AUTO, BURST, SEMI), GunStats.set(RED_DOT, HOLO, ACOG, SUPPRESSOR, COMPENSATOR, VERTICAL_GRIP, ANGLED_GRIP, EXTENDED_MAG));

	public static final GunStats K47 = new GunStats("k47", GunCategory.RIFLE, AmmoType.SEVEN_62,
		7.5F, 600, 30, 52, 3.4F, 0.45F, 1.9F, 1.15F, 100F, 1, 6, 0.68F, 1.8F, 0.82F, false,
		List.of(AUTO, SEMI), GunStats.set(RED_DOT, HOLO, ACOG, SUPPRESSOR, COMPENSATOR, VERTICAL_GRIP, ANGLED_GRIP, EXTENDED_MAG));

	public static final GunStats LM556 = new GunStats("lm556", GunCategory.LMG, AmmoType.FIVE_56,
		6.0F, 700, 100, 110, 4.2F, 0.7F, 1.1F, 1.0F, 110F, 1, 9, 0.5F, 1.7F, 0.82F, false,
		List.of(AUTO), GunStats.set(RED_DOT, HOLO, ACOG, SUPPRESSOR, COMPENSATOR, VERTICAL_GRIP, ANGLED_GRIP));

	public static final GunStats SR338 = new GunStats("sr338", GunCategory.SNIPER, AmmoType.THREE_38,
		24.0F, 45, 5, 64, 9.0F, 0.0F, 7.0F, 1.0F, 300F, 1, 9, 0.45F, 2.5F, 0.8F, true,
		List.of(SEMI), GunStats.set(RED_DOT, HOLO, ACOG, SNIPER_SCOPE, SUPPRESSOR, EXTENDED_MAG));

	public static final GunStats S12 = new GunStats("s12", GunCategory.SHOTGUN, AmmoType.TWELVE_GAUGE,
		2.7F, 70, 6, 0, 6.0F, 4.5F, 5.5F, 1.4F, 16F, 9, 5, 0.75F, 1.4F, 0.88F, true,
		List.of(SEMI), GunStats.set(RED_DOT, HOLO, VERTICAL_GRIP, EXTENDED_MAG));

	public static final List<GunStats> ALL = List.of(P9, VX9, XR4, K47, LM556, SR338, S12);

	private Guns() {
	}
}
