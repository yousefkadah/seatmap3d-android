package com.seatmap3d

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

/** The widget's languages. */
public enum class SeatMap3DLang(
  /** The code the widget uses, such as `he`. */
  public val code: String,
) {
  HE("he"),
  EN("en"),
  AR("ar"),
  RU("ru"),
  FR("fr"),
  HI("hi");

  /** Whether the language is written right to left (Hebrew, Arabic). */
  public val isRtl: Boolean get() = this == HE || this == AR

  public companion object {
    /** The language for [code], or null if the widget reports one this version doesn't know. */
    @JvmStatic
    public fun fromCode(code: String?): SeatMap3DLang? = entries.firstOrNull { it.code == code }
  }
}

/** The widget's color theme. [AUTO] follows the buyer's device and is the widget's default. */
public enum class SeatMap3DTheme(public val code: String) {
  AUTO("auto"),
  LIGHT("light"),
  DARK("dark"),
}

/** What the widget is for. */
public enum class SeatMap3DMode(
  /** The code the widget uses: `book` or `view`. */
  public val code: String,
) {
  /** The default: buyers pick seats, the widget holds them and hands the hold to your checkout. */
  BOOK("book"),

  /**
   * Visitors look around the hall and see the view from any seat, with no prices, no availability
   * and no booking. The widget holds nothing, so the selection, checkout and hold-expired
   * callbacks never run.
   */
  VIEW("view");

  public companion object {
    /** The mode for [code]; [BOOK] for anything else, such as a widget that does not report one. */
    @JvmStatic
    public fun fromCode(code: String?): SeatMap3DMode = if (code == VIEW.code) VIEW else BOOK
  }
}

/** View mode: the seat whose view a visitor opened. Nothing is held or booked. */
public data class SeatMap3DViewedSeat(
  public val id: String,
  public val section: String,
  public val sectionLabel: String,
  public val row: Int,
  public val number: Int,
  /** The row as the venue's chart prints it (`12`, or `א` for a lettered row). */
  public val rowLabel: String,
  /** The seat as printed (`7`, or `A1` for a named seat or wheelchair place). */
  public val seatLabel: String,
) {
  public fun toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("section", section)
    .put("sectionLabel", sectionLabel)
    .put("row", row)
    .put("number", number)
    .put("rowLabel", rowLabel)
    .put("seatLabel", seatLabel)

  internal companion object {
    /** Reads a viewed seat from the widget, or returns null if it has no id. */
    fun fromJson(json: Any?): SeatMap3DViewedSeat? {
      if (json !is JSONObject) return null
      val id = json.opt("id") as? String ?: return null
      return SeatMap3DViewedSeat(
        id = id,
        section = json.str("section"),
        sectionLabel = json.str("sectionLabel", json.str("section")),
        row = json.long("row").toInt(),
        number = json.long("number").toInt(),
        rowLabel = json.str("rowLabel", json.str("row")),
        seatLabel = json.str("seatLabel", json.str("number")),
      )
    }
  }
}

/** A seat in the buyer's selection. */
public data class SeatMap3DSeat(
  public val id: String,
  public val section: String,
  public val sectionLabel: String,
  public val row: Int,
  public val number: Int,
  /** The row as the venue's chart and the ticket print it (`12`, or `א` for a lettered row). */
  public val rowLabel: String,
  /** The seat as printed (`7`, or `A1` for a named seat or wheelchair place). */
  public val seatLabel: String,
  public val tier: String,
  public val tierLabel: String,
  /** Integer price in the minor unit of the event's currency (agorot for ILS, fils for AED). */
  public val price: Long,
) {
  public fun toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("section", section)
    .put("sectionLabel", sectionLabel)
    .put("row", row)
    .put("number", number)
    .put("rowLabel", rowLabel)
    .put("seatLabel", seatLabel)
    .put("tier", tier)
    .put("tierLabel", tierLabel)
    .put("price", price)

  internal companion object {
    /** Reads a seat from the widget, or returns null if it has no id. */
    fun fromJson(json: Any?): SeatMap3DSeat? {
      if (json !is JSONObject) return null
      val id = json.opt("id") as? String ?: return null
      return SeatMap3DSeat(
        id = id,
        section = json.str("section"),
        sectionLabel = json.str("sectionLabel", json.str("section")),
        row = json.long("row").toInt(),
        number = json.long("number").toInt(),
        rowLabel = json.str("rowLabel", json.str("row")),
        seatLabel = json.str("seatLabel", json.str("number")),
        tier = json.str("tier"),
        tierLabel = json.str("tierLabel", json.str("tier")),
        price = json.long("price"),
      )
    }
  }
}

