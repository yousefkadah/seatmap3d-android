package com.seatmap3d

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

private const val TOKEN = "t0ken"

private fun wire(type: String, payload: Any? = null, extra: Map<String, Any?> = emptyMap()): String {
  val message = JSONObject()
    .put("source", "seatmap3d-bridge")
    .put("v", 1)
    .put("token", TOKEN)
    .put("type", type)
    .put("payload", payload ?: JSONObject.NULL)
  extra.forEach { (k, v) -> message.put(k, v ?: JSONObject.NULL) }
  return message.toString()
}

private val seat = JSONObject()
  .put("id", "B3-12-7")
  .put("section", "B3")
  .put("sectionLabel", "Block 3")
  .put("row", 12)
  .put("number", 7)
  .put("rowLabel", "12")
  .put("seatLabel", "7")
  .put("tier", "premium")
  .put("tierLabel", "Premium")
  .put("price", 24900)

private fun parse(raw: String) = BridgeMessage.parse(raw, TOKEN)

/** Plain Kotlin values for JSON, so objects compare by content and 12 equals 12L. */
private fun plain(value: Any?): Any? = when (value) {
  is JSONObject -> value.keys().asSequence().associateWith { plain(value.opt(it)) }
  is JSONArray -> (0 until value.length()).map { plain(value.opt(it)) }
  is Number -> value.toDouble()
  JSONObject.NULL -> null
  else -> value
}

private fun assertJsonEquals(expected: JSONObject, actual: JSONObject) {
  assertEquals(plain(expected), plain(actual))
}

class BridgeTest {
  @Test
  fun hostReadyAndHoldExpiredCarryNoPayload() {
    assertEquals(BridgeMessage.HostReady, parse(wire("hostReady")))
    assertEquals(BridgeMessage.HoldExpired, parse(wire("holdExpired")))
  }

  @Test
  fun readyNamesTheEventAndTheLanguageTheWidgetShows() {
    val payload = JSONObject().put("eventId", "evt_1").put("eventName", "Show").put("venueName", "Hall").put("lang", "hi")
    val ready = (parse(wire("ready", payload)) as BridgeMessage.Ready).ready
    assertEquals(SeatMap3DReady("evt_1", "Show", "Hall", "hi"), ready)
    assertEquals(SeatMap3DLang.HI, ready.lang)
    val future = (parse(wire("ready", JSONObject().put("eventId", "e").put("lang", "de"))) as BridgeMessage.Ready).ready
    assertNull(future.lang)
    assertEquals("de", future.langCode)
    // A widget that does not send the mode, venue or layout sells seats.
    assertEquals(SeatMap3DMode.BOOK, future.mode)
    assertEquals("", future.venueId)
    assertEquals("", future.layoutId)
  }

  @Test
  fun aViewOnlyVenueIsReadyWithoutAnEvent() {
    val payload = JSONObject()
      .put("eventId", "").put("eventName", "").put("venueName", "Shoham Arts").put("lang", "he")
      .put("mode", "view").put("venueId", "ven_shoham_arts").put("layoutId", "lay_main").put("somethingNew", true)
    val ready = (parse(wire("ready", payload)) as BridgeMessage.Ready).ready
    assertEquals(SeatMap3DReady("", "", "Shoham Arts", "he", SeatMap3DMode.VIEW, "ven_shoham_arts", "lay_main"), ready)
    val booking = JSONObject().put("eventId", "evt_1").put("lang", "en").put("mode", "book").put("venueId", "ven_1").put("layoutId", "lay_1")
    assertEquals(
      SeatMap3DReady("evt_1", "", "", "en", SeatMap3DMode.BOOK, "ven_1", "lay_1"),
      (parse(wire("ready", booking)) as BridgeMessage.Ready).ready,
    )
  }

