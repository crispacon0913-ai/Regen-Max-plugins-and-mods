package com.lostworld.constructor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;

/** Mensajes con MiniMessage y el prefijo del plugin. */
public final class Text {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String PREFIX = "<dark_gray>[<gold>Constructor</gold>]</dark_gray> ";

    private Text() {}

    public static Component mm(String s) {
        return MM.deserialize(s);
    }

    public static String esc(String s) {
        return s == null ? "" : MM.escapeTags(s);
    }

    public static void ok(CommandSender s, String msg) {
        s.sendMessage(mm(PREFIX + "<green>" + msg));
    }

    public static void info(CommandSender s, String msg) {
        s.sendMessage(mm(PREFIX + "<gray>" + msg));
    }

    public static void error(CommandSender s, String msg) {
        s.sendMessage(mm(PREFIX + "<red>" + msg));
    }

    public static void raw(CommandSender s, String msg) {
        s.sendMessage(mm(msg));
    }
}
