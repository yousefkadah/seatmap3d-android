package com.seatmap3d

import androidx.annotation.ColorInt
import java.util.Locale

/**
 * What a [SeatMap3DView] shows. A null value gets the widget's default.
 *
 * - Changing [publicKey], [event], [externalEvent], [mode], [venue], [layout], [origin], [accent],
 *   [widgetUrl], [maxSeats] or [title] loads the widget again.
 * - Changing [lang] or [theme] switches in place.
 */
public data class SeatMap3DOptions(
  /** Publishable key (`pk_live_...` or `pk_test_...`). */
  public val publicKey: String,
  /** SeatMap3D event id. Give this or [externalEvent] (or, in view mode, [venue]). */
  public val event: String? = null,
  /** Your own id for the event (the `external_id` you set when creating it). */
  public val externalEvent: String? = null,
  /**
   * One of the origins registered for your site in the SeatMap3D dashboard, such as
   * `https://tickets.example.com`. The app never loads anything from it: the widget only runs as a
   * page of that origin. With a `pk_test_` key, `http://localhost:<port>` works too.
   */
  public val origin: String,
  /** Null uses the language set for your site in the SeatMap3D dashboard. */
  public val lang: SeatMap3DLang? = null,
  /** Null uses the widget's default, [SeatMap3DTheme.AUTO], which follows the buyer's device. */
  public val theme: SeatMap3DTheme? = null,
  /**
   * Your brand color for the widget, as a color int (alpha is dropped). It overrides the color set
   * in the dashboard; null uses the dashboard color (or the default gold).
   */
  @ColorInt public val accent: Int? = null,
  /** Upper limit on seats per order, below the event's own limit. */
  public val maxSeats: Int? = null,
  /** Override the hosted widget's URL (staging, local development). */
  public val widgetUrl: String? = null,
  /** Accessible name of the widget. */
  public val title: String? = null,
  /**
   * [SeatMap3DMode.BOOK] (the default) sells seats. [SeatMap3DMode.VIEW] only shows the hall:
   * visitors look around and see the view from any seat, with no prices, availability, holds or
   * checkout. In view mode the selection, checkout and hold-expired callbacks never run, and
   * [maxSeats] is ignored.
   */
  public val mode: SeatMap3DMode = SeatMap3DMode.BOOK,
  /**
   * View mode without an event: a venue from the SeatMap3D library (`ven_...`, listed on the
   * dashboard's Venues page). Ignored when [event] or [externalEvent] is given.
   */
  public val venue: String? = null,
  /** One of the venue's layouts (`lay_...`). Null shows the venue's first layout. */
  public val layout: String? = null,
) {
  /** Whether going from [old] to these options needs a new page. `lang` and `theme` switch in place. */
  internal fun needsReload(old: SeatMap3DOptions): Boolean =
    publicKey != old.publicKey || event != old.event || externalEvent != old.externalEvent ||
      mode != old.mode || venue != old.venue || layout != old.layout ||
      origin != old.origin || widgetUrl != old.widgetUrl || maxSeats != old.maxSeats || title != old.title ||
      accent?.let(AccentColor::hex) != old.accent?.let(AccentColor::hex)

  /**
   * The normalized origin the host page runs at, or the `invalid_options` error the widget
   * reports for these options: an origin that isn't one, no key, or no event (in view mode, no
   * event and no venue).
   */
  internal fun validate(): Validation {
    val normalized = HostPage.normalizeOrigin(origin)
      ?: return Validation.Invalid(
        SeatMap3DError(
          SeatMap3DError.INVALID_OPTIONS,
          "SeatMap3D: origin must be https://host[:port] (registered for your site) " +
            "or http://localhost:<port>; got \"$origin\"",
        ),
      )
    // The same checks, and messages, as render() in the embed script.
    if (publicKey.isEmpty()) {
      return Validation.Invalid(SeatMap3DError(SeatMap3DError.INVALID_OPTIONS, "SeatMap3D: publicKey is required"))
    }
    val hasEvent = !event.isNullOrEmpty() || !externalEvent.isNullOrEmpty()
    val hasVenue = !venue.isNullOrEmpty()
    if (mode == SeatMap3DMode.VIEW && !hasEvent && !hasVenue) {
      return Validation.Invalid(
        SeatMap3DError(SeatMap3DError.INVALID_OPTIONS, "SeatMap3D: give event, externalEvent or venue"),
      )
    }
    if (mode == SeatMap3DMode.BOOK && !hasEvent) {
      val message = if (hasVenue) {
        "SeatMap3D: a venue alone can only be shown in view mode (mode: 'view'); to sell seats give event or externalEvent"
      } else {
        "SeatMap3D: give event or externalEvent"
      }
      return Validation.Invalid(SeatMap3DError(SeatMap3DError.INVALID_OPTIONS, message))
    }
    return Validation.Valid(normalized)
  }

  internal sealed interface Validation {
    data class Valid(val origin: String) : Validation
    data class Invalid(val error: SeatMap3DError) : Validation
  }
}

/** The accent color as the widget takes it: `#rrggbb`, without alpha. */
internal object AccentColor {
  /** `#rrggbb` for an ARGB color int. Alpha is dropped. */
  fun hex(@ColorInt color: Int): String = String.format(Locale.ROOT, "#%06x", color and 0xFFFFFF)
}
