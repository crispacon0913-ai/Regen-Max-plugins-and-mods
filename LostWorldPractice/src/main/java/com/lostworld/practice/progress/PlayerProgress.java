package com.lostworld.practice.progress;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Todo lo de un jugador: almas, contadores, misiones, cosmeticos y ajustes (progreso.yml). */
public class PlayerProgress {
    public int almas;
    public final Map<String, Integer> counters = new HashMap<>();
    public final Set<String> unlocked = new HashSet<>();                  // patrones ganados por mision
    public final Map<String, Map<String, Integer>> active = new HashMap<>(); // mision comprada -> base/mejor por requisito
    public final Set<String> owned = new HashSet<>();                     // "kill:ID" / "trail:ID" / "death:ID" / "tinte:MAT"
    public String killEffect;
    public String trail;
    public String deathEffect;
    public String day;        // dia (yyyy-MM-dd) del contador de almas de hoy
    public int today;         // almas ganadas jugando hoy (para el tope diario)
    public String winDay;     // dia de la ultima "primera victoria del dia"
    public boolean capWarned; // ya se le aviso hoy que llego al tope
    public final Map<String, Boolean> settings = new HashMap<>();
    // ---- v2.1 forja ----
    public final Map<String, Integer> items = new HashMap<>();            // "trim:PATRON" / "tinte:MAT" / "fragmento" -> cantidad
    public final java.util.List<String> pieces = new java.util.ArrayList<>(); // piezas forjadas "ranura:patron:mineral"
    public final Map<String, String> wearing = new HashMap<>();           // ranura -> "patron:mineral" puesta
    public boolean welcomeClaimed;
    public boolean forgeMigrated;
    public int gamesForFragment;
    public final java.util.Set<String> balls = new java.util.HashSet<>();   // balones encontrados (v2.2.5)
    public boolean ballsCompleted;   // ya recibio el premio por encontrarlos todos   // partidas desde el ultimo fragmento (v2.2)

    public int item(String key) { return items.getOrDefault(key, 0); }

    public void addItem(String key, int n) {
        int v = item(key) + n;
        if (v <= 0) items.remove(key);
        else items.put(key, v);
    }

    public int counter(String key) { return counters.getOrDefault(key, 0); }

    public void add(String key, int n) { counters.merge(key, n, Integer::sum); }

    public boolean setting(String key, boolean def) { return settings.getOrDefault(key, def); }
}
