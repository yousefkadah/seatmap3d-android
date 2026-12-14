// A ticket screen with the SeatMap3D picker.
//
// Run as is to try the built-in demo against a local widget (npm run dev -w @seatmap3d/widget), or
// pass your own values as intent extras:
//   adb shell am start -n com.seatmap3d.example/.MainActivity \
//     --es publicKey pk_test_... --es origin https://tickets.example.com --es event show-42 \
//     --es venue ven_shoham_arts --es widgetUrl "" --es checkoutUrl https://api.tickets.example.com/checkout
package com.seatmap3d.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.seatmap3d.SeatMap3D
import com.seatmap3d.SeatMap3DLang
import com.seatmap3d.SeatMap3DMode
import com.seatmap3d.SeatMap3DSelection
import com.seatmap3d.SeatMap3DTheme
import com.seatmap3d.SeatMap3DViewedSeat
import com.seatmap3d.rememberSeatMap3DController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Currency

/** What the screen shows. The defaults run the built-in demo against a local widget. */
data class Config(
  /** The built-in demo key runs without a backend. Use your own pk_live_ / pk_test_ key. */
  val publicKey: String = "pk_test_demo",
  /**
   * A registered origin of your site, such as https://tickets.example.com. The app never loads
   * anything from it; the widget only runs as a page of that origin.
   */
  val origin: String = "http://localhost:8080",
  val externalEvent: String = "teddy-football-demo-2027",
  /** A venue from the SeatMap3D library, shown by the "View only" button. */
  val venue: String = "ven_shoham_arts",
  /** The emulator reaches your computer at 10.0.2.2. Empty uses the hosted widget. */
  val widgetUrl: String = "http://10.0.2.2:5173/",
  /**
   * Your backend's checkout endpoint. It verifies the hold with your secret key, which never
   * ships in the app. Empty: the example only shows the hold id.
   */
  val checkoutUrl: String = "",
)

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val defaults = Config()
    val config = Config(
      publicKey = intent.getStringExtra("publicKey") ?: defaults.publicKey,
      origin = intent.getStringExtra("origin") ?: defaults.origin,
      externalEvent = intent.getStringExtra("event") ?: defaults.externalEvent,
      venue = intent.getStringExtra("venue") ?: defaults.venue,
      widgetUrl = intent.getStringExtra("widgetUrl") ?: defaults.widgetUrl,
      checkoutUrl = intent.getStringExtra("checkoutUrl") ?: defaults.checkoutUrl,
    )
    setContent { MaterialTheme { TicketsScreen(config) } }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketsScreen(config: Config) {
  val seats = rememberSeatMap3DController()
  val scope = rememberCoroutineScope()
  var selection by remember { mutableStateOf<SeatMap3DSelection?>(null) }
  var eventName by remember { mutableStateOf("") }
  var theme by remember { mutableStateOf(SeatMap3DTheme.DARK) }
  var accent by remember { mutableStateOf<Color?>(null) }
  var notice by remember { mutableStateOf<String?>(null) }
  var langMenu by remember { mutableStateOf(false) }
  var accentMenu by remember { mutableStateOf(false) }
  // View only: the library venue in 3D, with the view from any seat and no prices or booking.
  var viewOnly by remember { mutableStateOf(false) }
  // View only: the seat whose view is showing.
  var viewed by remember { mutableStateOf<SeatMap3DViewedSeat?>(null) }

  fun checkout(selection: SeatMap3DSelection) {
    val holdId = selection.holdId ?: return
    if (config.checkoutUrl.isEmpty()) {
      notice = "Send hold $holdId to your server to verify and book it."
      return
    }
    // Send only the hold id. The server reads the seats and the price with GET /v1/holds/{hold_id}.
    scope.launch {
      notice = withContext(Dispatchers.IO) {
        try {
          val connection = URL(config.checkoutUrl).openConnection() as HttpURLConnection
          connection.requestMethod = "POST"
          connection.doOutput = true
          connection.setRequestProperty("Content-Type", "application/json")
          connection.outputStream.use { it.write(JSONObject().put("holdId", holdId).toString().toByteArray()) }
          if (connection.responseCode == 200) "Order created. Continue to payment." else "Your seats were released."
        } catch (e: java.io.IOException) {
          "Could not reach the server."
        }
      }
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(eventName) },
        actions = {
          TextButton(onClick = { viewOnly = !viewOnly; viewed = null }) { Text(if (viewOnly) "Book" else "View only") }
          TextButton(onClick = { theme = if (theme == SeatMap3DTheme.DARK) SeatMap3DTheme.LIGHT else SeatMap3DTheme.DARK }) {
            Text("Theme")
          }
          Box {
            TextButton(onClick = { accentMenu = true }) { Text("Accent") }
            DropdownMenu(expanded = accentMenu, onDismissRequest = { accentMenu = false }) {
              listOf("Default" to null, "Blue" to Color(0xFF1E88E5), "Green" to Color(0xFF34B36A)).forEach { (name, color) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { accent = color; accentMenu = false })
              }
            }
          }
          Box {
            TextButton(onClick = { langMenu = true }) { Text("Lang") }
            DropdownMenu(expanded = langMenu, onDismissRequest = { langMenu = false }) {
              SeatMap3DLang.entries.forEach { lang ->
                DropdownMenuItem(text = { Text(lang.code) }, onClick = { seats.setLang(lang); langMenu = false })
              }
            }
          }
        },
      )
    },
    bottomBar = {
      BottomAppBar {
        Row(Modifier.padding(horizontal = 16.dp)) {
          Column(Modifier.weight(1f)) {
            val current = selection
            val seat = viewed
            Text(
              when {
                viewOnly && seat == null -> "Pick a seat to see its view"
                viewOnly && seat != null -> "${seat.sectionLabel}, row ${seat.rowLabel}, seat ${seat.seatLabel}"
                current == null || current.isEmpty -> "Pick your seats"
                else -> "${current.seats.size} seats · ${formatPrice(current.total, current.currency)}"
              },
              style = MaterialTheme.typography.titleMedium,
            )
            current?.expiresAt?.let {
              Text("Held until ${DateFormat.getTimeInstance(DateFormat.SHORT).format(it)}", style = MaterialTheme.typography.bodySmall)
            }
          }
          TextButton(onClick = { seats.clearSelection() }) { Text("Clear") }
        }
      }
    },
  ) { padding ->
    SeatMap3D(
      publicKey = config.publicKey,
      // Changing the mode or the venue loads the widget again.
      externalEvent = if (viewOnly) null else config.externalEvent,
      mode = if (viewOnly) SeatMap3DMode.VIEW else SeatMap3DMode.BOOK,
      venue = if (viewOnly) config.venue else null,
      origin = config.origin,
      modifier = Modifier.fillMaxSize().padding(padding),
      theme = theme,
      accent = accent,
      maxSeats = 6,
      widgetUrl = config.widgetUrl.ifEmpty { null },
      controller = seats,
      onReady = { ready -> eventName = ready.eventName.ifEmpty { ready.venueName } },
      onSelectionChange = { selection = it },
      onCheckout = ::checkout,
      onHoldExpired = { notice = "Your seats were released. Please pick them again." },
      onError = { error -> notice = "${error.code}: ${error.message}" },
      onSeatView = { viewed = it },
      // onExternalLink: leave it out and links open in the browser.
    )
  }

  notice?.let { text ->
    AlertDialog(
      onDismissRequest = { notice = null },
      confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } },
      text = { Text(text) },
    )
  }
}

/** Prices are integers in the currency's minor unit (agorot, fils, cents...). */
fun formatPrice(minor: Long, currency: String): String {
  val digits = runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrDefault(2).coerceAtLeast(0)
  var major = minor.toDouble()
  repeat(digits) { major /= 10 }
  return "%.${digits}f %s".format(major, currency)
}
