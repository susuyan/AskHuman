package com.naituw.humaninloop.webview

import org.json.JSONObject

/**
 * Controls how the HTML sandbox renders a document, matching iOS `HtmlPageLook.swift` and Desktop
 * `htmlSandboxTokens.ts` 1:1.
 */
sealed interface HtmlPageLook {
    /**
     * Renders the page as authored (like a browser tab): provides opt-in theme variables without
     * forcing a color-scheme or foreground/background override. Used for `.html` attachments and
     * manual ` ```html ` previews.
     */
    data object Paper : HtmlPageLook

    /**
     * Expanded view of an automatic ` ```html preview ` block: preserves the exact host theme
     * tokens and scheme that the message view published to it.
     */
    data class Themed(
        val tokens: String,
        val dark: Boolean,
    ) : HtmlPageLook

    /** Fixed scheme for [Themed] looks; `null` for [Paper] (which follows app dark mode). */
    val fixedDark: Boolean?
        get() = when (this) {
            Paper -> null
            is Themed -> dark
        }

    val cacheKey: String
        get() = when (this) {
            Paper -> "p"
            is Themed -> "t${if (dark) "d" else "l"}${tokens.hashCode()}"
        }

    val schemeMeta: String
        get() = when (this) {
            Paper -> ""
            is Themed -> "<meta name=\"color-scheme\" content=\"${if (dark) "dark" else "light"}\">\n"
        }

    fun css(dark: Boolean, padding: String, fontSizePx: Double? = null): String = when (this) {
        Paper -> {
            ":where(:root){${legacyVars(dark)} ${tokenDeclarations(dark, fontSizePx)}}" +
                ":where(html,body){font-family:system-ui,\"Roboto\",\"Noto Sans CJK SC\",sans-serif;line-height:1.5;}" +
                ":where(body){margin:0;padding:$padding;}"
        }

        is Themed -> {
            val scheme = if (this.dark) "dark" else "light"
            ":root{color-scheme:$scheme;${legacyVars(this.dark)} $tokens}" +
                ":where(html){background:var(--background);}" +
                ":where(html,body){color:var(--foreground);font-family:var(--font-sans);font-size:var(--font-size-base);line-height:1.5;}" +
                ":where(body){margin:0;padding:$padding;}" +
                ":where(a){color:var(--link);}"
        }
    }

