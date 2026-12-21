package com.regenmax.arms.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import org.lwjgl.glfw.GLFW;

/** Prueba visual: crea un mundo, equipa armas y toma capturas de cada mecánica. */
public class ArmsClientTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			sp.getConnection().waitForChunksRender();
			var server = sp.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamemode survival @a");
			server.runCommand("fill ~-6 ~-1 ~-30 ~6 ~-1 ~6 minecraft:smooth_stone");
			server.runCommand("fill ~-6 ~ ~-30 ~6 ~6 ~6 minecraft:air");
			server.runCommand("fill ~-6 ~ ~-24 ~6 ~4 ~-24 minecraft:stone_bricks");
			server.runCommand("fill ~-1 ~ ~-24 ~1 ~2 ~-24 minecraft:glass");
			server.runCommand("summon minecraft:zombie ~3 ~ ~-12 {NoAI:1b,PersistenceRequired:1b}");
			server.runCommand("summon minecraft:husk ~-3 ~ ~-16 {NoAI:1b,PersistenceRequired:1b}");
			server.runCommand("give @p regenmaxarms:xr4[regenmaxarms:ammo=30]");
			server.runCommand("give @p regenmaxarms:ammo_556 64");
			server.runCommand("give @p regenmaxarms:red_dot");
			server.runCommand("give @p regenmaxarms:compensator");
			ctx.waitTicks(20);
			ctx.getInput().lookAt(180.0F, 2.0F);
			ctx.waitTicks(20);
			ctx.takeScreenshot("01_hip_xr4");

			// Prueba funcional: daño a un objetivo delante
			server.runCommand("summon minecraft:pig ~ ~ ~-7 {NoAI:1b,Tags:[\"target\"],Health:100f,attributes:[{id:\"minecraft:max_health\",base:100}]}");
			ctx.waitTicks(10);
			ctx.getInput().lookAt(180.0F, 9.0F);
			ctx.waitTicks(5);
			float before = server.computeOnServer(srv -> {
				var e = srv.overworld().getEntities(net.minecraft.world.entity.EntityTypes.PIG, x -> x.entityTags().contains("target"));
				return e.isEmpty() ? -1F : e.get(0).getHealth();
			});
			ctx.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
			ctx.waitTicks(8);
			ctx.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
			ctx.waitTicks(5);
			float after = server.computeOnServer(srv -> {
				var e = srv.overworld().getEntities(net.minecraft.world.entity.EntityTypes.PIG, x -> x.entityTags().contains("target"));
				return e.isEmpty() ? -1F : e.get(0).getHealth();
			});
			int ammoLeft = ctx.computeOnClient(mc -> com.regenmax.arms.gun.GunItem.getAmmo(mc.player.getMainHandItem()));
			System.out.println("REGENMAX-TEST damage: before=" + before + " after=" + after + " ammo=" + ammoLeft);
			server.runCommand("kill @e[tag=target]");
			// Granada de fragmentación contra otro objetivo
			server.runCommand("summon minecraft:pig ~ ~ ~-6 {NoAI:1b,Tags:[\"target2\"]}");
			server.runCommand("summon regenmaxarms:grenade ~ ~0.5 ~-5.5");
			ctx.waitTicks(80);
			boolean pigDead = server.computeOnServer(srv -> srv.overworld().getEntities(net.minecraft.world.entity.EntityTypes.PIG, x -> x.entityTags().contains("target2")).isEmpty());
			System.out.println("REGENMAX-TEST frag killed pig: " + pigDead);
			server.runCommand("give @p regenmaxarms:xr4[regenmaxarms:ammo=30]");
			ctx.getInput().lookAt(180.0F, 2.0F);
			ctx.waitTicks(5);

			ctx.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(15);
			ctx.takeScreenshot("02_ads_irons");
			ctx.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);

			// Disparo automático
			ctx.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
			ctx.waitTicks(6);
			ctx.takeScreenshot("03_firing");
			ctx.waitTicks(10);
			ctx.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
			ctx.waitTicks(3);
			ctx.takeScreenshot("04_after_burst");

			// Recarga
			ctx.getInput().pressKey(GLFW.GLFW_KEY_R);
			ctx.waitTicks(20);
			ctx.takeScreenshot("05_reloading");
			ctx.waitTicks(40);

			// Aditamentos con equipamiento completo vía /give
			server.runCommand("clear @p regenmaxarms:xr4");
			server.runCommand("give @p regenmaxarms:xr4[regenmaxarms:ammo=45,regenmaxarms:attachments={scope:\"holo_sight\",muzzle:\"suppressor\",grip:\"vertical_grip\",magazine:\"extended_mag\"},minecraft:custom_model_data={strings:[\"holo_sight\",\"suppressor\",\"vertical_grip\",\"extended_mag\"]}]");
			ctx.waitTicks(10);
			ctx.takeScreenshot("06_hip_attachments");
			ctx.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(15);
			ctx.takeScreenshot("07_ads_holo");
			ctx.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);

			// Vista lateral en tercera persona: mobs sosteniendo armas
			server.runCommand("summon minecraft:armor_stand ~-1.2 ~ ~-3.5 {ShowArms:1b,NoBasePlate:1b,Rotation:[90f,0f],Pose:{RightArm:[-90f,0f,0f]},Tags:[\"t1\"]}");
			server.runCommand("summon minecraft:armor_stand ~1.2 ~ ~-3.5 {ShowArms:1b,NoBasePlate:1b,Rotation:[90f,0f],Pose:{RightArm:[-90f,0f,0f]},Tags:[\"t2\"]}");
			server.runCommand("item replace entity @e[tag=t1] weapon.mainhand with regenmaxarms:xr4");
			server.runCommand("item replace entity @e[tag=t2] weapon.mainhand with regenmaxarms:sr338");
			server.runCommand("clear @p");
			ctx.waitTicks(10);
			ctx.getInput().lookAt(180.0F, 15.0F);
			ctx.waitTicks(10);
			ctx.takeScreenshot("08_side_view");
			server.runCommand("kill @e[type=minecraft:armor_stand]");
			ctx.getInput().lookAt(180.0F, 2.0F);

			// Pistola apuntando
			server.runCommand("give @p regenmaxarms:p9[regenmaxarms:ammo=15]");
			ctx.waitTicks(10);
			ctx.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(12);
			ctx.takeScreenshot("09_ads_p9");
			ctx.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);

			String[] guns = {"vx9", "sr338"};
			for (String gun : guns) {
				server.runCommand("clear @p");
				server.runCommand("give @p regenmaxarms:" + gun + "[regenmaxarms:ammo=5]");
				ctx.waitTicks(12);
				ctx.takeScreenshot("10_hip_" + gun);
			}
			// Francotirador con mira 8x
			server.runCommand("clear @p");
			server.runCommand("give @p regenmaxarms:sr338[regenmaxarms:ammo=5,regenmaxarms:attachments={scope:\"scope_8x\"},minecraft:custom_model_data={strings:[\"scope_8x\",\"\",\"\",\"\"]}]");
			ctx.waitTicks(10);
			ctx.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(20);
			ctx.takeScreenshot("11_scope_8x");
			ctx.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);

			// Tercera persona
			server.runCommand("clear @p");
			server.runCommand("give @p regenmaxarms:k47[regenmaxarms:ammo=30,regenmaxarms:attachments={scope:\"red_dot\"},minecraft:custom_model_data={strings:[\"red_dot\",\"\",\"\",\"\"]}]");
			ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); mc.options.fov().set(35); });
			ctx.waitTicks(15);
			ctx.takeScreenshot("12_third_person");
			ctx.getInput().holdMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);
			ctx.takeScreenshot("13_third_person_aim");
			ctx.getInput().releaseMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);

			// Deslizamiento (tercera persona de frente para ver la animación)
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().lookAt(0.0F, 10.0F);
			ctx.getInput().holdKey(o -> o.keyUp);
			ctx.getInput().holdKey(o -> o.keySprint);
			ctx.waitTicks(12);
			ctx.getInput().holdKey(o -> o.keyShift);
			ctx.waitTicks(4);
			ctx.takeScreenshot("14_slide");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().releaseKey(o -> o.keyShift);
			ctx.waitTicks(15);
			ctx.getInput().lookAt(180.0F, 5.0F);
			ctx.getInput().holdKey(o -> o.keyShift);
			ctx.waitTicks(4);
			ctx.takeScreenshot("14b_slide_first_person");
			ctx.getInput().releaseKey(o -> o.keyUp);
			ctx.getInput().releaseKey(o -> o.keySprint);
			ctx.getInput().releaseKey(o -> o.keyShift);
			ctx.waitTicks(20);

			// Granadas
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().lookAt(180.0F, 5.0F);
			server.runCommand("clear @p");
			server.runCommand("give @p regenmaxarms:smoke_grenade 4");
			ctx.waitTicks(5);
			ctx.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(90);
			ctx.takeScreenshot("15_smoke");

			// Inventario con todos los objetos
			server.runCommand("clear @p");
			for (String id : new String[]{"p9", "vx9", "xr4", "k47", "lm556", "sr338", "s12", "red_dot", "holo_sight", "acog_4x", "scope_8x",
				"suppressor", "compensator", "vertical_grip", "angled_grip", "extended_mag", "frag_grenade", "smoke_grenade", "flashbang",
				"ammo_9mm", "ammo_556", "ammo_762", "ammo_338", "ammo_12g", "gun_parts"}) {
				server.runCommand("give @p regenmaxarms:" + id);
			}
			ctx.waitTicks(10);
			ctx.getInput().pressKey(o -> o.keyInventory);
			ctx.waitTicks(10);
			ctx.takeScreenshot("16_inventory");
			ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
			ctx.waitTicks(5);
		}
	}
}
