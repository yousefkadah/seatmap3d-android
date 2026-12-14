// Messages between the host page and the app. The page relays the embed's callbacks, so the
// payloads are the embed protocol's (packages/embed/src/protocol.ts); they are checked and
// normalized here because they cross the bridge as strings.
package com.seatmap3d

import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** A message from the host page. */
internal sealed interface BridgeMessage {
  /** The host page ran its script and accepts commands. */
  data object HostReady : BridgeMessage
  data class Ready(val ready: SeatMap3DReady) : BridgeMessage
  data class SelectionChanged(val selection: SeatMap3DSelection) : BridgeMessage
  data class Checkout(val selection: SeatMap3DSelection) : BridgeMessage
  data object HoldExpired : BridgeMessage
  data class Error(val error: SeatMap3DError) : BridgeMessage
  /** View mode: a visitor opened the view from a seat. */
  data class SeatView(val seat: SeatMap3DViewedSeat) : BridgeMessage

  companion object {
    /**
     * Reads a message the host page posted, or returns null for anything else (malformed JSON,
     * another source, another page's [token], unknown types). Prices stay integers in the
     * currency's minor unit.
     */
    fun parse(raw: String, token: String?): BridgeMessage? {
      val json = try {
        JSONTokener(raw).nextValue()
      } catch (e: JSONException) {
        return null
      } as? JSONObject ?: return null
      if (json.opt("source") != HostPage.BRIDGE_SOURCE) return null
      if ((json.opt("v") as? Number)?.toDouble() != HostPage.BRIDGE_VERSION.toDouble()) return null
      if (token != null && json.opt("token") != token) return null
      val payload = json.opt("payload")
      return when (json.opt("type") as? String) {
        "hostReady" -> HostReady
        "holdExpired" -> HoldExpired
        "ready" -> SeatMap3DReady.fromJson(payload)?.let(::Ready)
        "selectionChanged" -> SeatMap3DSelection.fromJson(payload)?.let(::SelectionChanged)
        "checkout" -> SeatMap3DSelection.fromJson(payload)?.let(::Checkout)
        "error" -> SeatMap3DError.fromJson(payload)?.let(::Error)
        "seatView" -> SeatMap3DViewedSeat.fromJson(payload)?.let(::SeatView)
        else -> null
      }
    }
  }
}

/** The JavaScript that runs commands on the host page. Each does nothing if the page isn't there. */
internal object HostCommand {
  fun script(method: String, argument: String? = null): String {
    val arg = argument?.let(HostPage::scriptJson).orEmpty()
    return "window.${HostPage.HOST_OBJECT}&&window.${HostPage.HOST_OBJECT}.$method($arg);true;"
  }

  fun setLang(lang: SeatMap3DLang): String = script("setLang", lang.code)
  fun setTheme(theme: SeatMap3DTheme): String = script("setTheme", theme.code)
  fun clearSelection(): String = script("clearSelection")
}
