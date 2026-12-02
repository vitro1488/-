package com.example.skyliner;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Отправка сообщений игроку (в 26.x displayClientMessage заменён на sendOverlayMessage / sendSystemMessage). */
public final class Msg {
    private Msg() {}

    public static void send(Player p, String text, boolean overlay) {
        if (p instanceof ServerPlayer sp) {
            Component c = Component.literal(text);
            if (overlay) sp.sendOverlayMessage(c); else sp.sendSystemMessage(c);
        }
    }
}
