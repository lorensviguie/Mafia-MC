package fr.lorens.mafiamc.util;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;

public final class Msg {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    public static final String PREFIX = "<dark_gray>[<gold>Mafia</gold>]</dark_gray> ";

    private Msg() {
    }

    public static Component mm(String text) {
        return MM.deserialize(text);
    }

    public static void send(Audience to, String text) {
        to.sendMessage(mm(PREFIX + text));
    }

    public static void raw(Audience to, String text) {
        to.sendMessage(mm(text));
    }

    public static String time(int seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