/** The buyer's selection, sent on every change and when the buyer presses "Continue". */
public data class SeatMap3DSelection(
  /**
   * The hold that reserves these seats, or null when nothing is selected. On checkout, send only
   * this to your server, which verifies and books the hold with your secret key.
   */
  public val holdId: String?,
  public val seats: List<SeatMap3DSeat>,
  /** Sum of the seat prices, as an integer in the minor unit of [currency]. */
  public val total: Long,
  /** ISO 4217 code of the event's currency, such as `ILS` or `AED`. */
  public val currency: String,
  /** When the hold expires, or null. */
  public val expiresAt: Date?,
) {
  public val isEmpty: Boolean get() = seats.isEmpty()

  /** The selection as the widget sends it; `expiresAt` is an ISO-8601 time. */
  public fun toJson(): JSONObject = JSONObject()
    .put("holdId", holdId ?: JSONObject.NULL)
    .put("seats", JSONArray().apply { seats.forEach { put(it.toJson()) } })
    .put("total", total)
    .put("currency", currency)
    .put("expiresAt", expiresAt?.let(Iso8601::format) ?: JSONObject.NULL)

  internal companion object {
    /** Reads a selection from the widget, or returns null if [json] isn't one. */
    fun fromJson(json: Any?): SeatMap3DSelection? {
      if (json !is JSONObject) return null
      val seats = json.opt("seats") as? JSONArray
      return SeatMap3DSelection(
        holdId = json.nonEmptyString("holdId"),
        seats = buildList {
          if (seats != null) for (i in 0 until seats.length()) SeatMap3DSeat.fromJson(seats.opt(i))?.let(::add)
        },
        total = json.long("total"),
        currency = json.str("currency"),
        expiresAt = json.nonEmptyString("expiresAt")?.let(Iso8601::parse),
      )
    }
  }
}

/** The widget loaded the event, or in view mode the venue. */
public data class SeatMap3DReady(
  /** The event's id; empty in view mode when a venue is shown without an event. */
  public val eventId: String,
  /** The event's name; empty in view mode when a venue is shown without an event. */
  public val eventName: String,
  public val venueName: String,
  /** The language the widget shows, as its code. */
  public val langCode: String,
  /** The mode the widget runs in, as the app asked. */
  public val mode: SeatMap3DMode = SeatMap3DMode.BOOK,
  /** The venue shown (`ven_...`). */
  public val venueId: String = "",
  /** The venue's layout shown (`lay_...`). */
  public val layoutId: String = "",
) {
  /** The language the widget shows, or null for a code this version doesn't know. */
  public val lang: SeatMap3DLang? get() = SeatMap3DLang.fromCode(langCode)

  internal companion object {
    fun fromJson(json: Any?): SeatMap3DReady? {
      if (json !is JSONObject) return null
      return SeatMap3DReady(
        eventId = json.str("eventId"),
        eventName = json.str("eventName"),
        venueName = json.str("venueName"),
        langCode = json.str("lang"),
        mode = SeatMap3DMode.fromCode(json.nonEmptyString("mode")),
        venueId = json.str("venueId"),
        layoutId = json.str("layoutId"),
      )
    }
  }
}

/**
 * Something went wrong, such as `invalid_options` (no key, no event, a venue without view mode, or
 * a bad origin).
 */
public data class SeatMap3DError(val code: String, val message: String) {
  public companion object {
    /** The code for options the SDK cannot load: no key, no event, or an origin that isn't one. */
    public const val INVALID_OPTIONS: String = "invalid_options"

    internal fun fromJson(json: Any?): SeatMap3DError? {
      if (json !is JSONObject) return null
      return SeatMap3DError(code = json.str("code", "unknown"), message = json.str("message"))
    }
  }
}

// Lenient reading, as the other SDKs do: numbers where strings are expected become strings,
// prices are rounded to integers, and a missing label falls back to the value it labels.

/** A string, a number written out (`12`), or [fallback]. */
internal fun JSONObject.str(key: String, fallback: String = ""): String {
  val value: Any? = opt(key)
  if (value is String) return value
  if (value !is Number) return fallback
  val d = value.toDouble()
  return if (d.isFinite() && d == Math.rint(d) && abs(d) < 1e15) d.toLong().toString() else value.toString()
}

/** A finite number rounded to an integer, else 0. */
internal fun JSONObject.long(key: String): Long {
  val d = (opt(key) as? Number)?.toDouble() ?: return 0
  return if (d.isFinite() && abs(d) < 9e18) d.roundToLong() else 0
}

internal fun JSONObject.nonEmptyString(key: String): String? = (opt(key) as? String)?.takeIf { it.isNotEmpty() }

/** ISO-8601 times as the widget writes them (`2027-07-14T18:10:00.000Z`), without java.time (API 26). */
internal object Iso8601 {
  private val pattern = Regex(
    """^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(Z|[+-]\d{2}:?\d{2})$""",
    RegexOption.IGNORE_CASE,
  )

  fun parse(value: String): Date? {
    val m = pattern.matchEntire(value.trim()) ?: return null
    val (year, month, day, hour, minute, second) = m.destructured
    val fraction = m.groupValues[7]
    val zone = m.groupValues[8].uppercase(Locale.ROOT)
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply {
      isLenient = false
      clear()
      set(year.toInt(), month.toInt() - 1, day.toInt(), hour.toInt(), minute.toInt(), second.toInt())
    }
    val millis = try {
      calendar.timeInMillis
    } catch (e: IllegalArgumentException) {
      return null
    }
    val fractionMillis = if (fraction.isEmpty()) 0L else (fraction + "00").substring(0, 3).toLong()
    val offsetMillis = if (zone == "Z") {
      0L
    } else {
      val digits = zone.substring(1).replace(":", "")
      val minutes = digits.substring(0, 2).toLong() * 60 + digits.substring(2, 4).toLong()
      (if (zone[0] == '-') -minutes else minutes) * 60_000
    }
    return Date(millis + fractionMillis - offsetMillis)
  }

  fun format(date: Date): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
    .apply { timeZone = TimeZone.getTimeZone("UTC") }
    .format(date)
}
