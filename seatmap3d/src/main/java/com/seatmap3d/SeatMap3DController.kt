package com.seatmap3d

import androidx.annotation.MainThread

/**
 * Switches the language or theme of a SeatMap3D view, or clears the buyer's selection, without
 * loading it again.
 *
 * ```kotlin
 * val seats = rememberSeatMap3DController()
 * SeatMap3D(publicKey = ..., externalEvent = ..., origin = ..., controller = seats)
 * seats.setLang(SeatMap3DLang.EN)
 * ```
 *
 * Calls made before the widget has loaded are delivered once it is ready; only the latest call of
 * each kind is kept. Use it on the main thread.
 */
@MainThread
public class SeatMap3DController {
  private var run: ((String) -> Unit)? = null
  private val pending = LinkedHashMap<String, String>()

  /** The language and theme the widget shows, or was last told to show. */
  internal var shownLang: SeatMap3DLang? = null
  internal var shownTheme: SeatMap3DTheme? = null

  /** Whether the widget's page is loaded, so calls run right away. */
  public val isAttached: Boolean get() = run != null

  public fun setLang(lang: SeatMap3DLang) {
    shownLang = lang
    send("setLang", HostCommand.setLang(lang))
  }

  public fun setTheme(theme: SeatMap3DTheme) {
    shownTheme = theme
    send("setTheme", HostCommand.setTheme(theme))
  }

  public fun clearSelection() {
    send("clearSelection", HostCommand.clearSelection())
  }

  private fun send(kind: String, script: String) {
    val run = run
    if (run != null) {
      run(script)
      return
    }
    pending.remove(kind)
    pending[kind] = script
  }

  /** The page is ready: run what is waiting, then run calls as they come. */
  internal fun attach(run: (String) -> Unit) {
    this.run = run
    val queued = pending.values.toList()
    pending.clear()
    queued.forEach(run)
  }

  /** A new page is loading (or the view is gone): forget the old page and what waited for it. */
  internal fun reset(lang: SeatMap3DLang? = null, theme: SeatMap3DTheme? = null) {
    run = null
    pending.clear()
    shownLang = lang
    shownTheme = theme
  }

  /** This controller replaces [previous] on a view. */
  internal fun takeOver(previous: SeatMap3DController) {
    reset(previous.shownLang, previous.shownTheme)
    previous.reset()
  }
}
