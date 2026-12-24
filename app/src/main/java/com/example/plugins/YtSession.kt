package com.example.plugins

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Keeps a real YouTube browser session for Cinora.
 *
 * A hidden mini-browser (WebView) opens youtube.com once, lets YouTube run its own checks, and
 * keeps the visitor token and cookies it hands out. Cinora then sends that token with its video
 * requests, so YouTube sees the same trusted browser instead of an unknown app. The session is
 * refreshed every few hours, and at once when YouTube starts asking "are you a bot?".
 */
object YtSession {
  private const val LIFE_MS = 6L * 60 * 60 * 1000
  private const val UA =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15"

  @Volatile private var appContext: Context? = null
  @Volatile var visitorData: String? = null
    private set
  @Volatile private var madeAt = 0L
  @Volatile private var lastForced = 0L
  private val lock = Any()

  fun init(context: Context) {
    appContext = context.applicationContext
    if (visitorData == null) {
      runCatching {
        val sp = context.getSharedPreferences("yt_session", Context.MODE_PRIVATE)
        sp.getString("visitor", null)?.let {
          visitorData = it
          madeAt = sp.getLong("at", 0L)
        }
      }
    }
  }

  private fun fresh() = visitorData != null && System.currentTimeMillis() - madeAt < LIFE_MS

  /** Starts making a session in the background, if there isn't a fresh one. */
  fun warmUp() {
    if (fresh()) return
    Thread({ runCatching { ensure() } }, "yt-session").start()
  }

  /**
   * The session's visitor token, making one first if needed (takes a few seconds the first time).
   * Never call on the main thread.
   */
  fun ensure(force: Boolean = false): String? {
    if (!force && fresh()) return visitorData
    synchronized(lock) {
      if (!force && fresh()) return visitorData
      // A forced refresh at most once a minute: YouTube must not see a storm of new sessions.
      if (force && System.currentTimeMillis() - lastForced < 60_000) return visitorData
      if (force) lastForced = System.currentTimeMillis()
      val made = runCatching { makeInWebView() }.getOrNull()
      if (!made.isNullOrBlank()) {
        visitorData = made
        madeAt = System.currentTimeMillis()
        runCatching {
          appContext?.getSharedPreferences("yt_session", Context.MODE_PRIVATE)?.edit()
            ?.putString("visitor", made)?.putLong("at", madeAt)?.apply()
        }
      }
      return visitorData
    }
  }

  /** YouTube's cookies in the mini-browser (includes the account, if the user signed in). */
  fun cookies(): String =
    runCatching { CookieManager.getInstance().getCookie("https://www.youtube.com") }.getOrNull().orEmpty()

  @SuppressLint("SetJavaScriptEnabled")
  private fun makeInWebView(): String? {
    val ctx = appContext ?: return null
    if (Looper.myLooper() == Looper.getMainLooper()) return null
    val latch = CountDownLatch(1)
    var result: String? = null
    var web: WebView? = null
    val main = Handler(Looper.getMainLooper())
    main.post {
      runCatching {
        val w = WebView(ctx)
        web = w
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.userAgentString = UA
        // Only the page's code matters: no pictures, to keep it light on weak networks.
        w.settings.loadsImagesAutomatically = false
        w.settings.blockNetworkImage = true
        w.webViewClient =
          object : WebViewClient() {
            private var asked = false

            override fun onPageFinished(view: WebView, url: String?) {
              if (asked) return
              asked = true
              // Give YouTube's own checks a moment to finish before reading the token.
              main.postDelayed({
                view.evaluateJavascript(
                  "(function(){try{return (window.ytcfg&&ytcfg.get('VISITOR_DATA'))||''}catch(e){return ''}})()"
                ) { v ->
                  result = v?.trim('"')?.replace("\\u003d", "=")?.takeIf { it.length > 10 }
                  latch.countDown()
                }
              }, 1500)
            }
          }
        w.loadUrl("https://www.youtube.com/")
      }.onFailure { latch.countDown() }
    }
    latch.await(20, TimeUnit.SECONDS)
    main.post {
      runCatching {
        web?.stopLoading()
        web?.destroy()
      }
      runCatching { CookieManager.getInstance().flush() }
    }
    return result
  }

  /** True when an error message is YouTube's "sign in to confirm you're not a bot" check. */
  fun isBotCheck(reason: String?): Boolean {
    val r = reason.orEmpty()
    return r.contains("SignInConfirmNotBot") || r.contains("LOGIN_REQUIRED") ||
      r.contains("not a bot", ignoreCase = true)
  }
}
