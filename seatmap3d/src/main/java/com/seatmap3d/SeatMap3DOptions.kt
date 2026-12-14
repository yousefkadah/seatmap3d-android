package com.seatmap3d

import androidx.annotation.ColorInt
import java.util.Locale

/**
 * What a [SeatMap3DView] shows. A null value gets the widget's default.
 *
 * - Changing [publicKey], [event], [externalEvent], [origin], [accent], [widgetUrl], [maxSeats] or
 *   [title] loads the widget again.
 * - Changing [lang] or [theme] switches in place.
 */
public data class SeatMap3DOptions(
  /** Publishable key (`pk_live_...` or `pk_test_...`). */
  public val publicKey: String,
  /** SeatMap3D event id. Give this or [externalEvent]. */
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
) {
  /** Whether going from [old] to these options needs a new page. `lang` and `theme` switch in place. */
  internal fun needsReload(old: SeatMap3DOptions): Boolean =
    publicKey != old.publicKey || event != old.event || externalEvent != old.externalEvent ||
      origin != old.origin || widgetUrl != old.widgetUrl || maxSeats != old.maxSeats || title != old.title ||
      accent?.let(AccentColor::hex) != old.accent?.let(AccentColor::hex)

  /**
   * The normalized origin the host page runs at, or the `invalid_options` error the widget
   * reports for these options: an origin that isn't one, no key, or no event.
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
    if (event.isNullOrEmpty() && externalEvent.isNullOrEmpty()) {
      return Validation.Invalid(SeatMap3DError(SeatMap3DError.INVALID_OPTIONS, "SeatMap3D: give event or externalEvent"))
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
