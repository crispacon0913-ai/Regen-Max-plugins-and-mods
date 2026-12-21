package com.lostworld.practicelite.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;

public final class Text {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    /** Se puede cambiar en config.yml (prefix). */
    public static String PREFIX = "<gradient:#55ff55:#00aa00><bold>Practice</bold></gradient> <dark_gray>»</dark_gray> ";

    private Text() {}

    public static Component mm(String s) { return MM.deserialize(s); }

    /** Texto escrito por un admin: acepta MiniMessage (<gold>) o codigos con & (&6). */
    public static Component user(String s) {
        if (s == null) return Component.empty();
        if (s.indexOf('&') >= 0 && s.indexOf('<') < 0) return LegacyComponentSerializer.legacyAmpersand().deserialize(s);
        return MM.deserialize(s);
    }

    public static Component noItalic(String s) { return MM.deserialize("<!italic>" + s); }

    public static String escape(String s) { return MM.escapeTags(s); }

    public static String plain(Component c) {
        return c == null ? "" : PlainTextComponentSerializer.plainText().serialize(c);
    }

    public static void info(CommandSender to, String msg) {
        to.sendMessage(mm(PREFIX + "<gray>" + msg));
    }

    public static void ok(CommandSender to, String msg) {
        to.sendMessage(mm(PREFIX + "<green>" + msg));
    }

    public static void error(CommandSender to, String msg) {
        to.sendMessage(mm(PREFIX + "<red>" + msg));
    }
}
