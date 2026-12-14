package com.seatmap3d

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.ColorInt
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.lang.ref.WeakReference
import java.security.SecureRandom
import kotlin.math.roundToInt

/**
 * The SeatMap3D seat picker in a WebView, for apps with XML layouts or views. Compose apps use
 * the [SeatMap3D] composable.
 *
 * ```kotlin
 * val seatMap = findViewById<SeatMap3DView>(R.id.seat_map)
 * seatMap.onCheckout = { selection -> startCheckout(selection.holdId) }
 * seatMap.options = SeatMap3DOptions(
 *   publicKey = "pk_live_...",
 *   externalEvent = show.id,
 *   origin = "https://tickets.example.com",
 * )
 * ```
 *
 * The widget runs as a page of [SeatMap3DOptions.origin], one of the origins registered for your
 * site, so the SeatMap3D API accepts your publishable key exactly as on your website. When the
 * buyer presses "Continue", [onCheckout] gets the selection: send its `holdId` to your server,
 * which verifies and books the hold with your secret key.
 *
 * With `mode = SeatMap3DMode.VIEW` it only shows the hall, with no booking: visitors look around
 * and see the view from any seat. Give `event` or `externalEvent` for an event's hall, or `venue`
 * for a venue from the SeatMap3D library.
 *
 * - Changing `publicKey`, `event`, `externalEvent`, `mode`, `venue`, `layout`, `origin`, `accent`,
 *   `widgetUrl`, `maxSeats` or `title` in [options] loads the widget again.
 * - Changing `lang` or `theme` switches in place.
 * - With a `wrap_content` height it fills the space its parent offers, or is 640dp tall where
 *   the height is unlimited (in a `ScrollView`).
 * - Call [destroy] when you are done with it (in `onDestroy`).
 */
