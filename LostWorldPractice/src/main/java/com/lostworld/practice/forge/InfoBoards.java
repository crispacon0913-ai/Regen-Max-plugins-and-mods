package com.lostworld.practice.forge;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.util.Text;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.entity.Display.Brightness;
import org.bukkit.entity.TextDisplay.TextAlignment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public class InfoBoards implements Listener, CommandExecutor, TabCompleter {
   private final PracticePlugin plugin;
   private final File file;
   private YamlConfiguration yaml = new YamlConfiguration();
   private final Map<String, InfoBoards.Board> boards = new LinkedHashMap<>();
   private final Map<UUID, String[]> buttons = new HashMap<>();
   private final Map<UUID, Long> lastClick = new HashMap<>();
   private final org.bukkit.NamespacedKey tag = new org.bukkit.NamespacedKey("lwpractice", "cartel");
   private int ticks;
   private static final List<String> TEMPLATES = List.of("forja", "fusion", "inventario", "recompensa", "vacio");

   public InfoBoards(PracticePlugin var1) {
      this.plugin = var1;
      this.file = new File(var1.getDataFolder(), "carteles.yml");
   }

   public void start() {
      Bukkit.getPluginManager().registerEvents(this, this.plugin);
      this.load();
      Bukkit.getScheduler().runTaskTimer(this.plugin, this::tick, 40L, 2L);
   }

   public void load() {
      this.shutdown();
      this.boards.clear();
      this.yaml = SafeFiles.load(this.plugin, this.file);
      ConfigurationSection var1 = this.yaml.getConfigurationSection("carteles");
      if (var1 != null) {
         for (String var3 : var1.getKeys(false)) {
            ConfigurationSection var4 = var1.getConfigurationSection(var3);
            if (var4 != null) {
               World var5 = Bukkit.getWorld(var4.getString("mundo", ""));
               if (var5 != null) {
                  InfoBoards.Board var6 = new InfoBoards.Board();
                  var6.id = var3;
                  var6.cfg = var4;
                  var6.at = new Location(var5, var4.getDouble("x"), var4.getDouble("y"), var4.getDouble("z"), (float)var4.getDouble("yaw"), 0.0F);
                  this.boards.put(var3.toLowerCase(Locale.ROOT), var6);
               }
            }
         }
      }
   }

   private void save() {
      SafeFiles.write(this.plugin, this.file, this.yaml.saveToString());
   }

   public void shutdown() {
      for (InfoBoards.Board var2 : this.boards.values()) {
         this.despawn(var2);
      }

      this.buttons.clear();
   }

   private static Vector right(double var0) {
      double var2 = Math.toRadians(var0);
      return new Vector(-Math.cos(var2), 0.0, -Math.sin(var2));
   }

   private static Vector forward(double var0) {
      double var2 = Math.toRadians(var0);
      return new Vector(-Math.sin(var2), 0.0, Math.cos(var2));
   }

   private Location at(InfoBoards.Board var1, double var2, double var4, double var6, double var8) {
      Vector var10 = right(var1.at.getYaw()).multiply(var2 * var8);
      Vector var11 = forward(var1.at.getYaw()).multiply(var6);
      Location var12 = var1.at.clone().add(var10).add(var11).add(0.0, var4 * var8, 0.0);
      var12.setYaw(var1.at.getYaw() + 180.0F);
      var12.setPitch(0.0F);
      return var12;
   }

   private static Color color(String var0, Color var1) {
      try {
         return Color.fromRGB(Integer.parseInt(var0.replace("#", "").trim(), 16));
      } catch (Exception var3) {
         return var1;
      }
   }

   private static Material mat(String var0, Material var1) {
      Material var2 = var0 == null ? null : Material.matchMaterial(var0);
      return var2 == null ? var1 : var2;
   }

   private void despawn(InfoBoards.Board var1) {
      for (Entity var3 : var1.entities) {
         this.buttons.remove(var3.getUniqueId());
         var3.remove(); // siempre: una entidad "no valida" (chunk sin tickear) seguia existiendo y se duplicaba
      }

      var1.entities.clear();
      var1.buttonGlass.clear();
      var1.icon = null;
   }

   private boolean alive(InfoBoards.Board var1) {
      if (var1.entities.isEmpty()) {
         return false;
      } else {
         for (Entity var3 : var1.entities) {
            if (var3.isDead()) { // isValid() da false si un trozo cae en un chunk sin tickear -> respawneaba cada segundo
               return false;
            }
         }

         return true;
      }
   }

   private void spawn(InfoBoards.Board var1) {
      this.despawn(var1);
      ConfigurationSection var2 = var1.cfg;
      World var3 = var1.at.getWorld();
      double var4 = Math.max(0.3, Math.min(3.0, var2.getDouble("tamano", 1.0)));
      List var6 = var2.getStringList("lineas");
      List var7 = var2.getMapList("botones");
      double var8 = var2.getDouble("ancho", 3.4);
      float var10 = (float)(0.42 * var2.getDouble("tamano-texto", 1.0));
      double var11 = 0.27 * var10;
      double var13 = 0.55 + var6.size() * var11 + (var7.isEmpty() ? 0.15 : 0.7);
      double var15 = var13 / 2.0;
      double var17 = -var13 / 2.0;
      double var19 = 0.0;
      double var21 = var13;
      Color var23 = color(var2.getString("color", "#ffb347"), Color.ORANGE);
      Material var24 = mat(var2.getString("acento", "ORANGE_CONCRETE"), Material.ORANGE_CONCRETE);
      Material var25 = mat(var2.getString("fondo", "BLACK_STAINED_GLASS"), Material.BLACK_STAINED_GLASS);
      int var26 = Math.max(1, Math.min(4, var2.getInt("capas-fondo", 3)));

      for (int var27 = 0; var27 < var26; var27++) {
         this.panel(var1, var3, 0.0, var19, var8, var21, var25, var27 == 0 ? var23 : null, 0.04 + var27 * 0.03, var4);
      }

      this.panel(var1, var3, 0.0, var15 - 0.03, var8, 0.06, var24, null, 0.02, var4);
      this.panel(var1, var3, 0.0, var17 + 0.03, var8, 0.06, var24, null, 0.02, var4);
      Material var46 = mat(var2.getString("icono"), null);
      if (var46 != null && var46.isItem()) {
         ItemStack var28 = new ItemStack(var46);
         var1.icon = (ItemDisplay)var3.spawn(this.at(var1, 0.0, var15 + 0.45, 0.0, var4), ItemDisplay.class, var3x -> {
            var3x.setItemStack(var28);
            var3x.setPersistent(false);
            var3x.setBillboard(Billboard.FIXED);
            var3x.setBrightness(new Brightness(15, 15));
            var3x.setInterpolationDuration(2);
            var3x.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f((float)(0.6 * var4)), new Quaternionf()));
         });
         var1.entities.add(var1.icon);
      }

      this.text(
         var1,
         var3,
         var2.getString("titulo", "<gold><bold>Cartel"),
         0.0,
         var15 - 0.42,
         0.75F * (float)var2.getDouble("tamano-titulo", 1.0),
         (int)(var8 / 0.019),
         var4
      );
      if (!var6.isEmpty()) {
         String var47 = String.join("\n", var6);
         this.text(var1, var3, var47, 0.0, var15 - 0.55 - var6.size() * var11, var10, (int)(var8 / (0.025 * var10)), var4);
      }

      int var48 = var7.size();
      double var29 = Math.min(1.8, (var8 - 0.3) / Math.max(1, var48) - 0.15);
      double var31 = 0.36;
      double var33 = var17 + 0.33;

      for (int var35 = 0; var35 < var48; var35++) {
         Map var36 = (Map)var7.get(var35);
         Object var37 = var36.get("texto");
         Object var38 = var36.get("accion");
         Object var39 = var36.get("color");
         if (var37 != null && var38 != null) {
            double var40 = (var35 - (var48 - 1) / 2.0) * (var29 + 0.15);
            Material var42 = mat(var39 == null ? null : String.valueOf(var39), Material.LIME_STAINED_GLASS);
            BlockDisplay var43 = this.panel(var1, var3, var40, var33, var29, var31, var42, Color.fromRGB(6160250), -0.02, var4);
            var1.buttonGlass.add(var43);
            this.text(var1, var3, String.valueOf(var37), var40, var33 - 0.1, 0.5F, (int)(var29 / 0.0125), var4);
            Location var44 = this.at(var1, var40, var33 - var31 / 2.0, -0.05, var4);
            Interaction var45 = (Interaction)var3.spawn(var44, Interaction.class, var6x -> {
               var6x.setInteractionWidth((float)(var29 * var4));
               var6x.setInteractionHeight((float)(var31 * var4));
               var6x.setResponsive(true);
               var6x.setPersistent(false);
            });
            var1.entities.add(var45);
            this.buttons.put(var45.getUniqueId(), new String[]{var1.id, String.valueOf(var38)});
         }
      }

      for (Entity e : var1.entities) {
         e.getPersistentDataContainer().set(this.tag, PersistentDataType.STRING, var1.id);
      }
   }

   /** Borra copias viejas de este cartel que quedaron sueltas (antes de 2.2.7 se acumulaban). */
   private void sweep(InfoBoards.Board b) {
      java.util.Set<UUID> mine = new java.util.HashSet<>();
      for (Entity e : b.entities) mine.add(e.getUniqueId());
      for (Entity e : b.at.getWorld().getNearbyEntities(b.at, 6.0, 6.0, 6.0)) {
         String id = e.getPersistentDataContainer().get(this.tag, PersistentDataType.STRING);
         if (id != null && !mine.contains(e.getUniqueId())) {
            this.buttons.remove(e.getUniqueId());
            e.remove();
         }
      }
   }

   private boolean entityTicking(Location l) {
      World w = l.getWorld();
      int cx = l.getBlockX() >> 4, cz = l.getBlockZ() >> 4;
      if (!w.isChunkLoaded(cx, cz)) return false;
      return w.getChunkAt(cx, cz).getLoadLevel() == org.bukkit.Chunk.LoadLevel.ENTITY_TICKING;
   }

   @EventHandler
   public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
      for (Entity en : e.getEntities()) {
         String id = en.getPersistentDataContainer().get(this.tag, PersistentDataType.STRING);
         if (id == null) continue;
         InfoBoards.Board b = this.boards.get(id.toLowerCase(Locale.ROOT));
         if (b == null || !b.entities.contains(en)) en.remove();
      }
   }

   private BlockDisplay panel(
      InfoBoards.Board var1, World var2, double var3, double var5, double var7, double var9, Material var11, Color var12, double var13, double var15
   ) {
      float var17 = (float)(var7 * var15);
      float var18 = (float)(var9 * var15);
      float var19 = 0.03F;
      BlockDisplay var20 = (BlockDisplay)var2.spawn(
         this.at(var1, var3, var5, 0.0, var15),
         BlockDisplay.class,
         var7x -> {
            var7x.setBlock(var11.createBlockData());
            var7x.setPersistent(false);
            var7x.setBrightness(new Brightness(15, 15));
            var7x.setTransformation(
               new Transformation(
                  new Vector3f(-var17 / 2.0F, -var18 / 2.0F, (float)(-var19 - var13)), new Quaternionf(), new Vector3f(var17, var18, var19), new Quaternionf()
               )
            );
            if (var12 != null) {
               var7x.setGlowing(true);
               var7x.setGlowColorOverride(var12);
            }
         }
      );
      var1.entities.add(var20);
      return var20;
   }

   private void text(InfoBoards.Board var1, World var2, String var3, double var4, double var6, float var8, int var9, double var10) {
      float var12 = (float)(var8 * var10);
      TextDisplay var13 = (TextDisplay)var2.spawn(this.at(var1, var4, var6, 0.0, var10), TextDisplay.class, var3x -> {
         var3x.text(Text.mm(var3));
         var3x.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
         var3x.setAlignment(TextAlignment.CENTER);
         var3x.setLineWidth(var9);
         var3x.setShadowed(true);
         var3x.setPersistent(false);
         var3x.setBillboard(Billboard.FIXED);
         var3x.setBrightness(new Brightness(15, 15));
         var3x.setTransformation(new Transformation(new Vector3f(0.0F, 0.0F, 0.03F), new Quaternionf(), new Vector3f(var12), new Quaternionf()));
      });
      var1.entities.add(var13);
   }

   private void tick() {
      this.ticks += 2;

      for (InfoBoards.Board var2 : this.boards.values()) {
         Location var3 = var2.at;
         boolean var4 = var3.getWorld().isChunkLoaded(var3.getBlockX() >> 4, var3.getBlockZ() >> 4);
         if (!var4) {
            if (!var2.entities.isEmpty()) {
               this.despawn(var2);
            }
         } else if (this.entityTicking(var3)) { // cargado pero sin tickear entidades: no tocar (si no, se duplicaba)
            if (this.ticks % 20 == 0) {
               if (!this.alive(var2)) {
                  this.spawn(var2);
               }
               this.sweep(var2);
            }

            if (var2.icon != null && var2.icon.isValid()) {
               var2.icon.setInterpolationDelay(0);
               var2.icon
                  .setTransformation(
                     new Transformation(
                        new Vector3f(),
                        new Quaternionf().rotateY((float)Math.toRadians(this.ticks * 3 % 360)),
                        var2.icon.getTransformation().getScale(),
                        new Quaternionf()
                     )
                  );
            }

            if (this.ticks % 10 == 0) {
               boolean var5 = this.ticks / 10 % 2 == 0;

               for (BlockDisplay var7 : var2.buttonGlass) {
                  if (var7.isValid()) {
                     var7.setGlowColorOverride(var5 ? Color.fromRGB(6160250) : Color.fromRGB(13172690));
                  }
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onInteract(PlayerInteractEntityEvent var1) {
      String[] var2 = this.buttons.get(var1.getRightClicked().getUniqueId());
      if (var2 != null) {
         var1.setCancelled(true);
         if (var1.getHand() == EquipmentSlot.HAND) {
            this.press(var1.getPlayer(), var2[1]);
         }
      }
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onAttack(PrePlayerAttackEntityEvent var1) {
      String[] var2 = this.buttons.get(var1.getAttacked().getUniqueId());
      if (var2 != null) {
         var1.setCancelled(true);
         this.press(var1.getPlayer(), var2[1]);
      }
   }

   private void press(Player var1, String var2) {
      long var3 = System.currentTimeMillis();
      Long var5 = this.lastClick.get(var1.getUniqueId());
      if (var5 == null || var3 - var5 >= 600L) {
         this.lastClick.put(var1.getUniqueId(), var3);
         if (!this.plugin.matches().isInMatch(var1.getUniqueId()) && !this.plugin.ffa().isIn(var1.getUniqueId())) {
            var1.playSound(var1.getLocation(), Sound.UI_BUTTON_CLICK, 0.8F, 1.2F);
            String var6 = var2.trim().toLowerCase(Locale.ROOT);
            switch (var6) {
               case "forja":
                  this.plugin.forge().sendToForge(var1);
                  break;
               case "recompensa":
                  if (this.plugin.forge().rewardAvailable(var1)) {
                     this.plugin.forge().claimReward(var1);
                  } else {
                     Text.info(var1, "Ya reclamaste tu recompensa de bienvenida.");
                  }
                  break;
               case "menu":
                  this.plugin.welcome().show(var1);
                  break;
               default:
                  if (var6.startsWith("seccion:")) {
                     this.plugin.welcome().show(var1, var6.substring(8).trim());
                  } else if (var6.startsWith("comando:")) {
                     String var9 = var2.substring(var2.indexOf(58) + 1).trim();
                     if (var9.startsWith("/")) {
                        var9 = var9.substring(1);
                     }

                     var1.performCommand(var9.replace("%player%", var1.getName()));
                  } else if (var6.startsWith("tp:")) {
                     String[] var12 = var6.substring(3).trim().split("[ ,]+");

                     try {
                        Location var10 = new Location(
                           var1.getWorld(),
                           Double.parseDouble(var12[0]),
                           Double.parseDouble(var12[1]),
                           Double.parseDouble(var12[2]),
                           var12.length > 3 ? Float.parseFloat(var12[3]) : var1.getLocation().getYaw(),
                           0.0F
                        );
                        var1.teleport(var10);
                        var1.playSound(var10, Sound.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.3F);
                     } catch (Exception var11) {
                        Text.error(var1, "Este boton esta mal configurado (tp:x y z).");
                     }
                  } else if (var6.startsWith("mensaje:")) {
                     var1.sendMessage(Text.mm(var2.substring(var2.indexOf(58) + 1).trim()));
                  }
            }
         }
      }
   }

   private void template(ConfigurationSection var1, String var2) {
      switch (var2) {
         case "fusion":
            var1.set("icono", "RESIN_CLUMP");
            var1.set("color", "#c060ff");
            var1.set("acento", "PURPLE_CONCRETE");
            var1.set("titulo", "<light_purple><bold>¿Tienes fragmentos?");
            var1.set(
               "lineas",
               List.of(
                  "<white>Cada <yellow>10 partidas</yellow> ganas un <light_purple>fragmento</light_purple>.",
                  "<white>Junta <light_purple>5</light_purple> y abre una caja en la <dark_purple>Fusión</dark_purple>:",
                  "<gray>un patrón <aqua>raro</aqua>, <light_purple>épico</light_purple> o <gold>legendario</gold> que no tengas,",
                  "<gray>¡con hasta 3 trims!"
               )
            );
            var1.set("botones", List.of(Map.of("texto", "<white><bold>✦ IR A LA FUSIÓN", "accion", "forja", "color", "MAGENTA_STAINED_GLASS")));
            break;
         case "inventario":
            var1.set("icono", "CHEST");
            var1.set("color", "#3ad0ff");
            var1.set("acento", "LIGHT_BLUE_CONCRETE");
            var1.set("titulo", "<aqua><bold>Tu inventario");
            var1.set(
               "lineas",
               List.of(
                  "<white>Mira tus <light_purple>trims</light_purple>, <yellow>tintes</yellow> y <light_purple>fragmentos</light_purple>,",
                  "<white>compra con tus <aqua>almas</aqua> y cambia tus piezas forjadas."
               )
            );
            var1.set(
               "botones",
               List.of(Map.of("texto", "<white><bold>\ud83c\udf92 ABRIR INVENTARIO", "accion", "seccion:armadura", "color", "LIGHT_BLUE_STAINED_GLASS"))
            );
            break;
         case "recompensa":
            var1.set("icono", "GOLD_INGOT");
            var1.set("color", "#ffd700");
            var1.set("acento", "YELLOW_CONCRETE");
            var1.set("titulo", "<yellow><bold>✦ ¡Regalo de bienvenida! ✦");
            var1.set(
               "lineas",
               List.of("<white>Te regalamos <light_purple>2 trims</light_purple> y <yellow>2 tintes</yellow>", "<white>para que forjes tus primeras piezas.")
            );
            var1.set(
               "botones",
               List.of(
                  Map.of("texto", "<white><bold>RECLAMAR", "accion", "recompensa", "color", "YELLOW_STAINED_GLASS"),
                  Map.of("texto", "<white><bold>⚒ IR A LA FORJA", "accion", "forja")
               )
            );
            break;
         case "vacio":
            var1.set("titulo", "<gold><bold>Titulo");
            var1.set("lineas", List.of("<white>Escribe el texto en carteles.yml", "<gray>y usa /cartel recargar"));
            var1.set("botones", List.of(Map.of("texto", "<white><bold>BOTON", "accion", "menu")));
            break;
         default:
            var1.set("icono", "NETHERITE_CHESTPLATE");
            var1.set("color", "#ffb347");
            var1.set("acento", "ORANGE_CONCRETE");
            var1.set("titulo", "<gold><bold>¿Quieres un diseño de armadura?");
            var1.set(
               "lineas",
               List.of(
                  "<white>En la <gold>forja</gold> puedes juntar tus <light_purple>trims</light_purple> y <yellow>tintes</yellow>",
                  "<white>¡y crear tus propias piezas!",
                  "<gray>Casco, pechera, pantalones y botas, cada uno a tu gusto."
               )
            );
            var1.set("botones", List.of(Map.of("texto", "<white><bold>⚒ IR A LA FORJA", "accion", "forja")));
      }
   }

   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      if (!var1.hasPermission("practice.admin")) {
         Text.error(var1, "Sin permiso.");
         return true;
      } else {
         String var5 = var4.length == 0 ? "ayuda" : var4[0].toLowerCase(Locale.ROOT);
         Player var6 = var1 instanceof Player var7 ? var7 : null;
         switch (var5) {
            case "crear":
            case "mover":
               if (var6 == null || var4.length < 2) {
                  Text.error(var1, "Uso: /cartel crear NOMBRE [forja|fusion|inventario|recompensa|vacio]");
                  return true;
               }

               String var16 = var4[1].toLowerCase(Locale.ROOT);
               ConfigurationSection var18 = this.yaml.getConfigurationSection("carteles." + var16);
               if (var5.equals("mover") && var18 == null) {
                  Text.error(var6, "No existe el cartel " + var16 + ".");
                  return true;
               }

               if (var18 == null) {
                  var18 = this.yaml.createSection("carteles." + var16);
                  this.template(var18, var4.length > 2 ? var4[2].toLowerCase(Locale.ROOT) : "forja");
                  var18.set("tamano", 1.0);
               }

               Location var11 = var6.getEyeLocation();
               float var12 = Math.round(var6.getLocation().getYaw() / 45.0F) * 45.0F;
               Vector var13 = forward(var12).multiply(var4.length > 3 ? parse(var4[3], 3.0) : 3.0);
               var18.set("mundo", var11.getWorld().getName());
               var18.set("x", var11.getX() + var13.getX());
               var18.set("y", var11.getY() - 0.4);
               var18.set("z", var11.getZ() + var13.getZ());
               var18.set("yaw", (double)var12);
               this.save();
               this.load();
               Text.ok(
                  var6,
                  "Cartel <white>"
                     + var16
                     + "</white> "
                     + (var5.equals("mover") ? "movido" : "creado")
                     + " delante de ti. Edita el texto en <white>carteles.yml</white> y usa <white>/cartel recargar</white>."
               );
               break;
            case "quitar":
            case "borrar":
               if (var4.length < 2) {
                  return true;
               }

               String var15 = var4[1].toLowerCase(Locale.ROOT);
               InfoBoards.Board var17 = this.boards.remove(var15);
               if (var17 != null) {
                  this.despawn(var17);
               }

               this.yaml.set("carteles." + var15, null);
               this.save();
               Text.ok(var1, "Cartel " + var15 + " quitado.");
               break;
            case "lista":
               if (this.boards.isEmpty()) {
                  Text.info(var1, "No hay carteles.");
               }

               for (InfoBoards.Board var10 : this.boards.values()) {
                  Text.info(
                     var1,
                     "<white>"
                        + var10.id
                        + "</white> <gray>"
                        + var10.at.getWorld().getName()
                        + " "
                        + var10.at.getBlockX()
                        + " "
                        + var10.at.getBlockY()
                        + " "
                        + var10.at.getBlockZ()
                  );
               }
               break;
            case "recargar":
            case "reload":
               this.load();
               Text.ok(var1, "Carteles recargados (" + this.boards.size() + ").");
               break;
            case "tamano":
               if (var4.length < 3) {
                  return true;
               }

               ConfigurationSection var9 = this.yaml.getConfigurationSection("carteles." + var4[1].toLowerCase(Locale.ROOT));
               if (var9 == null) {
                  return true;
               }

               var9.set("tamano", parse(var4[2], 1.0));
               this.save();
               this.load();
               Text.ok(var1, "Tamaño cambiado.");
               break;
            default:
               Text.info(var1, "<gold>Carteles</gold> <gray>(fijos, con botones, estilo menu principal)");
               Text.info(var1, "<white>/cartel crear NOMBRE [forja|fusion|inventario|recompensa|vacio] [distancia]");
               Text.info(var1, "<white>/cartel mover NOMBRE</white> <gray>- lo pone delante de ti");
               Text.info(
                  var1,
                  "<white>/cartel tamano NOMBRE 1.2</white> <gray>| <white>/cartel quitar NOMBRE</white> <gray>| <white>/cartel lista</white> <gray>| <white>/cartel recargar"
               );
         }

         return true;
      }
   }

   private static double parse(String var0, double var1) {
      try {
         return Double.parseDouble(var0);
      } catch (NumberFormatException var4) {
         return var1;
      }
   }

   public List<String> onTabComplete(CommandSender var1, Command var2, String var3, String[] var4) {
      if (var4.length == 1) {
         return List.of("crear", "mover", "tamano", "quitar", "lista", "recargar");
      } else if (var4.length == 2 && !var4[0].equalsIgnoreCase("crear")) {
         return new ArrayList<>(this.boards.keySet());
      } else {
         return var4.length == 3 && var4[0].equalsIgnoreCase("crear") ? TEMPLATES : List.of();
      }
   }

   private static final class Board {
      String id;
      Location at;
      ConfigurationSection cfg;
      final List<Entity> entities = new ArrayList<>();
      final List<BlockDisplay> buttonGlass = new ArrayList<>();
      ItemDisplay icon;
   }
}
