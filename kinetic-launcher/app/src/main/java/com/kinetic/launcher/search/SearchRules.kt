package com.kinetic.launcher.search

import com.kinetic.launcher.ui.Assistant
import com.kinetic.launcher.ui.Commands3
import com.kinetic.launcher.ui.KineticCommands.Parsed

/** Small decisions of island search, kept apart so they can be tested. */
object SearchRules {
    enum class Enter { Nothing, Command, App, Ask, Web }

    /** What the keyboard's Search key does. Answers just stay on screen. */
    fun enter(query: String, hasCommand: Boolean, isAnswer: Boolean, hasSum: Boolean, topApp: String?, ai: Boolean = false): Enter = when {
        query.isBlank() -> Enter.Nothing
        hasCommand -> if (isAnswer) Enter.Nothing else Enter.Command
        hasSum -> Enter.Nothing
        // Only when the app really is what you typed: "map of poland" is a web search.
        topApp != null && topApp.split(' ', '-', '.').plus(topApp).any { it.startsWith(query.trim(), true) } -> Enter.App
        ai && isQuestion(query) && !needsLive(query) -> Enter.Ask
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

    private val LIVE = Regex(
        "\\b(today|tonight|tomorrow|yesterday|now|right now|currently|current|latest|recent|news|score|scores|price|prices|stock|weather|forecast|" +
            "open|near me|this (week|weekend|month|year)|who won|release date|traffic|20(2[6-9]|3\\d))\\b",
    )

    /** News, scores, prices: the model on the phone can't know these, so the web is the better answer. */
    fun needsLive(query: String): Boolean = LIVE.containsMatchIn(query.lowercase())

    /** The last few exchanges, short enough for the model to keep in mind. */
    fun remember(all: List<Pair<String, String>>, most: Int = 6, letters: Int = 6000): List<Pair<String, String>> {
        val out = ArrayDeque<Pair<String, String>>()
        var used = 0
        for (t in all.asReversed()) {
            used += t.first.length + t.second.length
            if (out.size == most || used > letters) break
            out.addFirst(t)
        }
        return out
    }

    fun instructions(today: java.time.LocalDate): String =
        "You answer questions in a small search box on a phone. Today is $today. " +
            "Answer in plain text without markdown, in one to three short sentences, unless the user asks for more. " +
            "Use the language of the question. " +
            "You have no internet and can't see the phone, so you don't know current news, weather, prices, scores or events. " +
            "If a question needs those, say so in one sentence and suggest searching the web. " +
            "If you aren't sure of a fact, say that you aren't sure instead of guessing. " +
            "Keep answers suitable for all ages. " +
            "If someone seems to be in danger or thinking of hurting themselves, be kind and urge them to reach emergency services or someone they trust right away."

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