public class SeatMap3DView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

  /** What the view shows. Null shows nothing. */
  public var options: SeatMap3DOptions? = null
    set(value) {
      val old = field
      field = value
      optionsChanged(old)
    }

  /** Switches language or theme, or clears the selection, from your code. */
  public var controller: SeatMap3DController? = null
    set(value) {
      val old = field
      field = value
      controllerChanged(old)
    }

  /** Your brand color for the widget, as a color int (alpha is dropped). Changing it reloads. */
  @get:ColorInt
  public var accent: Int?
    get() = options?.accent
    set(value) {
      options = options?.copy(accent = value)
    }

  /** The widget loaded the event. */
  public var onReady: ((SeatMap3DReady) -> Unit)? = null

  /** The selection changed (seats added or removed, or the hold renewed). */
  public var onSelectionChange: ((SeatMap3DSelection) -> Unit)? = null

  /** The buyer pressed "Continue". Send `selection.holdId` to your server. */
  public var onCheckout: ((SeatMap3DSelection) -> Unit)? = null

  /** The hold ran out and the seats were released. */
  public var onHoldExpired: (() -> Unit)? = null

  /**
   * Something went wrong. An invalid `origin`, a missing key or event, or a `venue` without view
   * mode, is `invalid_options`.
   */
  public var onError: ((SeatMap3DError) -> Unit)? = null

  /**
   * The buyer tapped a link in the widget (venue sources, map attribution). The WebView stays on
   * the seat map. Without a handler the link opens in the browser.
   */
  public var onExternalLink: ((Uri) -> Unit)? = null

  /**
   * View mode: a visitor opened the view from a seat (from the list, the row strip or the 3D map).
   * Never runs in book mode.
   */
  public var onSeatView: ((SeatMap3DViewedSeat) -> Unit)? = null

  private var webView: WebView? = null
  private val ownController = SeatMap3DController()
  private val activeController: SeatMap3DController get() = controller ?: ownController

  /** The normalized origin of the loaded page, or null when nothing valid is loaded. */
  private var pageOrigin: String? = null
  private var hostReady = false

  /** New for every page; see [HostPage.html]. */
  private var token = newToken()

  /** The origin the WebMessageListener accepts, or null if there is none. */
  private var listenerOrigin: String? = null
  private var javascriptInterfaceAdded = false

  init {
    // Layout previews in Android Studio have no WebView.
    if (!isInEditMode) webView = createWebView()
  }

  // Loading

  private fun optionsChanged(old: SeatMap3DOptions?) {
    val options = options ?: return unload()
    if (old == null || options.needsReload(old)) return load()
    // The same page: switch the language and theme in place when they change.
    val lang = options.lang
    if (lang != old.lang && lang != null && lang != activeController.shownLang) activeController.setLang(lang)
    val theme = options.theme
    if (theme != old.theme && theme != null && theme != activeController.shownTheme) activeController.setTheme(theme)
  }

  private fun controllerChanged(old: SeatMap3DController?) {
    val previous = old ?: ownController
    if (previous === activeController) return
    activeController.takeOver(previous)
    if (hostReady) activeController.attach(::runScript)
  }

  private fun load(lang: SeatMap3DLang? = null, theme: SeatMap3DTheme? = null) {
    var options = options ?: return unload()
    val web = webView ?: createWebView().also { webView = it }
    hostReady = false
    if (lang != null) options = options.copy(lang = lang)
    if (theme != null) options = options.copy(theme = theme)
    // A new page starts with these lang and theme; commands for the old one are moot.
    activeController.reset(options.lang, options.theme)
    contentDescription = options.title
    when (val validation = options.validate()) {
      is SeatMap3DOptions.Validation.Invalid -> {
        pageOrigin = null
        web.visibility = View.INVISIBLE
        web.loadUrl("about:blank")
        val error = validation.error
        post {
          val onError = onError
          if (onError != null) onError(error) else Log.e(TAG, error.message)
        }
      }
      is SeatMap3DOptions.Validation.Valid -> {
        val origin = validation.origin
        pageOrigin = origin
        token = newToken()
        installBridge(web, origin)
        web.visibility = View.VISIBLE
        web.loadDataWithBaseURL(HostPage.baseUrlFor(origin), HostPage.html(options, token), "text/html", "utf-8", null)
      }
    }
  }

  private fun unload() {
    hostReady = false
    pageOrigin = null
    activeController.reset()
    webView?.loadUrl("about:blank")
  }

  /** Stops the widget and frees its WebView. The view shows nothing afterwards. */
  public fun destroy() {
    hostReady = false
    pageOrigin = null
    activeController.reset()
    webView?.let {
      removeView(it)
      it.destroy()
    }
    webView = null
    listenerOrigin = null
    javascriptInterfaceAdded = false
  }

  private fun runScript(script: String) {
    webView?.evaluateJavascript(script, null)
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createWebView(): WebView {
    val web = ClaimingWebView(context)
    web.settings.javaScriptEnabled = true
    web.settings.domStorageEnabled = true
    // Transparent, so the page's rounded corners show the app behind them.
    web.setBackgroundColor(Color.TRANSPARENT)
    web.isVerticalScrollBarEnabled = false
    web.isHorizontalScrollBarEnabled = false
    web.overScrollMode = View.OVER_SCROLL_NEVER
    web.webViewClient = Client(this)
    // The widget is a cross-site frame of the host page.
    CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
    addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    return web
  }

  /**
   * Where the host page posts its messages. Only the host page itself may talk to the app: with
   * WebMessageListener the object exists only in frames of the page's origin and the app checks
   * that the message came from the main frame; on older WebViews every message must carry the
   * page's [token], which the widget iframe and anything it loads cannot read.
   */
  @SuppressLint("JavascriptInterface", "AddJavascriptInterface")
  private fun installBridge(web: WebView, origin: String) {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
      if (listenerOrigin == origin) return
      if (listenerOrigin != null) WebViewCompat.removeWebMessageListener(web, HostPage.BRIDGE_OBJECT)
      WebViewCompat.addWebMessageListener(web, HostPage.BRIDGE_OBJECT, setOf(origin)) { view, message, sourceOrigin, isMainFrame, _ ->
        val data = message.data ?: return@addWebMessageListener
        if (view === webView && isMainFrame && HostPage.normalizeOrigin(sourceOrigin.toString()) == pageOrigin) {
          receive(data)
        }
      }
      listenerOrigin = origin
    } else if (!javascriptInterfaceAdded) {
      web.addJavascriptInterface(JavascriptBridge(this), HostPage.BRIDGE_OBJECT)
      javascriptInterfaceAdded = true
    }
  }

  // Bridge

  internal fun receive(raw: String) {
    if (pageOrigin == null) return
    when (val message = BridgeMessage.parse(raw, token) ?: return) {
      BridgeMessage.HostReady -> {
        hostReady = true
        val view = WeakReference(this)
        activeController.attach { script -> view.get()?.runScript(script) }
      }
      is BridgeMessage.Ready -> {
        activeController.shownLang = message.ready.lang ?: activeController.shownLang
        onReady?.invoke(message.ready)
      }
      is BridgeMessage.SelectionChanged -> onSelectionChange?.invoke(message.selection)
      is BridgeMessage.Checkout -> onCheckout?.invoke(message.selection)
      BridgeMessage.HoldExpired -> onHoldExpired?.invoke()
      is BridgeMessage.Error -> onError?.invoke(message.error)
      is BridgeMessage.SeatView -> onSeatView?.invoke(message.seat)
    }
  }

  private fun shouldOverride(view: WebView, request: WebResourceRequest): Boolean {
    if (view !== webView) return true
    val origin = pageOrigin ?: return false
    // Frames inside the page (the widget iframe) load freely; the page itself stays put.
    if (!request.isForMainFrame) return false
    val widgetUrl = options?.widgetUrl ?: DEFAULT_WIDGET_URL
    if (HostPage.isAllowedNavigation(request.url.toString(), origin, widgetUrl)) return false
    openExternally(request.url)
    return true
  }

  private fun openExternally(url: Uri) {
    val scheme = url.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return
    val onExternalLink = onExternalLink
    if (onExternalLink != null) {
      onExternalLink(url)
      return
    }
    try {
      context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
      Log.w(TAG, "No app can open $url")
    }
  }

  /**
   * The WebView's renderer process ended (memory pressure, or a crash). The WebView cannot be used
   * again: make a new one and load the page, showing the language and theme the widget showed.
   */
  private fun renderProcessGone(view: WebView) {
    if (view !== webView) return
    removeView(view)
    view.destroy()
    webView = createWebView()
    listenerOrigin = null
    javascriptInterfaceAdded = false
    if (options != null) load(activeController.shownLang, activeController.shownTheme)
  }

  // Layout

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val metrics = resources.displayMetrics
    val width = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
      metrics.widthPixels
    } else {
      MeasureSpec.getSize(widthMeasureSpec)
    }
    val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
      (DEFAULT_HEIGHT_DP * metrics.density).roundToInt()
    } else {
      MeasureSpec.getSize(heightMeasureSpec)
    }
    super.onMeasure(
      MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
      MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
    )
  }

  private class Client(view: SeatMap3DView) : WebViewClient() {
    private val owner = WeakReference(view)

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
      owner.get()?.shouldOverride(view, request) ?: true

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
      val owner = owner.get()
      if (owner == null) view.destroy() else owner.renderProcessGone(view)
      return true
    }
  }

  /** The bridge on WebViews without WebMessageListener. Called on a background thread. */
  private class JavascriptBridge(view: SeatMap3DView) {
    private val owner = WeakReference(view)

    @JavascriptInterface
    fun postMessage(message: String) {
      val view = owner.get() ?: return
      view.post { view.receive(message) }
    }
  }

  /** The 3D view takes every gesture that starts on it, even inside a scroll view or a pager. */
  private class ClaimingWebView(context: Context) : WebView(context) {
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
      if (event.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
      return super.onTouchEvent(event)
    }
  }

  private companion object {
    const val TAG = "SeatMap3D"
    const val DEFAULT_HEIGHT_DP = 640

    private val random = SecureRandom()

    fun newToken(): String {
      val bytes = ByteArray(16)
      random.nextBytes(bytes)
      return bytes.joinToString("") { "%02x".format(it) }
    }
  }
}
