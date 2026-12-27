package com.kinetic.launcher.search

import com.kinetic.launcher.ui.Assistant
import com.kinetic.launcher.ui.Commands3
import com.kinetic.launcher.ui.KineticCommands.Parsed

/** Small decisions of island search, kept apart so they can be tested. */
object SearchRules {
    enum class Enter { Nothing, Command, App, Ask, Web }

    /** What the keyboard's Search key does. Answers just stay on screen. */
    fun enter(query: String, hasCommand: Boolean, isAnswer: Boolean, hasSum: Boolean, topApp: String?, ai: Boolean = false, online: Boolean = false): Enter = when {
        query.isBlank() -> Enter.Nothing
        hasCommand -> if (isAnswer) Enter.Nothing else Enter.Command
        hasSum -> Enter.Nothing
        // Only when the app really is what you typed: "map of poland" is a web search.
        topApp != null && topApp.split(' ', '-', '.').plus(topApp).any { it.startsWith(query.trim(), true) } -> Enter.App
        ai && isQuestion(query) && !needsPage(query) && (online || !needsLive(query)) -> Enter.Ask
        else -> Enter.Web
    }

    private val STARTS = setOf(
        "who", "whos", "who's", "what", "whats", "what's", "when", "where", "why", "how", "which", "whose", "is", "are", "was", "were", "do", "does", "did",
        "can", "could", "should", "would", "will", "explain", "define", "describe", "compare", "write", "summarize", "suggest", "give", "tell", "help", "name", "list",
    )

    /** Does it read like something to answer, rather than something to look up or open? */
    fun isQuestion(query: String): Boolean {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 2) return false
        return query.trim().endsWith("?") || (words.size >= 3 && words[0] in STARTS)
    }

    private val LIVE = Regex("\\b(today|tonight|tomorrow|yesterday|now|currently|current|latest|recent|news|weather|forecast|this (week|weekend|month|year)|20(2[6-9]|3\\d))\\b")
    private val PAGE = Regex("\\b(scores?|who won (the )?(\\w+ ){0,3}(game|match|race|fight)|last night|prices?|cost|stock|open now|open today|near me|nearby|traffic|tickets?|showtimes|release date)\\b")

    /** Things that change: only worth asking the AI if it may look them up. */
    fun needsLive(query: String): Boolean = LIVE.containsMatchIn(query.lowercase()) || needsPage(query)

    /** Scores, prices, what's open: none of the AI's lookups have these, so the web is the better answer. */
    fun needsPage(query: String): Boolean = PAGE.containsMatchIn(query.lowercase())

    /** The last few exchanges, short enough for the model to keep in mind. */
    fun remember(all: List<Pair<String, String>>, most: Int = 6, letters: Int = 4000): List<Pair<String, String>> {
        val out = ArrayDeque<Pair<String, String>>()
        var used = 0
        for (t in all.asReversed()) {
            used += t.first.length + t.second.length
            if (out.size == most || used > letters) break
            out.addFirst(t)
        }
        return out
    }

    /** Takes out the symbols models use for formatting. */
    fun plain(text: String): String = text
        .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
        .replace("**", "").replace("__", "").replace("`", "")
        .replace(Regex("(?m)^(\\s*)[*-]\\s+"), "$1\u2022 ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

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
