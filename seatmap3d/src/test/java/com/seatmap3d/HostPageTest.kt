package com.seatmap3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val WIDGET = "https://widget.test/"
private const val ORIGIN = "https://tickets.example.com"
private val options = SeatMap3DOptions(publicKey = "pk_test_1", externalEvent = "show-1", origin = ORIGIN, widgetUrl = WIDGET)

private fun scriptsOf(html: String): List<String> =
  Regex("<script>([\\s\\S]*?)</script>").findAll(html).map { it.groupValues[1] }.toList()

/** `\u` followed by [hex], as JSON escapes a character. */
private fun u(hex: String) = "\\" + "u" + hex

class HostPageTest {
  @Test
  fun theGeneratedEmbedScriptIsTheIifeBuildAndNamesItsDefaultWidgetUrl() {
    assertTrue(EMBED_SCRIPT.startsWith("var SeatMap3D="))
    assertTrue(DEFAULT_WIDGET_URL.startsWith("https://"))
  }

  @Test
  fun thePageHasTheEmbedScriptThenTheBridgeToTheAndroidObject() {
    val html = HostPage.html(options, "tok")
    assertTrue(html.startsWith("<!DOCTYPE html>"))
    assertTrue(html.endsWith("</html>\n"))
    val scripts = scriptsOf(html)
    assertEquals(2, scripts.size)
    assertEquals(EMBED_SCRIPT, scripts[0])
    val bridge = scripts[1]
    assertTrue(bridge.contains("window.SeatMap3DAndroid.postMessage(message)"))
    assertTrue(bridge.contains("var token = \"tok\";"))
    assertTrue(bridge.contains("token: token, type: type"))
    assertTrue(bridge.contains("window.SeatMap3D.render("))
    assertTrue(bridge.contains("height: '100%'"))
    assertTrue(bridge.contains("window.SeatMap3DHost = {"))
    assertTrue(bridge.contains("post('hostReady', null)"))
    assertTrue(bridge.contains("code: 'invalid_options'"))
    for (callback in listOf("onReady", "onSelectionChange", "onCheckout", "onHoldExpired", "onError", "onSeatView")) {
      assertTrue(callback, bridge.contains("$callback: function"))
    }
  }

  @Test
  fun renderGetsOnlyTheValuesThatWereSet() {
    assertEquals(mapOf("publicKey" to "pk_test_1", "externalEvent" to "show-1", "widgetUrl" to WIDGET), HostPage.renderConfig(options))
    assertEquals(
      mapOf(
        "publicKey" to "pk_live_1", "event" to "evt_1", "lang" to "ar", "theme" to "dark", "accent" to "#1e88e5",
        "maxSeats" to 4, "title" to "Seats",
      ),
      HostPage.renderConfig(
        SeatMap3DOptions(
          publicKey = "pk_live_1", event = "evt_1", origin = ORIGIN, lang = SeatMap3DLang.AR, theme = SeatMap3DTheme.DARK,
          accent = 0xFF1E88E5.toInt(), maxSeats = 4, title = "Seats",
        ),
      ),
    )
    assertEquals(mapOf("publicKey" to "pk"), HostPage.renderConfig(SeatMap3DOptions(publicKey = "pk", event = "", origin = ORIGIN, maxSeats = 0)))
    val config = scriptsOf(HostPage.html(options.copy(accent = 0x801E88E5.toInt(), maxSeats = 3), "t"))[1]
    assertTrue(config, config.contains("var config = {\"publicKey\":\"pk_test_1\",\"externalEvent\":\"show-1\",\"accent\":\"#1e88e5\",\"maxSeats\":3,\"widgetUrl\":\"https://widget.test/\"};"))
  }

  @Test
  fun modeVenueAndLayoutGoToRenderOnlyWhenSet() {
    assertEquals(
      mapOf("publicKey" to "pk", "externalEvent" to "x"),
      HostPage.renderConfig(
        SeatMap3DOptions(publicKey = "pk", externalEvent = "x", mode = SeatMap3DMode.BOOK, venue = "", layout = "", origin = ORIGIN),
      ),
    )
    assertEquals(
      mapOf("publicKey" to "pk", "externalEvent" to "x", "mode" to "view"),
      HostPage.renderConfig(SeatMap3DOptions(publicKey = "pk", externalEvent = "x", mode = SeatMap3DMode.VIEW, origin = ORIGIN)),
    )
    val venue = SeatMap3DOptions(
      publicKey = "pk", mode = SeatMap3DMode.VIEW, venue = "ven_shoham_arts", layout = "lay_main", origin = ORIGIN, maxSeats = 4,
    )
    assertEquals(
      mapOf("publicKey" to "pk", "mode" to "view", "venue" to "ven_shoham_arts", "layout" to "lay_main", "maxSeats" to 4),
      HostPage.renderConfig(venue),
    )
    val config = scriptsOf(HostPage.html(venue.copy(widgetUrl = WIDGET), "t"))[1]
    assertTrue(
      config,
      config.contains(
        "var config = {\"publicKey\":\"pk\",\"mode\":\"view\",\"venue\":\"ven_shoham_arts\",\"layout\":\"lay_main\"," +
          "\"maxSeats\":4,\"widgetUrl\":\"https://widget.test/\"};",
      ),
    )
    val bridge = scriptsOf(HostPage.html(options, "t"))[1]
    for (key in listOf("mode", "venue", "layout")) assertFalse(key, bridge.contains("\"$key\""))
  }

