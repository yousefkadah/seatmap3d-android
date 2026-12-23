> **This package is now Seat3DMap.** Use [seat3dmap-android](https://github.com/yousefkadah/seat3dmap-android).
> This repository is no longer updated, and its versions don't work with today's widget.

# SeatMap3D for Android

The SeatMap3D 3D "view from your seat" picker for Android apps, in Jetpack Compose or with views, on `WebView`. Android 7.0 (API 24) and later.

The library is on [JitPack](https://jitpack.io/#yousefkadah/seatmap3d-android), built from the
version tags of [github.com/yousefkadah/seatmap3d-android](https://github.com/yousefkadah/seatmap3d-android).

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
  repositories {
    google()
    mavenCentral()
    maven("https://jitpack.io")
  }
}

// app/build.gradle.kts
dependencies {
  implementation("com.github.yousefkadah:seatmap3d-android:0.3.0")
}
```

## How it works

The publishable key only works from the origins you registered for your site, and the widget talks to the page that embeds it with `postMessage`. So the view loads a small host page with `loadDataWithBaseURL(origin, html, ...)`. The page runs as a page of your registered origin (`https://tickets.example.com`) and calls the same `render()` your website uses. The app never requests anything from that origin; it only uses it as the page's identity.

The embed script is built into the library, so nothing loads from a CDN. The widget itself loads from the hosted widget URL (or `widgetUrl`). Only the host page itself can send messages to the app: with `WebMessageListener` (current WebViews) the bridge exists only in frames of your origin and the app checks that a message came from the main frame; on older WebViews every message must carry a per-page token that the widget iframe cannot read.

## Example

```kotlin
import com.seatmap3d.SeatMap3D

SeatMap3D(
  publicKey = "pk_live_...",
  externalEvent = show.id,
  origin = "https://tickets.example.com",
  onCheckout = { selection -> startCheckout(selection.holdId) },
)
```

Send only the hold id to your own backend:

```kotlin
fun startCheckout(holdId: String?) {
  holdId ?: return
  scope.launch(Dispatchers.IO) {
    val connection = URL("https://api.tickets.example.com/checkout").openConnection() as HttpURLConnection
    connection.requestMethod = "POST"
    connection.doOutput = true
    connection.setRequestProperty("Content-Type", "application/json")
    connection.outputStream.use { it.write(JSONObject().put("holdId", holdId).toString().toByteArray()) }
    // ...continue to your payment screen
  }
}
```

Your server verifies the hold with the **secret key**, which never ships in the app:

```ts
// POST /checkout  { holdId }
import { SeatMap3D } from '@seatmap3d/node'
const seatmap = new SeatMap3D(process.env.SEATMAP3D_SECRET_KEY!)

const hold = await seatmap.holds.get(req.body.holdId)
if (hold.status !== 'active') return res.status(409).json({ error: 'seats_released' })
const order = await createOrder(hold) // hold.seats, hold.total in hold.currency's minor unit
// After payment: seatmap.holds.book(hold.id, { order_ref: order.id }, { idempotencyKey: `order-${order.id}` })
```

Never trust seats or prices sent by the app; read them from the hold. A full screen is in [`example/src/main/java/com/seatmap3d/example/MainActivity.kt`](example/src/main/java/com/seatmap3d/example/MainActivity.kt).

### Views (XML layouts)

```xml
<com.seatmap3d.SeatMap3DView
  android:id="@+id/seat_map"
  android:layout_width="match_parent"
  android:layout_height="match_parent" />
```

```kotlin
val seatMap = findViewById<SeatMap3DView>(R.id.seat_map)
seatMap.onCheckout = { selection -> startCheckout(selection.holdId) }
seatMap.options = SeatMap3DOptions(
  publicKey = "pk_live_...",
  externalEvent = show.id,
  origin = "https://tickets.example.com",
  accent = 0xFF1E88E5.toInt(),
)

override fun onDestroy() {
  seatMap.destroy()
  super.onDestroy()
}
```

Set `options` again (for example with `options.copy(...)`) to load another event; changing only `lang` or `theme` switches in place. The composable calls `destroy()` for you.

## Parameters

| Parameter | |
| --- | --- |
| `publicKey` | Required. `pk_live_...` or `pk_test_...`. |
| `event` / `externalEvent` | One of them is required: the SeatMap3D event id, or your own id for it. In view mode, `venue` works instead. |
| `mode` | `SeatMap3DMode.BOOK` (the default) sells seats. `SeatMap3DMode.VIEW` only shows the hall: see [View only](#view-only). |
| `venue` | View mode without an event: a venue from the SeatMap3D library (`ven_...`, listed on the dashboard's Venues page). Ignored when `event` or `externalEvent` is given. |
| `layout` | One of the venue's layouts (`lay_...`). Null shows the venue's first layout. |
| `origin` | Required. A registered origin of your site, `https://host[:port]`. With a `pk_test_` key, `http://localhost:<port>` also works. |
| `modifier` | Compose only. Size the widget with it. |
| `lang` | `SeatMap3DLang.HE` `EN` `AR` `RU` `FR` `HI`. Null uses the language set for your site in the dashboard. `lang.isRtl` is true for `HE` and `AR`. |
| `theme` | `SeatMap3DTheme.AUTO` (the widget's default, follows the device), `LIGHT`, `DARK`. |
| `accent` | Your brand color for the widget: a Compose `Color` (views: a `@ColorInt Int`). It is sent as `#rrggbb` (alpha dropped) and overrides the color set in the dashboard. Null uses the dashboard color, or the default gold. |
| `maxSeats` | Upper limit on seats per order, below the event's own limit. |
| `widgetUrl` | Override the hosted widget's URL (staging, local development). |
| `title` | Accessible name of the widget. |
| `controller` | A `SeatMap3DController`; in Compose, `rememberSeatMap3DController()`. |
| `onReady` | `SeatMap3DReady`: `eventId`, `eventName`, `venueName`, `lang`, `mode`, `venueId`, `layoutId`. `eventId` and `eventName` are empty when a venue is shown without an event. |
| `onSelectionChange` | `SeatMap3DSelection`: `holdId`, `seats`, `total`, `currency`, `expiresAt`, on every change. |
| `onCheckout` | The same, when the buyer presses *Continue*. Send `holdId` to your server. |
| `onHoldExpired` | The hold ran out and the seats were released. |
| `onError` | `SeatMap3DError`: `code`, `message`. An invalid `origin`, a missing key or event, or a `venue` without `SeatMap3DMode.VIEW` is `invalid_options`. |
| `onExternalLink` | The buyer tapped a link in the widget (venue sources, map attribution), as a `Uri`. The WebView stays on the seat map. Without a handler the link opens in the browser. |
| `onSeatView` | View mode only. `SeatMap3DViewedSeat`: `id`, `section`, `sectionLabel`, `row`, `number`, `rowLabel`, `seatLabel`, when a visitor opens the view from a seat. |

Prices (`seat.price`, `total`) are `Long` integers in the minor unit of the event's `currency`: agorot for ILS, fils for AED. `expiresAt` is a `java.util.Date` (no `java.time`, which needs API 26). `holdId` is null while nothing is selected. `toJson()` on a selection gives the widget's own JSON.

- Changing `publicKey`, `event`, `externalEvent`, `mode`, `venue`, `layout`, `origin`, `accent`, `widgetUrl`, `maxSeats` or `title` reloads the widget.
- Changing `lang` or `theme` switches in place. Setting `lang` back to null keeps the current language.
- Callbacks are read from the latest composition, so lambdas that capture state are fine.
- The widget fills the space it is offered, or is 640dp tall where the height is unlimited (in a `verticalScroll` or a `ScrollView`).
- The widget takes every gesture that starts on it, so it can rotate and zoom inside a scroll view or a pager.
- If the WebView's renderer process ends (memory pressure), the view makes a new WebView and loads the widget again with the language and theme it showed.

## View only

To let visitors look around a hall in 3D and see the view from any seat, with no prices, no availability and no booking, pass `mode = SeatMap3DMode.VIEW`. Show an event's hall with `event` or `externalEvent`, or a venue from the library with `venue` (and `layout` for one of its layouts):

```kotlin
SeatMap3D(
  publicKey = "pk_live_...",
  origin = "https://tickets.example.com",
  mode = SeatMap3DMode.VIEW,
  venue = "ven_shoham_arts",
  onSeatView = { seat -> Log.d("Hall", "${seat.sectionLabel}, row ${seat.rowLabel}, seat ${seat.seatLabel}") },
)
```

Views take the same values in `SeatMap3DOptions`, and `SeatMap3DView.onSeatView` the callback. In view mode the widget holds nothing: `onSelectionChange`, `onCheckout` and `onHoldExpired` never run, and `maxSeats` is ignored. `onSeatView` runs each time a visitor opens the view from a seat, from the list, the row strip or the 3D map; `rowLabel` and `seatLabel` are as the venue's chart prints them (`12` or `א`, `7` or `A1`). `onReady` and `onError` work as usual. In book mode a `venue` alone is refused with an `invalid_options` error.

## Controller

```kotlin
val seats = rememberSeatMap3DController()

SeatMap3D(controller = seats, ...)

seats.setLang(SeatMap3DLang.EN)
seats.setTheme(SeatMap3DTheme.DARK)
seats.clearSelection()
```

Calls made before the widget has loaded are delivered once it is ready. Use the controller on the main thread.

## Platform setup

- **Android:** nothing. The library's manifest adds the `INTERNET` permission to your app.
- **Local testing only:** to load a widget from `http://10.0.2.2` (your computer, from the emulator), add `<application android:usesCleartextTraffic="true"/>` to `src/debug/AndroidManifest.xml`. Keep it out of release builds. The example app does this.
- **R8:** the library ships its own keep rule for the bridge; nothing to add.

## Local development

Run the widget locally (`npm run dev -w @seatmap3d/widget`) and run the example. The demo key `pk_test_demo` needs no backend. The example uses `pk_test_demo`, origin `http://localhost:8080` and the widget at `http://10.0.2.2:5173/`; intent extras change them:

```sh
./gradlew :example:installDebug
adb shell am start -n com.seatmap3d.example/.MainActivity --es widgetUrl http://10.0.2.2:5173/
adb shell am start -n com.seatmap3d.example/.MainActivity \
  --es publicKey pk_test_... --es origin https://tickets.example.com --es event show-42 \
  --es venue ven_shoham_arts --es widgetUrl "" --es checkoutUrl https://api.tickets.example.com/checkout
```

The emulator reaches your computer at `10.0.2.2`. The `origin` is never contacted, so `localhost` works there.

## Development

This package is developed in the SeatMap3D monorepo (`packages/android`), next to the embed script and the widget; the public repository is the published copy of each version, made by `scripts/release-native-sdk.mjs` there. The commands below, and the widget's dev server above, run in the monorepo.

```sh
node scripts/sync-embed.mjs   # inline packages/embed/dist/seatmap3d.js into seatmap3d/src/main/java/com/seatmap3d/EmbedScript.kt
                              # (--build builds the embed first; --check fails if the file is out of date)
./gradlew :seatmap3d:assembleRelease :seatmap3d:testDebugUnitTest   # the AAR; message parsing, option validation, host page HTML, controller
./gradlew :example:assembleDebug
```

Gradle needs JDK 17 or later (Android Studio's bundled JDK works: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`).
