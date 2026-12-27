package com.kinetic.launcher.search

import com.kinetic.launcher.ui.Assistant
import com.kinetic.launcher.ui.Commands3
import com.kinetic.launcher.ui.KineticCommands.Parsed

/** Small decisions of island search, kept apart so they can be tested. */
object SearchRules {
    enum class Enter { Nothing, Command, App, Web }

    /** What the keyboard's Search key does. Answers just stay on screen. */
    fun enter(query: String, hasCommand: Boolean, isAnswer: Boolean, hasSum: Boolean, topApp: String?): Enter = when {
        query.isBlank() -> Enter.Nothing
        hasCommand -> if (isAnswer) Enter.Nothing else Enter.Command
        hasSum -> Enter.Nothing
        // Only when the app really is what you typed: "map of poland" is a web search.
        topApp != null && topApp.split(' ', '-', '.').plus(topApp).any { it.startsWith(query.trim(), true) } -> Enter.App
        else -> Enter.Web
    }

    /** Pulse Bar has no Vault, home screen, wallpaper or sticky notes, so those commands don't exist there. */
    fun inPulseBar(p: Parsed): Boolean = when (p) {
        is Parsed.Act -> p.action !in setOf(
            Assistant.Action.SecureScreenshot, Assistant.Action.SecureVideo, Assistant.Action.Vault,
            Assistant.Action.KineticSettings, Assistant.Action.Wallpaper,
        )
        is Parsed.Note, is Parsed.Chain, Parsed.Planes -> false
        is Parsed.Three -> p.cmd !is Commands3.Cmd.ListNotes && p.cmd !is Commands3.Cmd.RemoveNote &&
            (p.cmd as? Commands3.Cmd.Tool)?.which !in setOf("planes", "help", "flights", "boardingpass")
        else -> true
    }
}