  @Test
  fun viewModeAcceptsAVenueAndBookModeRefusesOne() {
    val venue = SeatMap3DOptions(publicKey = "pk", mode = SeatMap3DMode.VIEW, venue = "ven_shoham_arts", origin = ORIGIN)
    assertEquals(SeatMap3DOptions.Validation.Valid(ORIGIN), venue.validate())
    assertEquals(SeatMap3DOptions.Validation.Valid(ORIGIN), options.copy(mode = SeatMap3DMode.VIEW).validate())
    assertEquals(
      SeatMap3DOptions.Validation.Invalid(
        SeatMap3DError(
          "invalid_options",
          "SeatMap3D: a venue alone can only be shown in view mode (mode: 'view'); to sell seats give event or externalEvent",
        ),
      ),
      venue.copy(mode = SeatMap3DMode.BOOK).validate(),
    )
    assertEquals(
      SeatMap3DOptions.Validation.Invalid(SeatMap3DError("invalid_options", "SeatMap3D: give event, externalEvent or venue")),
      venue.copy(venue = "").validate(),
    )
    // The embed script makes the same checks, with the same messages.
    assertTrue(EMBED_SCRIPT.contains("SeatMap3D: give event, externalEvent or venue"))
    assertTrue(
      EMBED_SCRIPT.contains("a venue alone can only be shown in view mode (mode: 'view'); to sell seats give event or externalEvent"),
    )
  }

  @Test
  fun twoModes() {
    assertEquals(listOf("book", "view"), SeatMap3DMode.entries.map { it.code })
    assertEquals(SeatMap3DMode.VIEW, SeatMap3DMode.fromCode("view"))
    assertEquals(SeatMap3DMode.BOOK, SeatMap3DMode.fromCode("book"))
    assertEquals(SeatMap3DMode.BOOK, SeatMap3DMode.fromCode(null))
    assertEquals(SeatMap3DMode.BOOK, SeatMap3DMode.fromCode("other"))
  }

  @Test
  fun noLangIsPassedWhenNoneIsGivenSoTheDashboardLanguageApplies() {
    assertFalse(scriptsOf(HostPage.html(options, "t"))[1].contains("\"lang\""))
    assertTrue(scriptsOf(HostPage.html(options.copy(lang = SeatMap3DLang.FR), "t"))[1].contains("\"lang\":\"fr\""))
  }

  @Test
  fun valuesCannotCloseTheScriptElement() {
    val title = "</script><script>alert(1)</script><!--"
    val html = HostPage.html(SeatMap3DOptions(publicKey = "pk", externalEvent = "x", origin = ORIGIN, title = title), "t")
    assertEquals(2, scriptsOf(html).size)
    assertFalse(html.contains("<script>alert"))
    val lt = u("003c")
    assertTrue(html.contains("\"title\":\"$lt/script>${lt}script>alert(1)$lt/script>$lt!--\""))
    assertEquals("a(\"<\\/SCRIPT>\");b(\"<\\x21--\")", HostPage.inlineScript("a(\"</SCRIPT>\");b(\"<!--\")"))
    val separator = String(Character.toChars(0x2028))
    assertEquals("{\"a\":\"${lt}b>${u("2028")}\\n\\\"\"}", HostPage.scriptJson(mapOf("a" to "<b>$separator\n\"")))
  }

  @Test
  fun normalizeOriginAcceptsRegisteredHttpsOriginsAndLocalTestOriginsOnly() {
    assertEquals("https://tickets.example.com", HostPage.normalizeOrigin("https://Tickets.Example.com/"))
    assertEquals("https://tickets.example.com", HostPage.normalizeOrigin("https://tickets.example.com:443"))
    assertEquals("https://tickets.example.com:8443", HostPage.normalizeOrigin("https://tickets.example.com:8443"))
    assertEquals("http://localhost:5173", HostPage.normalizeOrigin("http://localhost:5173"))
    assertEquals("http://127.0.0.1:8080", HostPage.normalizeOrigin("http://127.0.0.1:8080/"))
    assertEquals("http://[::1]:3000", HostPage.normalizeOrigin("http://[::1]:3000"))
    for (bad in listOf(
      "http://tickets.example.com",
      "https://tickets.example.com/shows",
      "tickets.example.com",
      "https://",
      "https://a.com?x=1",
      "https://a.com#x",
      "https://u:p@a.com",
      "https://a b.com",
      "file:///index.html",
      "",
    )) {
      assertNull(bad, HostPage.normalizeOrigin(bad))
    }
    assertEquals("https://tickets.example.com/", HostPage.baseUrlFor("https://tickets.example.com"))
  }

