package com.lostworld.ww2.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;

public final class Msg {
    public static final String PREFIX = "<dark_gray>[</dark_gray><gold>WW2</gold><dark_gray>]</dark_gray> ";
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Msg() {}

    public static Component mm(String s) {
        return MM.deserialize(s);
    }

    public static void send(CommandSender to, String s) {
        to.sendMessage(mm(PREFIX + s));
    }

    public static String esc(String s) {
        return MM.escapeTags(s);
    }

    public static String num(double d) {
        if (d == Math.rint(d)) return String.valueOf((long) d);
        return String.format(java.util.Locale.ROOT, "%.2f", d);
    }
}
