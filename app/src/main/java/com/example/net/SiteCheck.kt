package com.example.net

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * Gets past website security checks (Cloudflare "Just a moment…", DDoS-Guard).
 *
 * When a site answers with a check page, the address is opened in Plexo's own hidden browser,
 * which runs the check like Chrome does. The pass (cookies) is kept in the browser's cookie
 * store and reused for the add-on's next requests. If the check wants a tap ("I'm human"),
 * a small screen with the page appears so the user can tap it; it closes by itself.
 *
 * If a site keeps refusing requests that don't come from a browser, all of that site's pages
 * are read through the hidden browser from then on.
 */
object SiteCheck {
  private val main = Handler(Looper.getMainLooper())
  private val lock = ReentrantLock(true)
  private val challengeHits = ConcurrentHashMap<String, Int>()
  private val browserOnly = ConcurrentHashMap.newKeySet<String>()
  @Volatile private var appContext: Context? = null
  @Volatile private var webView: WebView? = null

  /** Turned off in Settings → the old behaviour (no browser fallback). */
  @Volatile var enabled: Boolean = true

  // Set by SiteCheckActivity when the visible check finishes.
  @Volatile internal var visibleLatch: CountDownLatch? = null
  @Volatile internal var visiblePassed: Boolean = false

  fun init(context: Context) {
    appContext = context.applicationContext
    StreamHeaders.init(context)
    enabled = context.getSharedPreferences("plexo_site_check", Context.MODE_PRIVATE).getBoolean("enabled", true)
  }

