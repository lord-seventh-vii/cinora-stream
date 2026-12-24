package com.example.net

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity

/** Shows a site's security check so the user can tap "I'm human". Closes itself once it passes. */
class SiteCheckActivity : ComponentActivity() {
  companion object {
    const val EXTRA_URL = "url"
    const val EXTRA_REFERER = "referer"
  }

  private val handler = Handler(Looper.getMainLooper())
  private var web: WebView? = null
  private var passedChecks = 0
  private var finishedWithResult = false

  @SuppressLint("SetJavaScriptEnabled")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val url = intent.getStringExtra(EXTRA_URL).orEmpty()
    val referer = intent.getStringExtra(EXTRA_REFERER).orEmpty()
    val host = runCatching { android.net.Uri.parse(url).host }.getOrNull().orEmpty()

    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(Color.parseColor("#0E1014"))
    }
    val title = TextView(this).apply {
      text = "Checking $host…\nIf a box appears, tap it. This closes by itself."
      setTextColor(Color.WHITE)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
      gravity = Gravity.CENTER
      val pad = (16 * resources.displayMetrics.density).toInt()
      setPadding(pad, pad * 3, pad, pad)
    }
    val w = WebView(this).apply {
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = true
      webViewClient = WebViewClient()
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
    web = w
    root.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    root.addView(w, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    // Never trap the user: a Close button is always there, a hint appears if it drags on,
    // and the screen gives up by itself after 2 minutes.
    val close = android.widget.Button(this).apply {
      text = "Close"
      setOnClickListener { done(false) }
    }
    root.addView(close, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    handler.postDelayed({
      title.text = "Still checking $host…\nIf it keeps spinning, tap Close. This site may not work in Cinora right now."
    }, 40_000)
    handler.postDelayed({ done(false) }, 120_000)
    setContentView(root)

    val headers = if (referer.isNotBlank()) mapOf("Referer" to referer) else emptyMap()
    w.loadUrl(url, headers)
    handler.postDelayed(::probe, 1500)
  }

  private fun probe() {
    val w = web ?: return
    w.evaluateJavascript(
      "(function(){var t=document.title||'';" +
        "var ch=!!document.querySelector('#challenge-form,#challenge-stage,#cf-challenge-running,.cf-turnstile,#turnstile-wrapper')" +
        "||/Just a moment|Checking your browser|DDoS-Guard|Attention Required/i.test(t);" +
        "return JSON.stringify({ch:ch,rs:document.readyState,b:''});})()"
    ) { r ->
      val o = SiteCheck.parseProbe(r)
      if (o != null && !o.optBoolean("ch") && o.optString("rs") == "complete") passedChecks++ else passedChecks = 0
      if (passedChecks >= 2) done(true) else handler.postDelayed(::probe, 1000)
    }
  }

  private fun done(passed: Boolean) {
    if (finishedWithResult) return
    finishedWithResult = true
    CookieManager.getInstance().flush()
    SiteCheck.visiblePassed = passed
    SiteCheck.visibleLatch?.countDown()
    finish()
  }

  override fun onDestroy() {
    handler.removeCallbacksAndMessages(null)
    if (!finishedWithResult) done(false)
    web?.destroy()
    web = null
    super.onDestroy()
  }
}
