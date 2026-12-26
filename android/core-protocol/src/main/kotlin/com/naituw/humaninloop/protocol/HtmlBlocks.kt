@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class HtmlRange(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val start: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val size: Int,
)

@Serializable
data class HtmlGet(
    val assetId: String,
    val ticket: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val ranges: List<HtmlRange>,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ASSET_HTML_GET
    }
}

@Serializable
data class HtmlChunk(
    val assetId: String,
    val ticket: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val index: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val total: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val deflated: Boolean,
    val sha256: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ASSET_HTML_CHUNK
    }
}

/**
 * One content-defined block from an `asset.html.chunk` manifest (`[size:u32 BE, sha256:32]`).
 */
data class HtmlBlock(
    val start: Int,
    val endExclusive: Int,
    val hash: ByteArray,
) {
    val size: Int get() = endExclusive - start

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HtmlBlock) return false
        return start == other.start && endExclusive == other.endExclusive && hash.contentEquals(other.hash)
    }

    override fun hashCode(): Int {
        var result = start
        result = 31 * result + endExclusive
        result = 31 * result + hash.contentHashCode()
        return result
    }

    companion object {
        const val RECORD_BYTES = 36
        const val MIN_BLOCK_BYTES = 4096
        const val MAX_BLOCK_BYTES = 65536

        /**
         * Parses a binary HTML block manifest into verified block descriptors.
         * Mirrors `HtmlBlock.parse` in `AHCore/HtmlDownload.swift`.
         */
        fun parseManifest(map: ByteArray): List<HtmlBlock> {
            if (map.isEmpty() || map.size % RECORD_BYTES != 0) {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid HTML block manifest size ${map.size}")
            }
            val result = ArrayList<HtmlBlock>(map.size / RECORD_BYTES)
            var offset = 0
            var pos = 0
            while (pos < map.size) {
                val sizeLong = ((map[pos].toLong() and 0xFFL) shl 24) or
                    ((map[pos + 1].toLong() and 0xFFL) shl 16) or
                    ((map[pos + 2].toLong() and 0xFFL) shl 8) or
                    (map[pos + 3].toLong() and 0xFFL)
                val isLast = (pos + RECORD_BYTES == map.size)
                if (sizeLong <= 0 || sizeLong > MAX_BLOCK_BYTES || (sizeLong < MIN_BLOCK_BYTES && !isLast) ||
                    offset.toLong() + sizeLong > Wire.MAX_ASSET_BYTES.toLong()
                ) {
                    throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid HTML block size $sizeLong")
                }
                val size = sizeLong.toInt()
                val hash = map.copyOfRange(pos + 4, pos + RECORD_BYTES)
                result.add(HtmlBlock(start = offset, endExclusive = offset + size, hash = hash))
                offset += size
                pos += RECORD_BYTES
            }
            return result
        }
    }
}

/**
 * Finds where an HTML document's `<head>` or `<html>` open tag ends outside comments so the sandbox
 * can inject its CSP and theme ahead of author markup. Mirrors `AHProtocol/HtmlOpenTag.swift`.
 */
object HtmlOpenTag {
    /**
     * Returns the character index just past the `>` of the first `<name ...>` in [html]
     * (ASCII case-insensitive, whole-word tag name, skipping `<!-- ... -->` comments), or `null`.
     */
    fun end(name: String, html: String): Int? {
        val needle = name.lowercase(Locale.ROOT)
        val count = html.length
        var index = 0
        while (index + needle.length < count) {
            if (html[index] != '<') {
                index += 1
                continue
            }
            // Skip from <!-- through --> or end of document.
            if (index + 3 < count &&
                html[index + 1] == '!' &&
                html[index + 2] == '-' &&
                html[index + 3] == '-'
            ) {
                index += 4
                while (index + 2 < count &&
                    (html[index] != '-' || html[index + 1] != '-' || html[index + 2] != '>')
                ) {
                    index += 1
                }
                index = minOf(index + 3, count)
                continue
            }
            if (matches(html, index + 1, needle, count)) {
                var close = index + 1 + needle.length
                while (close < count && html[close] != '>') {
                    close += 1
                }
                return if (close < count) close + 1 else null
            }
            index += 1
        }
        return null
    }

    private fun matches(html: String, start: Int, needle: String, count: Int): Boolean {
        for (pos in needle.indices) {
            val ch = html[start + pos].code
            val lower = if (ch in 0x41..0x5A) ch or 0x20 else ch
            if (lower != needle[pos].code) return false
        }
        val after = start + needle.length
        return after >= count || !isWordChar(html[after].code)
    }

    private fun isWordChar(c: Int): Boolean =
        (c in 0x30..0x39) || (c in 0x41..0x5A) || (c in 0x61..0x7A) || c == 0x5F
}

