package com.lostworld.ww2.command;

import com.lostworld.ww2.Teams;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.util.Names;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.war.WarSets;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.command.TabExecutor;
import org.bukkit.Location;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /ww2: reparte cada subcomando a VehicleCommands o WarCommands. */
public final class WW2Command implements TabExecutor, TabCompleter {
    private final WW2Plugin plugin;
    private final VehicleCommands vehicles;
    private final WarCommands war;
    private final GameCommands games;
    private final com.lostworld.ww2.naves.ShipBuilder ships;

    public WW2Command(WW2Plugin plugin) {
        this.plugin = plugin;
        this.vehicles = new VehicleCommands(plugin);
        this.war = new WarCommands(plugin);
        this.games = new GameCommands(plugin);
        this.ships = new com.lostworld.ww2.naves.ShipBuilder(plugin);
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0) {
            help(s);
            return true;
        }
        try {
            switch (Names.norm(a[0])) {
                case "crear", "create" -> vehicles.create(s, a);
                case "plantilla", "plantillas" -> vehicles.template(s, a);
                case "set" -> set(s, a);
                case "ver" -> vehicles.preview(s, a);
                case "info" -> vehicles.info(s, a);
                case "lista", "list" -> vehicles.list(s);
                case "borrar" -> vehicles.delete(s, a);
                case "probar" -> vehicles.test(s, a);
                case "spawn", "sacar", "aparecer" -> vehicles.spawn(s, a);
                case "debug" -> {
                    boolean on = plugin.vehicles().toggleDebug(Args.player(s));
                    Msg.send(s, on ? "<green>Debug prendido:</green> <gray>cada bala que pegue te dice cuanto dano hizo o por que no hizo.</gray>"
                            : "<gray>Debug apagado.</gray>");
                    if (on) Msg.send(s, "<gray>Plugins que escuchan el dano: <white>" + com.lostworld.ww2.vehicle.VehicleManager.damageListeners() + "</white></gray>");
                }
                case "sonidos", "sonido" -> {
                    Msg.send(s, "<gold>Sonidos de config.yml</gold> <gray>(te los toco uno por segundo, en este orden):</gray>");
                    for (String l : plugin.vehicles().testSounds(Args.player(s))) s.sendMessage(Msg.mm(l));
                }
                case "rendimiento", "lag" -> {
                    for (String l : plugin.vehicles().perfLines()) s.sendMessage(Msg.mm(l));
                    int before = 0, after = 0;
                    for (var d : plugin.defs().all().values())
                        for (var pd : d.parts.values()) {
                            before += pd.model.sourceParts;
                            after += pd.model.parts.size();
                        }
                    Msg.send(s, "<gray>Vehiculos guardados: " + before + " bloques juntados en " + after + " entidades (fusion "
                            + plugin.rules().mergeMode + "). /ww2 info NOMBRE muestra cada uno.</gray>");
                }
                case "pack", "modelos" -> pack(s, a);
                case "piloto", "autopiloto" -> pilot(s, a);
                case "guerra", "sets" -> war.command(s, a);
                case "modo", "modos" -> games.modo(s, a);
                case "nave", "naves" -> ships.command(s, a);
                case "evento", "eventos" -> games.evento(s, a);
                case "vehiculos", "aviones" -> active(s);
                case "limpiar" -> {
                    plugin.sets().stopAll();
                    plugin.vehicles().removeAll();
                    Msg.send(s, "<green>Quite todos los vehiculos y detuve los sets activos.</green>");
                }
                case "recargar" -> {
                    plugin.reloadAll();
                    Msg.send(s, "<green>Config, vehiculos y sets recargados (se quitaron los vehiculos en juego).</green>");
                }
                default -> help(s);
            }
        } catch (IOException e) {
            Msg.send(s, "<red>No se pudo guardar: " + Msg.esc(e.getMessage()) + "</red>");
        } catch (IllegalArgumentException e) {
            Msg.send(s, "<red>" + Msg.esc(e.getMessage()) + "</red>");
        }
        return true;
    }

    /**
     * /ww2 pack link URL [SHA1]: el plugin manda el pack de WW2 al entrar, aparte del de server.properties.
     * Sin SHA1 usa el del zip generado (sirve si subiste ese mismo zip sin cambiarlo).
     */
    private void packLink(CommandSender s, String[] a) throws IOException {
        Args.need(a, 3, "/ww2 pack link URL [SHA1] | quitar");
        if (Names.norm(a[2]).equals("quitar") || Names.norm(a[2]).equals("no")) {
            plugin.getConfig().set("pack.enviar.link", "");
            plugin.getConfig().set("pack.enviar.sha1", "");
            plugin.saveConfig();
            for (org.bukkit.entity.Player p : org.bukkit.Bukkit.getOnlinePlayers()) p.removeResourcePack(com.lostworld.ww2.pack.PackSender.ID);
            Msg.send(s, "<green>El plugin ya no manda el pack de WW2.</green>");
            return;
        }
        String url = a[2].trim();
        if (!url.startsWith("http://") && !url.startsWith("https://"))
            throw new IllegalArgumentException("El link tiene que empezar con https:// (el link de descarga directa, por ejemplo el de mc-packs.net).");
        String sha;
        if (a.length >= 4) {
            sha = a[3].trim().toLowerCase(java.util.Locale.ROOT);
            if (!sha.matches("[0-9a-f]{40}")) throw new IllegalArgumentException("El SHA-1 son 40 letras y numeros (0-9, a-f). Copialo de mc-packs.net.");
        } else {
            java.io.File zip = new java.io.File(plugin.getDataFolder(), "pack/WW2-pack.zip");
            if (!zip.isFile()) throw new IllegalArgumentException("No hay pack generado para sacar el SHA-1. Ponlo a mano: /ww2 pack link URL SHA1");
            try {
                sha = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-1").digest(java.nio.file.Files.readAllBytes(zip.toPath())));
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IOException(e);
            }
        }
        plugin.getConfig().set("pack.enviar.link", url);
        plugin.getConfig().set("pack.enviar.sha1", sha);
        plugin.saveConfig();
        plugin.packSender().sendAll();
        Msg.send(s, "<green>Listo:</green> <gray>el pack de WW2 se manda aparte a cada jugador al entrar (ya se lo mande a los conectados). sha1 " + sha
                + ". Deja tu otro pack en server.properties como estaba. Si generas de nuevo, sube el zip nuevo y repite este comando con el link nuevo.</gray>");
    }

    /** /ww2 pack generar | info | NOMBRE si|no: modelos de resource pack en vez de un display por bloque. */
    private void pack(CommandSender s, String[] a) throws IOException {
        String usage = "/ww2 pack generar | info | link URL [SHA1] | link quitar | VEHICULO si|no";
        Args.need(a, 2, usage);
        String sub = Names.norm(a[1]);
        switch (sub) {
            case "generar", "armar" -> plugin.packs().generate(s);
            case "info", "estado" -> {
                plugin.packs().info(s);
                var ps = plugin.packSender();
                Msg.send(s, ps.enabled() ? "<gray>Se manda aparte al entrar:</gray> <white>" + Msg.esc(ps.url()) + "</white> <gray>(sha1 " + (ps.sha1().isEmpty() ? "sin" : ps.sha1()) + ")</gray>"
                        : "<gray>No se manda aparte (/ww2 pack link URL para que el plugin lo mande al entrar).</gray>");
            }
            case "link", "enviar", "url" -> packLink(s, a);
            default -> {
                VehicleDef d = plugin.defs().get(sub);
                if (d == null) throw new IllegalArgumentException("No existe el vehiculo " + a[1] + ". Uso: " + usage);
                Args.need(a, 3, usage);
                String v = Names.norm(a[2]);
                boolean on = switch (v) {
                    case "si", "on", "true", "modelo" -> true;
                    case "no", "off", "false", "displays" -> false;
                    default -> throw new IllegalArgumentException("Uso: " + usage);
                };
                d.pack = on;
                plugin.defs().save(d);
                plugin.defs().rebuildAll(d);
                plugin.vehicles().refreshModels(d);
                int before = 0, after = 0;
                for (VehicleDef.PartData pd : d.parts.values()) {
                    before += pd.model.sourceParts;
                    after += pd.model.parts.size();
                }
                if (!on) {
                    Msg.send(s, "<green>" + d.name + " vuelve a displays.</green> <gray>" + after + " entidades.</gray>");
                    return;
                }
                Msg.send(s, "<green>" + d.name + " usa su modelo del pack.</green> <gray>" + before + " bloques -> " + after + " entidades.</gray>");
                for (VehicleDef.PartData pd : d.parts.values()) {
                    if (pd.model.packStatus != null) Msg.send(s, "<gray>" + pd.role + ": <white>" + Msg.esc(pd.model.packStatus) + "</white></gray>");
                }
            }
        }
    }

    /** /ww2 set NOMBRE ...: un vehiculo, o un set de guerra como en la v0.2 (para la config de LostWorldPractice). */
    private void set(CommandSender s, String[] a) throws IOException {
        Args.need(a, 2, "/ww2 set VEHICULO PIEZA|PUNTO|ajuste");
        VehicleDef d = plugin.defs().get(Names.norm(a[1]));
        if (d != null) {
            vehicles.set(s, d, a);
            return;
        }
        WarSets.WarSet ws = plugin.sets().get(a[1]);
        if (ws != null) {
            war.setCommand(s, ws, a);
            return;
        }
        String n = Names.norm(a[1]);
        if (n.equals("list") || n.equals("crear") || n.equals("borrar")) {
            war.command(s, a);
            return;
        }
        throw new IllegalArgumentException("No existe el vehiculo " + a[1] + ". Crealo con /ww2 crear torreta|tanque|helicoptero|avion|lancha|barco|decorado " + a[1]);
    }

    private void active(CommandSender s) {
        List<Vehicle> list = plugin.vehicles().vehicles();
        if (list.isEmpty()) {
            Msg.send(s, "<gray>No hay vehiculos en juego.</gray>");
            return;
        }
        for (Vehicle v : list) {
            Location l = v.location();
            s.sendMessage(Msg.mm(" <yellow>#" + v.id + "</yellow> " + v.label() + " <gray>" + (v.team == null ? "sin equipo" : v.team)
                    + (v.setName != null ? ", set " + v.setName : v.preview ? ", muestra" : v.test ? ", prueba" : "")
                    + " - " + l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ()
                    + " - vida " + (int) Math.ceil(v.health) + "/" + (int) v.maxHealth + "</gray>"));
        }
    }

    /** /ww2 piloto VELOCIDAD [girar BLOQUES] | parar: el barco donde estas anda solo (para probar caminando encima). */
    private void pilot(CommandSender s, String[] a) {
        Args.need(a, 2, "/ww2 piloto VELOCIDAD(0.05-1) [girar BLOQUES] | parar");
        org.bukkit.entity.Player p = Args.player(s);
        com.lostworld.ww2.vehicle.kinds.ShipVehicle ship = null;
        double best = 80 * 80;
        for (var sh : plugin.vehicles().ships().ships()) {
            if (sh.dead || sh.world != p.getWorld()) continue;
            if (sh.deck.isAboard(p) || (sh.crew != null && sh.crew.has(p)) || plugin.vehicles().vehicleOf(p) == sh) {
                ship = sh;
                break;
            }
            double d = sh.center().distanceSquared(p.getLocation());
            if (d < best) {
                best = d;
                ship = sh;
            }
        }
        if (ship == null) throw new IllegalArgumentException("No hay ningun barco cerca. Saca uno con /ww2 probar NOMBRE o /ww2 spawn NOMBRE.");
        if (ship.preview) throw new IllegalArgumentException("La muestra de /ww2 ver no se mueve. Saca el barco con /ww2 spawn NOMBRE (parado en el agua).");
        String first = Names.norm(a[1]);
        if (first.equals("parar") || first.equals("stop") || first.equals("no")) {
            ship.autoSpeed = Double.NaN;
            ship.autoTurnEvery = 0;
            Msg.send(s, "<green>Piloto automatico apagado:</green> <gray>el barco frena solo.</gray>");
            return;
        }
        double v = Args.num(a[1]);
        if (v < -1 || v > 1) throw new IllegalArgumentException("La velocidad va de -1 a 1 (bloques por tick; 0.25 = 5 bloques por segundo).");
        int every = 0;
        if (a.length >= 4 && Names.norm(a[2]).startsWith("gir")) every = (int) Math.max(0, Args.num(a[3]));
        ship.autoSpeed = v;
        ship.autoTurnEvery = every;
        ship.spawned = true; // que no se borre solo mientras pruebas
        Msg.send(s, "<green>Piloto automatico:</green> <gray>" + ship.label() + " anda solo a " + Msg.num(v) + " ("
                + Math.round(Math.abs(v) * 20) + " bloques por segundo)" + (every > 0 ? ", gira a la derecha cada " + every + " bloques" : "")
                + ". Si choca, gira solo. <white>/ww2 piloto parar</white> para frenarlo; <white>/ww2 limpiar</white> lo quita.</gray>");
    }

    private void help(CommandSender s) {
        s.sendMessage(Msg.mm("<gold><bold>WW2</bold></gold> <gray>- vehiculos y sets de guerra</gray>"));
        line(s, "/ww2 crear torreta|tanque|helicoptero|avion|lancha|barco|decorado NOMBRE", "crea un vehiculo vacio");
        line(s, "/ww2 plantilla [ID] [NOMBRE]", "vehiculos ya hechos (antiaereos, helicopteros, aviones, tanques)");
        line(s, "/ww2 set NOMBRE PIEZA", "te da el hacha de esa pieza (marca esquinas y guarda)");
        line(s, "/ww2 set NOMBRE PUNTO [aqui|quitar]", "asientos, boca, ejes de giro");
        line(s, "/ww2 set NOMBRE escala|girar|mover|vida|hitbox|frente", "ajustes del vehiculo entero");
        line(s, "/ww2 set NOMBRE PIEZA mover X Y Z | importar archivo.txt | quitar", "ajustes de una pieza");
        line(s, "/ww2 ver NOMBRE [origen] | info NOMBRE | lista | borrar NOMBRE", "");
        line(s, "/ww2 probar NOMBRE [aire] | probar blanco NOMBRE", "manejarlo solo / blanco que vuela en circulos");
        line(s, "/ww2 spawn NOMBRE [cantidad] [rojo|azul]", "saca varias copias en fila para probar con otros");
        line(s, "/ww2 piloto VELOCIDAD [girar BLOQUES] | parar", "el barco mas cercano anda solo (para caminar encima)");
        line(s, "/ww2 guerra crear | borrar | list", "sets de guerra");
        line(s, "/ww2 guerra SET poner rojo|azul VEHICULO [origen]", "agrega un lugar (donde estas, o donde se construyo)");
        line(s, "/ww2 guerra SET boton | quitar | tp rojo|azul N", "");
        line(s, "/ww2 guerra SET lista | iniciar | detener", "");
        line(s, "/ww2 set NOMBRE fusion todos|lisos|no|config", "juntar bloques vecinos (menos entidades)");
        line(s, "/ww2 modo crear NOMBRE defensa|cruceros | modo NOMBRE ...", "modos de juego (/ww2 modo para ver todo)");
        line(s, "/ww2 evento abrir NOMBRE | iniciar | detener | probar NOMBRE", "eventos (los jugadores entran con /batalla)");
        line(s, "/ww2 pack generar | info | VEHICULO si|no", "modelos de resource pack (un display por pieza)");
        line(s, "/ww2 vehiculos | rendimiento | sonidos | limpiar | recargar", "");
    }

    private static void line(CommandSender s, String cmd, String what) {
        s.sendMessage(Msg.mm("<yellow>" + cmd + "</yellow>" + (what.isEmpty() ? "" : " <gray>- " + what + "</gray>")));
    }

    // ------------------------------------------------------------------ tab

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        String first = a.length > 0 ? Names.norm(a[0]) : "";
        if (a.length == 1) {
            out.addAll(List.of("crear", "plantilla", "set", "ver", "info", "lista", "borrar", "probar", "spawn", "piloto", "debug", "guerra", "modo", "nave", "evento", "pack", "vehiculos", "rendimiento", "sonidos", "limpiar", "recargar"));
        } else if (first.equals("pack")) {
            if (a.length == 2) {
                out.addAll(List.of("generar", "info"));
                out.addAll(plugin.defs().all().keySet());
            } else if (a.length == 3 && plugin.defs().get(Names.norm(a[1])) != null) out.addAll(List.of("si", "no"));
        } else if (first.equals("modo") || first.equals("evento")) {
            games.tab(a, out);
        } else if (first.startsWith("nave")) {
            ships.tab(a, out);
        } else if (first.startsWith("plantilla")) {
            if (a.length == 2) out.addAll(plugin.defs().templates().getKeys(false));
        } else if (first.equals("crear") || first.equals("create")) {
            if (a.length == 2) for (Kind k : Kind.values()) out.add(k.key);
            else if (a.length == 4 && Kind.of(a[1]) == Kind.TORRETA) out.addAll(List.of("aa", "mg"));
        } else if (first.equals("set")) {
            if (a.length == 2) {
                out.addAll(plugin.defs().all().keySet());
            } else {
                VehicleDef d = plugin.defs().get(Names.norm(a[1]));
                if (d != null) setTab(d, a, out);
                else if (plugin.sets().get(a[1]) != null) warTab(a, out);
            }
        } else if (List.of("ver", "info", "borrar").contains(first)) {
            if (a.length == 2) out.addAll(plugin.defs().all().keySet());
            else if (a.length == 3 && first.equals("ver")) out.add("origen");
        } else if (List.of("spawn", "sacar", "aparecer").contains(first)) {
            if (a.length == 2) out.addAll(plugin.defs().all().keySet());
            else if (a.length == 3) out.addAll(List.of("1", "2", "3", "5"));
            else if (a.length == 4) out.addAll(List.of("rojo", "azul"));
        } else if (first.equals("probar")) {
            if (a.length == 2) {
                out.add("blanco");
                out.addAll(plugin.defs().all().keySet());
            } else if (a.length == 3 && Names.norm(a[1]).equals("blanco")) {
                out.addAll(plugin.defs().names(Kind.AVION));
                out.addAll(plugin.defs().names(Kind.HELICOPTERO));
            } else if (a.length == 3) {
                out.add("aire");
            }
        } else if (first.equals("guerra")) {
            if (a.length == 2) {
                out.addAll(List.of("list", "crear", "borrar"));
                out.addAll(plugin.sets().all().keySet());
            } else if (a.length == 3 && Names.norm(a[1]).equals("borrar")) {
                out.addAll(plugin.sets().all().keySet());
            } else if (plugin.sets().get(a[1]) != null) {
                warTab(a, out);
            }
        }
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }

    private void setTab(VehicleDef d, String[] a, List<String> out) {
        if (a.length == 3) {
            out.addAll(d.kind.parts);
            out.addAll(d.kind.points);
            out.addAll(List.of("escala", "girar", "mover", "vida", "hitbox", "frente", "fusion"));
            if (d.kind == Kind.TORRETA) out.addAll(List.of("clase", "arco"));
            return;
        }
        String sub = Names.norm(a[2]);
        if (a.length == 4) {
            if (d.kind.part(sub) != null) out.addAll(List.of("quitar", "mover", "importar"));
            else if (d.kind.point(sub) != null) out.addAll(List.of("aqui", "quitar"));
            else if (sub.equals("clase")) out.addAll(List.of("aa", "mg"));
            else if (sub.equals("fusion")) out.addAll(List.of("todos", "lisos", "no", "config"));
        } else if (a.length == 5 && d.kind.part(sub) != null && Names.norm(a[3]).equals("importar")) {
            File[] files = plugin.defs().dir().listFiles((dir, n) -> n.endsWith(".txt") || n.endsWith(".mcfunction"));
            if (files != null) for (File f : files) out.add(f.getName());
        }
    }

    private void warTab(String[] a, List<String> out) {
        if (a.length == 3) {
            out.addAll(List.of("poner", "lista", "quitar", "tp", "boton", "iniciar", "detener"));
            return;
        }
        String sub = Names.norm(a[2]);
        if (a.length == 4 && List.of("poner", "quitar", "tp", "boton").contains(sub)) out.addAll(Teams.NAMES);
        else if (a.length == 5 && sub.equals("poner")) out.addAll(plugin.defs().all().keySet());
        else if (a.length == 6 && sub.equals("poner")) out.add("origen");
    }
}
