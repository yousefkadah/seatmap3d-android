// The host page: a small HTML document that the WebView loads with the partner's registered
// origin as its base URL. It runs the embed's own render(), so the widget URL, the `origin`
// parameter, the postMessage protocol and the checkout behave exactly as on a web page.
package com.seatmap3d

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

internal object HostPage {
  /** The JavaScript object the host page posts to (WebMessageListener or JavascriptInterface). */
  const val BRIDGE_OBJECT = "SeatMap3DAndroid"

  /** The object the host page puts on `window` for commands from the app. */
  const val HOST_OBJECT = "SeatMap3DHost"

  /** `source` of every message the host page sends to the app. */
  const val BRIDGE_SOURCE = "seatmap3d-bridge"
  const val BRIDGE_VERSION = 1

  private val localHosts = setOf("localhost", "127.0.0.1", "[::1]")

  private fun parse(url: String): URI? = try {
    URI(url.trim())
  } catch (e: URISyntaxException) {
    null
  }

  /** `scheme://host[:port]`, lowercased, without a default port. */
  private fun originOf(uri: URI): String? {
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    val host = uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
    val port = uri.port
    val isDefault = port == -1 || (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
    return "$scheme://$host${if (isDefault) "" else ":$port"}"
  }

  /**
   * The origin the host page runs at, normalized (`https://tickets.example.com`), or null when
   * [origin] isn't one: it must be `https://host[:port]` with no path, or `http://localhost:<port>`
   * (also 127.0.0.1 and [::1]) for testing with a `pk_test_` key.
   */
  fun normalizeOrigin(origin: String): String? {
    val trimmed = origin.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
    val uri = parse(trimmed) ?: return null
    val host = uri.host?.lowercase(Locale.ROOT)
    if (host.isNullOrEmpty() || uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
    val path = uri.rawPath.orEmpty()
    if (path != "" && path != "/") return null
    return when (uri.scheme?.lowercase(Locale.ROOT)) {
      "https" -> originOf(uri)
      "http" -> if (host in localHosts) originOf(uri) else null
      else -> null
    }
  }

  /** The base URL to load the host page with: the origin with a trailing slash. */
  fun baseUrlFor(origin: String): String = "$origin/"

  /**
   * Whether the WebView may load [url] in its main frame. Only the host page itself (its base URL
   * or about:blank) and the widget's own origin are allowed; anything else, such as a link the
   * buyer taps, belongs in the system browser.
   */
  fun isAllowedNavigation(url: String, origin: String, widgetUrl: String): Boolean {
    if (url == "about:blank" || url == "about:srcdoc") return true
    val uri = parse(url) ?: return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != "http" && scheme != "https") return false
    val target = originOf(uri) ?: return false
    if (target == origin && (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") && uri.rawQuery == null) return true
    val widget = parse(widgetUrl)?.let(::originOf) ?: return false
    return target == widget
  }

  /** JSON that is safe inside an inline `<script>`: no `</script>`, no `<!--`, no U+2028/2029. */
  fun scriptJson(value: Any?): String = when (value) {
    null -> "null"
    is String -> quote(value)
    is Number, is Boolean -> value.toString()
    is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (k, v) -> quote(k.toString()) + ":" + scriptJson(v) }
    else -> quote(value.toString())
  }

  private fun quote(s: String): String = buildString(s.length + 2) {
    append('"')
    for (c in s) {
      when {
        c == '"' -> append("\\\"")
        c == '\\' -> append("\\\\")
        c == '\n' -> append("\\n")
        c == '\r' -> append("\\r")
        c == '\t' -> append("\\t")
        c == '<' || c.code < 0x20 || c.code == 0x2028 || c.code == 0x2029 ->
          append(String.format(Locale.ROOT, "\\u%04x", c.code))
        else -> append(c)
      }
    }
    append('"')
  }

  private val closingScript = Regex("</(script)", RegexOption.IGNORE_CASE)

  /** Keeps a script's text from closing its `<script>` element early. */
  fun inlineScript(js: String): String = js.replace(closingScript, "<\\\\/$1").replace("<!--", "<\\x21--")

  /** The render() options: only the values that are set, so render() applies its defaults. */
  fun renderConfig(options: SeatMap3DOptions): Map<String, Any> = buildMap {
    put("publicKey", options.publicKey)
    options.event?.takeIf { it.isNotEmpty() }?.let { put("event", it) }
    options.externalEvent?.takeIf { it.isNotEmpty() }?.let { put("externalEvent", it) }
    // `book` is render()'s default.
    if (options.mode == SeatMap3DMode.VIEW) put("mode", options.mode.code)
    options.venue?.takeIf { it.isNotEmpty() }?.let { put("venue", it) }
    options.layout?.takeIf { it.isNotEmpty() }?.let { put("layout", it) }
    options.lang?.let { put("lang", it.code) }
    options.theme?.let { put("theme", it.code) }
    options.accent?.let { put("accent", AccentColor.hex(it)) }
    options.maxSeats?.takeIf { it > 0 }?.let { put("maxSeats", it) }
    options.widgetUrl?.takeIf { it.isNotEmpty() }?.let { put("widgetUrl", it) }
    options.title?.takeIf { it.isNotEmpty() }?.let { put("title", it) }
  }

  /**
   * The host page's HTML. Every widget callback is relayed to the app through [BRIDGE_OBJECT] as
   * `{ source: 'seatmap3d-bridge', v: 1, token, type, payload }`; `hostReady` says the page can
   * take commands. [token] is new for every page: other frames cannot read it, so the app ignores
   * anything they post.
   */
  fun html(options: SeatMap3DOptions, token: String, script: String = EMBED_SCRIPT): String {
    val bridge = listOf(
      "(function () {",
      "  var config = ${scriptJson(renderConfig(options))};",
      "  var token = ${scriptJson(token)};",
      "  function post(type, payload) {",
      "    var message = JSON.stringify({ source: '$BRIDGE_SOURCE', v: $BRIDGE_VERSION, token: token, type: type, payload: payload === undefined ? null : payload });",
      "    if (window.$BRIDGE_OBJECT) window.$BRIDGE_OBJECT.postMessage(message);",
      "  }",
      "  var handle = null;",
      "  try {",
      "    handle = window.SeatMap3D.render(Object.assign({}, config, {",
      "      container: document.getElementById('seatmap3d'),",
      "      height: '100%',",
      "      onReady: function (p) { post('ready', p); },",
      "      onSelectionChange: function (p) { post('selectionChanged', p); },",
      "      onCheckout: function (p) { post('checkout', p); },",
      "      onHoldExpired: function () { post('holdExpired', null); },",
      "      onError: function (p) { post('error', p); },",
      "      onSeatView: function (p) { post('seatView', p); }",
      "    }));",
      "  } catch (e) {",
      "    post('error', { code: 'invalid_options', message: String((e && e.message) || e) });",
      "  }",
      "  window.$HOST_OBJECT = {",
      "    setLang: function (lang) { if (handle) handle.setLang(lang); },",
      "    setTheme: function (theme) { if (handle) handle.setTheme(theme); },",
      "    clearSelection: function () { if (handle) handle.clearSelection(); }",
      "  };",
      "  post('hostReady', null);",
      "})();",
    ).joinToString("\n")

    return listOf(
      "<!DOCTYPE html>",
      "<html>",
      "<head>",
      "<meta charset=\"utf-8\">",
      "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover\">",
      "<style>",
      "html, body { margin: 0; padding: 0; height: 100%; overflow: hidden; background: transparent; -webkit-tap-highlight-color: transparent; }",
      "#seatmap3d { height: 100%; }",
      "</style>",
      "</head>",
      "<body>",
      "<div id=\"seatmap3d\"></div>",
      "<script>${inlineScript(script)}</script>",
      "<script>${inlineScript(bridge)}</script>",
      "</body>",
      "</html>",
      "",
    ).joinToString("\n")
  }
}