/**
 * How the reader draws a sandboxed HTML page (`docs/specs/html-annotations.md` H13, H14).
 * Mirrors `AHProtocol/HtmlPageLook.swift`.
 */
sealed class HtmlPageLook {
    data object Paper : HtmlPageLook()
    data class Themed(val tokens: String, val dark: Boolean) : HtmlPageLook()

    val fixedDark: Boolean?
        get() = (this as? Themed)?.dark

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

    fun css(dark: Boolean, padding: String, fontSize: Double? = null): String = when (this) {
        Paper ->
            ":where(:root){${legacyVars(dark)} ${tokenDeclarations(dark, fontSize)}}" +
                ":where(html,body){font-family:-apple-system,BlinkMacSystemFont,\"SF Pro Text\",\"PingFang SC\",sans-serif;line-height:1.5;}" +
                ":where(body){margin:0;padding:$padding;}"
        is Themed ->
            ":root{color-scheme:${if (this.dark) "dark" else "light"};${legacyVars(this.dark)} $tokens}" +
                ":where(html){background:var(--background);}" +
                ":where(html,body){color:var(--foreground);font-family:var(--font-sans);font-size:var(--font-size-base);line-height:1.5;}" +
                ":where(body){margin:0;padding:$padding;}" +
                ":where(a){color:var(--link);}"
    }

    companion object {
        fun asked(fields: Map<String, Any?>): HtmlPageLook {
            if (fields["preview"] as? String != "auto") return Paper
            val tokens = fields["tokens"] as? String ?: return Paper
            val dark = fields["dark"] as? Boolean ?: return Paper
            if (!isPlainDeclarations(tokens)) return Paper
            return Themed(tokens = tokens, dark = dark)
        }

        fun isPlainDeclarations(text: String): Boolean {
            if (text.isEmpty() || text.toByteArray(Charsets.UTF_8).size > 16_384) return false
            if (text.contains("/*")) return false
            for (ch in text) {
                if (ch == '<' || ch == '>' || ch == '{' || ch == '}' || ch == '\\') return false
            }
            return true
        }

        fun legacyVars(dark: Boolean): String = if (dark) {
            "--ah-bg:#1e1e20;--ah-surface:#28282c;--ah-text:rgba(255,255,255,0.92);--ah-muted:rgba(255,255,255,0.58);--ah-border:rgba(255,255,255,0.12);--ah-accent:#0a84ff;"
        } else {
            "--ah-bg:#ffffff;--ah-surface:#f5f5f7;--ah-text:rgba(29,29,31,0.92);--ah-muted:rgba(29,29,31,0.58);--ah-border:rgba(0,0,0,0.10);--ah-accent:#007aff;"
        }

        fun tokenDeclarations(dark: Boolean, fontSize: Double? = null): String {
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
            var size = "17px"
            if (fontSize != null && fontSize.isFinite() && fontSize > 0.0) {
                val value = fontSize.toString()
                size = (if (value.endsWith(".0")) value.dropLast(2) else value) + "px"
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
                "--font-sans: -apple-system, \"SF Pro Text\", system-ui, \"Segoe UI\", \"Helvetica Neue\", Arial, \"PingFang SC\", \"Microsoft YaHei\", sans-serif",
                "--font-mono: ui-monospace, \"SF Mono\", SFMono-Regular, Menlo, Consolas, \"Liberation Mono\", monospace",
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
            padding: String,
            fontSize: Double? = null,
            csp: String,
            extraHead: String = "",
        ): String {
            val effectiveDark = look.fixedDark ?: dark
            val theme = if (effectiveDark) "dark" else "light"
            val css = look.css(dark = effectiveDark, padding = padding, fontSize = fontSize)
            val inject = buildString {
                append("<meta charset=\"utf-8\">\n")
                append("<meta http-equiv=\"Content-Security-Policy\" content=\"").append(csp).append("\">\n")
                append("<meta name=\"referrer\" content=\"no-referrer\">\n")
                append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
                append(look.schemeMeta)
                append("<style data-ah-sandbox-theme>").append(css).append("</style>\n")
                append("<script data-ah-sandbox-theme>if(document.documentElement)document.documentElement.setAttribute(\"data-theme\",\"")
                append(theme).append("\");</script>").append(extraHead)
            }
            HtmlOpenTag.end("head", source)?.let { end ->
                return source.substring(0, end) + "\n" + inject + "\n" + source.substring(end)
            }
            HtmlOpenTag.end("html", source)?.let { end ->
                return source.substring(0, end) + "\n<head>\n" + inject + "\n</head>\n" + source.substring(end)
            }
            return "<!doctype html>\n<html data-theme=\"$theme\">\n<head>\n$inject\n</head>\n<body>\n$source\n</body>\n</html>"
        }
    }
}
