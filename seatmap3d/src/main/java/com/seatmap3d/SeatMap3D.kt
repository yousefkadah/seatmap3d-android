package com.seatmap3d

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView

/**
 * The SeatMap3D seat picker for Jetpack Compose.
 *
 * ```kotlin
 * SeatMap3D(
 *   publicKey = "pk_live_...",
 *   externalEvent = show.id,
 *   origin = "https://tickets.example.com",
 *   onCheckout = { selection -> startCheckout(selection.holdId) },
 * )
 * ```
 *
 * The widget runs as a page of [origin], one of the origins registered for your site, so the
 * SeatMap3D API accepts your publishable key exactly as on your website. When the buyer presses
 * "Continue", [onCheckout] gets the selection: send its `holdId` to your server, which verifies
 * and books the hold with your secret key.
 *
 * With [mode] [SeatMap3DMode.VIEW] it only shows the hall, with no booking: visitors look around
 * and see the view from any seat. Give [event] or [externalEvent] for an event's hall, or [venue]
 * for a venue from the SeatMap3D library.
 *
 * - Changing [publicKey], [event], [externalEvent], [mode], [venue], [layout], [origin], [accent],
 *   [widgetUrl], [maxSeats] or [title] loads the widget again.
 * - Changing [lang] or [theme] switches in place.
 * - Callbacks are read from the latest composition, so lambdas that capture state are fine.
 * - It fills the space it is offered, or is 640dp tall where the height is unlimited (in a
 *   `verticalScroll`). Size it with [modifier].
 *
 * @param publicKey Publishable key (`pk_live_...` or `pk_test_...`).
 * @param origin A registered origin of your site, `https://host[:port]`. The app never loads
 *   anything from it. With a `pk_test_` key, `http://localhost:<port>` works too.
 * @param event SeatMap3D event id. Give this or [externalEvent] (or, in view mode, [venue]).
 * @param externalEvent Your own id for the event (the `external_id` you set when creating it).
 * @param mode [SeatMap3DMode.BOOK] (the default) sells seats. [SeatMap3DMode.VIEW] only shows the
 *   hall and the view from any seat, with no prices, availability, holds or checkout; the
 *   selection, checkout and hold-expired callbacks never run, and [maxSeats] is ignored.
 * @param venue View mode without an event: a venue from the SeatMap3D library (`ven_...`).
 * @param layout One of the venue's layouts (`lay_...`). Null shows the venue's first layout.
 * @param lang Null uses the language set for your site in the dashboard.
 * @param theme Null uses the widget's default, [SeatMap3DTheme.AUTO], which follows the device.
 * @param accent Your brand color for the widget (alpha is dropped). Null uses the dashboard color.
 * @param maxSeats Upper limit on seats per order, below the event's own limit.
 * @param widgetUrl Override the hosted widget's URL (staging, local development).
 * @param title Accessible name of the widget.
 * @param controller Switches language or theme, or clears the selection, from your code.
 * @param onReady The widget loaded the event.
 * @param onSelectionChange The selection changed (seats added or removed, or the hold renewed).
 * @param onCheckout The buyer pressed "Continue". Send `selection.holdId` to your server.
 * @param onHoldExpired The hold ran out and the seats were released.
 * @param onError Something went wrong. An invalid [origin], a missing key or event, or a [venue]
 *   without [SeatMap3DMode.VIEW], is `invalid_options`.
 * @param onSeatView View mode: a visitor opened the view from a seat. Never runs in book mode.
 * @param onExternalLink The buyer tapped a link in the widget. The WebView stays on the seat map.
 *   Without a handler the link opens in the browser.
 */
@Composable
public fun SeatMap3D(
  publicKey: String,
  origin: String,
  modifier: Modifier = Modifier,
  event: String? = null,
  externalEvent: String? = null,
  mode: SeatMap3DMode = SeatMap3DMode.BOOK,
  venue: String? = null,
  layout: String? = null,
  lang: SeatMap3DLang? = null,
  theme: SeatMap3DTheme? = null,
  accent: Color? = null,
  maxSeats: Int? = null,
  widgetUrl: String? = null,
  title: String? = null,
  controller: SeatMap3DController? = null,
  onReady: ((SeatMap3DReady) -> Unit)? = null,
  onSelectionChange: ((SeatMap3DSelection) -> Unit)? = null,
  onCheckout: ((SeatMap3DSelection) -> Unit)? = null,
  onHoldExpired: (() -> Unit)? = null,
  onError: ((SeatMap3DError) -> Unit)? = null,
  onSeatView: ((SeatMap3DViewedSeat) -> Unit)? = null,
  onExternalLink: ((Uri) -> Unit)? = null,
) {
  val options = SeatMap3DOptions(
    publicKey = publicKey,
    event = event,
    externalEvent = externalEvent,
    mode = mode,
    venue = venue,
    layout = layout,
    origin = origin,
    lang = lang,
    theme = theme,
    accent = accent?.toArgb(),
    maxSeats = maxSeats,
    widgetUrl = widgetUrl,
    title = title,
  )
  AndroidView(
    factory = { context -> SeatMap3DView(context) },
    modifier = modifier,
    onRelease = { view -> view.destroy() },
    update = { view ->
      // Callbacks first, so an error from loading new options reaches the current ones.
      view.onReady = onReady
      view.onSelectionChange = onSelectionChange
      view.onCheckout = onCheckout
      view.onHoldExpired = onHoldExpired
      view.onError = onError
      view.onSeatView = onSeatView
      view.onExternalLink = onExternalLink
      if (view.controller !== controller) view.controller = controller
      if (view.options != options) view.options = options
    },
  )
}

/** A [SeatMap3DController] that survives recomposition. */
@Composable
public fun rememberSeatMap3DController(): SeatMap3DController = remember { SeatMap3DController() }