  @Test
  fun selectionAndCheckoutAreTypedWithPricesInMinorUnits() {
    val payload = JSONObject()
      .put("holdId", "hld_1")
      .put("seats", JSONArray().put(seat))
      .put("total", 24900)
      .put("currency", "AED")
      .put("expiresAt", "2027-07-14T18:10:00Z")
    for (type in listOf("selectionChanged", "checkout")) {
      val selection = when (val message = parse(wire(type, payload))) {
        is BridgeMessage.SelectionChanged -> message.selection.also { assertEquals("selectionChanged", type) }
        is BridgeMessage.Checkout -> message.selection.also { assertEquals("checkout", type) }
        else -> throw AssertionError("$type parsed as $message")
      }
      assertEquals("hld_1", selection.holdId)
      assertEquals(24900L, selection.total)
      assertEquals("AED", selection.currency)
      assertEquals(Date(1_815_588_600_000L), selection.expiresAt)
      assertEquals(
        listOf(SeatMap3DSeat("B3-12-7", "B3", "Block 3", 12, 7, "12", "7", "premium", "Premium", 24900)),
        selection.seats,
      )
      assertJsonEquals(seat, selection.seats.single().toJson())
      assertJsonEquals(JSONObject(payload.toString()).put("expiresAt", "2027-07-14T18:10:00.000Z"), selection.toJson())
    }
  }

  @Test
  fun expiresAtReadsFractionsAndOffsets() {
    assertEquals(Date(1_815_588_600_250L), Iso8601.parse("2027-07-14T18:10:00.250Z"))
    assertEquals(Date(1_815_588_600_000L), Iso8601.parse("2027-07-14T21:10:00+03:00"))
    assertEquals(Date(1_815_588_600_000L), Iso8601.parse("2027-07-14T13:10:00-0500"))
    assertNull(Iso8601.parse("2027-02-30T18:10:00Z"))
    assertNull(Iso8601.parse("not a date"))
    assertEquals("2027-07-14T18:10:00.250Z", Iso8601.format(Date(1_815_588_600_250L)))
  }

  @Test
  fun anEmptySelectionHasNoHold() {
    val payload = JSONObject()
      .put("holdId", JSONObject.NULL)
      .put("seats", JSONArray())
      .put("total", 0)
      .put("currency", "ILS")
      .put("expiresAt", JSONObject.NULL)
    val selection = (parse(wire("selectionChanged", payload)) as BridgeMessage.SelectionChanged).selection
    assertNull(selection.holdId)
    assertTrue(selection.isEmpty)
    assertEquals(0L, selection.total)
    assertNull(selection.expiresAt)
  }

  @Test
  fun payloadsAreNormalized() {
    val payload = JSONObject()
      .put("holdId", "hld_2")
      .put(
        "seats",
        JSONArray()
          .put(JSONObject().put("id", "A-1-1").put("row", 1).put("number", 1).put("price", 12000.4))
          .put(JSONObject().put("nope", true))
          .put("x"),
      )
      .put("total", "12000")
      .put("currency", "AED")
      .put("expiresAt", "not a date")
    val selection = (parse(wire("checkout", payload)) as BridgeMessage.Checkout).selection
    assertEquals(listOf(SeatMap3DSeat("A-1-1", "", "", 1, 1, "1", "1", "", "", 12000)), selection.seats)
    assertEquals(0L, selection.total)
    assertNull(selection.expiresAt)
  }

  @Test
  fun errorsCarryACodeAndAMessage() {
    val error = (parse(wire("error", JSONObject().put("code", "hold_failed").put("message", "Seat taken"))) as BridgeMessage.Error).error
    assertEquals(SeatMap3DError("hold_failed", "Seat taken"), error)
    assertEquals(SeatMap3DError("unknown", ""), (parse(wire("error", JSONObject())) as BridgeMessage.Error).error)
  }