  @Test
  fun onlyTheHostPageAndTheWidgetOriginMayLoadInTheMainFrame() {
    assertTrue(HostPage.isAllowedNavigation("https://tickets.example.com/", ORIGIN, WIDGET))
    assertTrue(HostPage.isAllowedNavigation("https://tickets.example.com", ORIGIN, WIDGET))
    assertTrue(HostPage.isAllowedNavigation("about:blank", ORIGIN, WIDGET))
    assertTrue(HostPage.isAllowedNavigation("https://widget.test/?pk=pk_test_1&embed=1", ORIGIN, WIDGET))
    assertFalse(HostPage.isAllowedNavigation("https://tickets.example.com/other", ORIGIN, WIDGET))
    assertFalse(HostPage.isAllowedNavigation("https://tickets.example.com/?x=1", ORIGIN, WIDGET))
    assertFalse(HostPage.isAllowedNavigation("https://www.openstreetmap.org/copyright", ORIGIN, WIDGET))
    assertFalse(HostPage.isAllowedNavigation("javascript:alert(1)", ORIGIN, WIDGET))
  }

  @Test
  fun optionsAreValidatedAsTheEmbedValidatesThem() {
    assertEquals(SeatMap3DOptions.Validation.Valid(ORIGIN), options.validate())
    val badOrigin = options.copy(origin = "http://tickets.example.com").validate() as SeatMap3DOptions.Validation.Invalid
    assertEquals(
      SeatMap3DError(
        "invalid_options",
        "SeatMap3D: origin must be https://host[:port] (registered for your site) or http://localhost:<port>; got \"http://tickets.example.com\"",
      ),
      badOrigin.error,
    )
    assertEquals(
      SeatMap3DOptions.Validation.Invalid(SeatMap3DError("invalid_options", "SeatMap3D: publicKey is required")),
      options.copy(publicKey = "").validate(),
    )
    assertEquals(
      SeatMap3DOptions.Validation.Invalid(SeatMap3DError("invalid_options", "SeatMap3D: give event or externalEvent")),
      options.copy(externalEvent = null, event = "").validate(),
    )
  }

  @Test
  fun whatReloadsAndWhatSwitchesInPlace() {
    assertFalse(options.copy(lang = SeatMap3DLang.EN, theme = SeatMap3DTheme.DARK).needsReload(options))
    for (changed in listOf(
      options.copy(publicKey = "pk_test_2"),
      options.copy(event = "evt_2"),
      options.copy(externalEvent = "show-2"),
      options.copy(mode = SeatMap3DMode.VIEW),
      options.copy(venue = "ven_shoham_arts"),
      options.copy(layout = "lay_main"),
      options.copy(origin = "https://other.example.com"),
      options.copy(accent = 0xFFFF0000.toInt()),
      options.copy(maxSeats = 2),
      options.copy(widgetUrl = null),
      options.copy(title = "Seats"),
    )) {
      assertTrue(changed.toString(), changed.needsReload(options))
    }
    // Alpha is dropped, so it alone does not reload.
    assertFalse(options.copy(accent = 0x80FF0000.toInt()).needsReload(options.copy(accent = 0xFFFF0000.toInt())))
  }

  @Test
  fun accentColorsBecomeRgbHexWithoutAlpha() {
    assertEquals("#ff8000", AccentColor.hex(0xFFFF8000.toInt()))
    assertEquals("#1e88e5", AccentColor.hex(0x001E88E5))
    assertEquals("#f2b630", AccentColor.hex(0x4DF2B630))
    assertEquals("#000000", AccentColor.hex(0xFF000000.toInt()))
    assertEquals("#ffffff", AccentColor.hex(-1))
  }

  @Test
  fun sixLanguagesTwoOfThemRightToLeft() {
    assertEquals(listOf("he", "en", "ar", "ru", "fr", "hi"), SeatMap3DLang.entries.map { it.code })
    assertEquals(listOf(SeatMap3DLang.HE, SeatMap3DLang.AR), SeatMap3DLang.entries.filter { it.isRtl })
    assertEquals(SeatMap3DLang.HI, SeatMap3DLang.fromCode("hi"))
    assertNull(SeatMap3DLang.fromCode("xx"))
    assertEquals(listOf("auto", "light", "dark"), SeatMap3DTheme.entries.map { it.code })
  }
}