  fun setEnabled(context: Context, on: Boolean) {
    enabled = on
    context.getSharedPreferences("plexo_site_check", Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
    if (!on) browserOnly.clear()
  }

  private fun hostOf(url: String) = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()

  fun isBrowserOnly(url: String) = enabled && hostOf(url) in browserOnly

  /** Does this answer look like a security check instead of the real page? */
  fun isChallenge(code: Int, header: (String) -> String?, body: String): Boolean {
    if (header("cf-mitigated")?.contains("challenge", true) == true) return true
    val head = body.take(6000)
    val marker =
      head.contains("challenge-platform") || head.contains("cf-browser-verification") ||
        head.contains("<title>Just a moment", true) || head.contains("cf_chl_opt") ||
        head.contains("ddos-guard", true) || head.contains("Checking your browser", true)
    if (marker) return true
    val server = header("server").orEmpty().lowercase()
    return (code == 403 || code == 503 || code == 429) && (server.contains("cloudflare") || server.contains("ddos-guard"))
  }

  /** A request hit a check again; after twice, read that site only through the browser. */
  fun noteChallenge(url: String) {
    val host = hostOf(url)
    if (host.isBlank()) return
    val n = (challengeHits[host] ?: 0) + 1
    challengeHits[host] = n
    if (n >= 2) browserOnly.add(host)
  }

  /** Puts "a=1; b=2" cookies into the browser's cookie store for this address. */
  fun storeCookies(url: String, cookieHeader: String?) {
    if (cookieHeader.isNullOrBlank()) return
    val cm = CookieManager.getInstance()
    cookieHeader.split(";").map { it.trim() }.filter { it.contains("=") }.forEach { kv ->
      runCatching { cm.setCookie(url, kv) }
    }
  }

  fun storeSetCookie(url: String, setCookie: String) {
    runCatching { CookieManager.getInstance().setCookie(url, setCookie) }
  }

  private const val PROBE_JS =
    "(function(){var t=document.title||'';" +
      "var ch=!!document.querySelector('#challenge-form,#challenge-stage,#cf-challenge-running,.cf-turnstile,#turnstile-wrapper')" +
      "||/Just a moment|Checking your browser|DDoS-Guard|Attention Required/i.test(t);" +
      "var ct=document.contentType||'';" +
      "var b=ct.indexOf('html')>=0?document.documentElement.outerHTML:(document.body?document.body.innerText:'');" +
      "return JSON.stringify({ch:ch,rs:document.readyState,b:b});})()"

  /** Parses evaluateJavascript's result (a JSON-quoted string) into the probe object. */
  internal fun parseProbe(raw: String?): JSONObject? =
    runCatching { JSONObject(JSONArray("[" + (raw ?: "null") + "]").getString(0)) }.getOrNull()

  @SuppressLint("SetJavaScriptEnabled")
  private fun browser(): WebView {
    webView?.let { return it }
    val ctx = appContext ?: throw IOException("Browser not ready")
    val w = WebView(ctx)
    w.settings.javaScriptEnabled = true
    w.settings.domStorageEnabled = true
    w.settings.loadsImagesAutomatically = false
    w.settings.blockNetworkImage = true
    w.webViewClient = WebViewClient()
    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
    webView = w
    return w
  }

  /**
   * Loads [url] in the hidden browser and returns the page (HTML) or its text (JSON),
   * waiting while a security check runs. Never call this on the main thread.
   */
  fun browserGet(url: String, headers: Map<String, String>, timeoutMs: Long = 45_000): String {
    if (Looper.myLooper() == Looper.getMainLooper()) throw IOException("Site check can't run on the main thread")
    val ctx = appContext ?: throw IOException("Browser not ready")
    lock.lock()
    try {
      storeCookies(url, headers["Cookie"])
      val loadHeaders = headers.filterKeys { !it.equals("Cookie", true) && !it.equals("User-Agent", true) }
      var shownVisible = false
      val deadline = System.currentTimeMillis() + timeoutMs
      var challengeSince = 0L

      fun load() {
        val latch = CountDownLatch(1)
        main.post {
          runCatching { browser().loadUrl(url, loadHeaders) }
          latch.countDown()
        }
        latch.await(5, TimeUnit.SECONDS)
      }

      load()
      Thread.sleep(700)
      while (System.currentTimeMillis() < deadline) {
        val result = arrayOfNulls<String>(1)
        val latch = CountDownLatch(1)
        main.post {
          val w = webView
          if (w == null) latch.countDown()
          else w.evaluateJavascript(PROBE_JS) { r -> result[0] = r; latch.countDown() }
        }
        latch.await(8, TimeUnit.SECONDS)
        val probe = parseProbe(result[0])
        if (probe != null) {
          val challenged = probe.optBoolean("ch")
          val ready = probe.optString("rs") == "complete"
          val body = probe.optString("b")
          if (!challenged && ready && body.isNotBlank()) {
            CookieManager.getInstance().flush()
            return body
          }
          if (challenged) {
            if (challengeSince == 0L) challengeSince = System.currentTimeMillis()
            // The check didn't pass by itself: show it so the user can tap it.
            if (!shownVisible && System.currentTimeMillis() - challengeSince > 7_000) {
              shownVisible = true
              if (showVisibleCheck(ctx, url, loadHeaders)) {
                load()
                challengeSince = 0L
              }
            }
          }
        }
        Thread.sleep(800)
      }
      throw IOException("${hostOf(url)} is showing a security check that couldn't be passed. Try again in a minute.")
    } finally {
      lock.unlock()
    }
  }

  /** Opens the check full screen and waits (up to 2 minutes) until it passes or is closed. */
  private fun showVisibleCheck(ctx: Context, url: String, headers: Map<String, String>): Boolean {
    val latch = CountDownLatch(1)
    visibleLatch = latch
    visiblePassed = false
    val intent =
      Intent(ctx, SiteCheckActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .putExtra(SiteCheckActivity.EXTRA_URL, url)
        .putExtra(SiteCheckActivity.EXTRA_REFERER, headers["Referer"].orEmpty())
    runCatching { ctx.startActivity(intent) }.onFailure { return false }
    latch.await(120, TimeUnit.SECONDS)
    visibleLatch = null
    return visiblePassed
  }
}