  @Test
  fun aViewedSeatCarriesItsPrintedLabels() {
    val payload = JSONObject()
      .put("id", "hall-3-א")
      .put("section", "hall")
      .put("sectionLabel", "Hall")
      .put("row", 3)
      .put("number", 1)
      .put("rowLabel", "ג")
      .put("seatLabel", "א")
    val viewed = (parse(wire("seatView", JSONObject(payload.toString()).put("somethingNew", true))) as BridgeMessage.SeatView).seat
    assertEquals(SeatMap3DViewedSeat("hall-3-א", "hall", "Hall", 3, 1, "ג", "א"), viewed)
    assertJsonEquals(payload, viewed.toJson())

    // Labels fall back to the numbers, and the section's label to its id.
    val plain = JSONObject().put("id", "B-12-7").put("section", "B").put("row", 12).put("number", 7)
    assertEquals(
      BridgeMessage.SeatView(SeatMap3DViewedSeat("B-12-7", "B", "B", 12, 7, "12", "7")),
      parse(wire("seatView", plain)),
    )
  }

  @Test
  fun anythingElseIsIgnored() {
    for (raw in listOf(
      "not json",
      "\"string\"",
      "null",
      "",
      JSONObject().put("type", "checkout").put("payload", JSONObject()).toString(),
      wire("checkout", JSONObject(), mapOf("source" to "seatmap3d")),
      wire("checkout", JSONObject(), mapOf("v" to 2)),
      wire("somethingNew", JSONObject()),
      wire("checkout"),
      wire("ready", "he"),
      wire("error"),
      wire("seatView"),
      wire("seatView", JSONObject().put("row", 1).put("number", 1)),
    )) {
      assertNull(raw, parse(raw))
    }
  }

  @Test
  fun messagesFromAnotherPageOrFrameAreIgnored() {
    assertNull(parse(wire("checkout", JSONObject(), mapOf("token" to "other"))))
    assertNull(parse(wire("hostReady", null, mapOf("token" to null))))
    // Without an expected token (not used by the view), the token is not checked.
    assertEquals(BridgeMessage.HostReady, BridgeMessage.parse(wire("hostReady", null, mapOf("token" to "other")), null))
  }

  @Test
  fun commandScriptsDoNothingWithoutTheHostPage() {
    assertEquals("window.SeatMap3DHost&&window.SeatMap3DHost.setLang(\"en\");true;", HostCommand.setLang(SeatMap3DLang.EN))
    assertEquals("window.SeatMap3DHost&&window.SeatMap3DHost.setTheme(\"dark\");true;", HostCommand.setTheme(SeatMap3DTheme.DARK))
    assertEquals("window.SeatMap3DHost&&window.SeatMap3DHost.clearSelection();true;", HostCommand.clearSelection())
  }

  @Test
  fun theControllerQueuesTheLatestCallOfEachKindUntilThePageIsReady() {
    val controller = SeatMap3DController()
    assertFalse(controller.isAttached)
    controller.setLang(SeatMap3DLang.HE)
    controller.setTheme(SeatMap3DTheme.DARK)
    controller.setLang(SeatMap3DLang.EN)
    val ran = mutableListOf<String>()
    controller.attach { ran += it }
    assertTrue(controller.isAttached)
    assertEquals(listOf(HostCommand.setTheme(SeatMap3DTheme.DARK), HostCommand.setLang(SeatMap3DLang.EN)), ran)
    controller.clearSelection()
    assertEquals(HostCommand.clearSelection(), ran.last())
    assertEquals(SeatMap3DLang.EN, controller.shownLang)

    // A new page forgets the old one and anything waiting for it.
    controller.reset(lang = SeatMap3DLang.AR)
    assertFalse(controller.isAttached)
    assertEquals(SeatMap3DLang.AR, controller.shownLang)
    controller.clearSelection()
    ran.clear()
    controller.reset()
    controller.attach { ran += it }
    assertEquals(emptyList<String>(), ran)
  }

  @Test
  fun aNewControllerTakesOverWhatTheOldOneShowed() {
    val old = SeatMap3DController()
    old.attach { }
    old.setTheme(SeatMap3DTheme.LIGHT)
    val new = SeatMap3DController()
    new.takeOver(old)
    assertEquals(SeatMap3DTheme.LIGHT, new.shownTheme)
    assertFalse(old.isAttached)
    assertFalse(new.isAttached)
  }
}
