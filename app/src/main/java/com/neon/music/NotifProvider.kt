package com.neon.music

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList

/** Notificación estándar, pero garantiza que exista el botón de siguiente. */
class NextAwareProvider(ctx: Context) : DefaultMediaNotificationProvider(ctx) {
    override fun getMediaButtons(
        session: MediaSession,
        playerCommands: Player.Commands,
        customLayout: ImmutableList<CommandButton>,
        showPauseButton: Boolean
    ): ImmutableList<CommandButton> {
        val base = super.getMediaButtons(session, playerCommands, customLayout, showPauseButton)
        val has = base.any {
            it.playerCommand == Player.COMMAND_SEEK_TO_NEXT || it.playerCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
        }
        if (has || !session.player.hasNextMediaItem()) return base
        val next = CommandButton.Builder()
            .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT)
            .setIconResId(R.drawable.ic_notif_next)
            .setDisplayName("Siguiente")
            .build()
        return ImmutableList.builder<CommandButton>().addAll(base).add(next).build()
    }
}