    companion object {
        const val OFFLINE_CSP: String =
            "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; " +
                "img-src data:; font-src data:; connect-src 'none'; media-src 'none'; " +
                "object-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'"

        private const val MAX_TOKENS_BYTES = 16_384

        /**
         * Reads the look requested by an `expand` payload from `render.js`. Rejects anything
         * that is not a plain list of CSS custom property declarations.
         */
        fun fromExpandJson(fields: JSONObject): HtmlPageLook {
            if (fields.optStringOrNull("preview") != "auto") return Paper
            val tokens = fields.optStringOrNull("tokens") ?: return Paper
            if (!fields.has("dark") || fields.opt("dark") !is Boolean) return Paper
            if (!isPlainDeclarations(tokens)) return Paper
            return Themed(tokens = tokens, dark = fields.getBoolean("dark"))
        }

        /**
         * Validates custom property declarations so injected text can never break out of `<style>`
         * or open another CSS rule.
         */
        fun isPlainDeclarations(text: String): Boolean {
            if (text.isEmpty() || text.toByteArray(Charsets.UTF_8).size > MAX_TOKENS_BYTES) return false
            if (text.contains("/*")) return false
            for (ch in text) {
                if (ch == '<' || ch == '>' || ch == '{' || ch == '}' || ch == '\\') return false
            }
            return true
        }

        fun legacyVars(dark: Boolean): String = if (dark) {
            "--ah-bg:#1e1e20;--ah-surface:#28282c;--ah-text:rgba(255,255,255,0.92);" +
                "--ah-muted:rgba(255,255,255,0.58);--ah-border:rgba(255,255,255,0.12);--ah-accent:#0a84ff;"
        } else {
            "--ah-bg:#ffffff;--ah-surface:#f5f5f7;--ah-text:rgba(29,29,31,0.92);" +
                "--ah-muted:rgba(29,29,31,0.58);--ah-border:rgba(0,0,0,0.10);--ah-accent:#007aff;"
        }

        /**
         * Emits the full set of shadcn/viz CSS custom properties matching `HtmlPageLook.swift` and
         * `render.js` in exact order and color values.
         */
        fun tokenDeclarations(dark: Boolean, fontSizePx: Double? = null): String {
            val surface = if (dark) "#1c1c1e" else "#ffffff"
            val text = if (dark) "#dedee2" else "#303033"
            val textSecondary = if (dark) "rgba(235, 235, 245, 0.6)" else "rgba(60, 60, 67, 0.6)"
            val link = if (dark) "#75b2ff" else "#1857c8"
            val border = if (dark) "rgba(255, 255, 255, 0.09)" else "rgba(0, 0, 0, 0.08)"
            val controlBorder = if (dark) "rgba(84, 84, 88, 0.65)" else "rgba(60, 60, 67, 0.29)"
            val cardBg = if (dark) "rgba(255, 255, 255, 0.085)" else "rgba(0, 0, 0, 0.05)"
            val bgElevated = if (dark) "rgba(255, 255, 255, 0.08)" else "rgba(0, 0, 0, 0.045)"
            val accent = if (dark) "#0a84ff" else "#007aff"
            val orange = if (dark) "#ff9f0a" else "#ff9500"
            val green = if (dark) "#30d158" else "#34c759"
            val greenInk = if (dark) "#30d158" else "#1c9b41"
            val purple = if (dark) "#bf5af2" else "#af52de"
            val teal = if (dark) "#4cc3d9" else "#2fa8bf"
            val redInk = if (dark) "#ff453a" else "#e02e2a"
            val orangeInk = if (dark) "#ff9f0a" else "#e25507"
            val yellow = if (dark) "#ffd60a" else "#ffcc00"
            val pink = if (dark) "#ff375f" else "#ff2d55"

            val size = if (fontSizePx != null && fontSizePx.isFinite() && fontSizePx > 0.0) {
                val formatted = fontSizePx.toString()
                (if (formatted.endsWith(".0")) formatted.dropLast(2) else formatted) + "px"
            } else {
                "17px"
            }

            return listOf(
                "--background: $surface",
                "--foreground: $text",
                "--card: $cardBg",
                "--card-foreground: $text",
                "--popover: $surface",
                "--popover-foreground: $text",
                "--primary: $accent",
                "--primary-foreground: #ffffff",
                "--secondary: $bgElevated",
                "--secondary-foreground: $text",
                "--muted: $bgElevated",
                "--muted-foreground: $textSecondary",
                "--accent: color-mix(in srgb, $accent 14%, transparent)",
                "--accent-foreground: $text",
                "--destructive: $redInk",
                "--border: $border",
                "--input: $controlBorder",
                "--ring: color-mix(in srgb, $accent 45%, transparent)",
                "--blue: $accent",
                "--orange: $orangeInk",
                "--green: $greenInk",
                "--red: $redInk",
                "--purple: $purple",
                "--yellow: $yellow",
                "--viz-series-1: $accent",
                "--viz-series-2: $orange",
                "--viz-series-3: $green",
                "--viz-series-4: $purple",
                "--viz-series-5: $pink",
                "--viz-series-6: $teal",
                "--link: $link",
                "--font-sans: system-ui, \"Roboto\", \"Noto Sans CJK SC\", -apple-system, \"Segoe UI\", \"Helvetica Neue\", Arial, sans-serif",
                "--font-mono: ui-monospace, \"Roboto Mono\", SFMono-Regular, Menlo, Consolas, monospace",
                "--font-size-base: $size",
                "--radius: 8px",
                "--radius-sm: 6px",
                "--radius-lg: 10px",
            ).joinToString("; ") + ";"
        }

        fun wrapDocument(
            source: String,
            dark: Boolean,
            look: HtmlPageLook = Paper,
            padding: String = "16px",
            fontSizePx: Double? = null,
            csp: String = OFFLINE_CSP,
            extraHead: String = "",
        ): String {
            val effectiveDark = look.fixedDark ?: dark
            val theme = if (effectiveDark) "dark" else "light"
            val css = look.css(dark = effectiveDark, padding = padding, fontSizePx = fontSizePx)
            val inject = buildString {
                append("<meta charset=\"utf-8\">\n")
                append("<meta http-equiv=\"Content-Security-Policy\" content=\"")
                append(csp)
                append("\">\n")
                append("<meta name=\"referrer\" content=\"no-referrer\">\n")
                append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
                append(look.schemeMeta)
                append("<style data-ah-sandbox-theme>")
                append(css)
                append("</style>\n")
                append("<script data-ah-sandbox-theme>if(document.documentElement)document.documentElement.setAttribute(\"data-theme\",\"")
                append(theme)
                append("\");</script>")
                append(extraHead)
            }

            HtmlOpenTag.endIndexOf("head", source)?.let { end ->
                return source.substring(0, end) + "\n" + inject + "\n" + source.substring(end)
            }
            HtmlOpenTag.endIndexOf("html", source)?.let { end ->
                return source.substring(0, end) + "\n<head>\n" + inject + "\n</head>\n" + source.substring(end)
            }
            return "<!doctype html>\n<html data-theme=\"$theme\">\n<head>\n$inject\n</head>\n<body>\n$source\n</body>\n</html>"
        }
    }
}
