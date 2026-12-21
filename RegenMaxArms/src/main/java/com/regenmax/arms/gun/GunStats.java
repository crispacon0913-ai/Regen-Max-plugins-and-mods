package com.regenmax.arms.gun;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Estadísticas base de un arma.
 *
 * @param damage        daño por proyectil (corazones x2)
 * @param rpm           disparos por minuto
 * @param magSize       capacidad del cargador
 * @param reloadTicks   ticks de recarga (20 = 1 s)
 * @param hipSpread     dispersión desde la cadera (grados)
 * @param adsSpread     dispersión apuntando (grados)
 * @param recoilV       retroceso vertical (grados por disparo)
 * @param recoilH       retroceso horizontal máximo (grados)
 * @param range         alcance efectivo (bloques). El daño cae hasta 55% al doble de este valor
 * @param pellets       proyectiles por disparo (escopetas)
 * @param adsTicks      ticks para apuntar por completo
 * @param adsMoveSpeed  multiplicador de velocidad al apuntar
 * @param headshot      multiplicador por tiro a la cabeza
 * @param adsZoom       multiplicador de FOV con miras de hierro
 * @param bolt          arma de cerrojo/bombeo (animación entre disparos)
 */
public record GunStats(
	String id,
	GunCategory category,
	AmmoType ammo,
	float damage,
	int rpm,
	int magSize,
	int reloadTicks,
	float hipSpread,
	float adsSpread,
	float recoilV,
	float recoilH,
	float range,
	int pellets,
	int adsTicks,
	float adsMoveSpeed,
	float headshot,
	float adsZoom,
	boolean bolt,
	List<FireMode> fireModes,
	Set<AttachmentType> allowed
) {
	public float ticksPerShot() {
		return 1200.0F / this.rpm;
	}

	public boolean allows(AttachmentType type) {
		return this.allowed.contains(type);
	}

	public static Set<AttachmentType> set(AttachmentType... types) {
		EnumSet<AttachmentType> set = EnumSet.noneOf(AttachmentType.class);
		set.addAll(List.of(types));
		return set;
	}

	public enum GunCategory {
		PISTOL, SMG, RIFLE, LMG, SNIPER, SHOTGUN
	}
}
