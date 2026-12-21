package com.nejuni.mini

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.Toast
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.text.InputType

class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var bar: EditText
    private lateinit var progressBar: ProgressBar

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = android.view.View.GONE
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(3)))

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    if (!bar.hasFocus()) bar.setText(url)
                    view.evaluateJavascript(touchJs, null)
                }
                override fun onPageFinished(view: WebView, url: String) {
                    if (!bar.hasFocus()) bar.setText(url)
                    view.evaluateJavascript(touchJs, null)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    progressBar.progress = newProgress
                    progressBar.visibility =
                        if (newProgress in 1..99) android.view.View.VISIBLE else android.view.View.GONE
                }
            }
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        web.isLongClickable = true
        web.setOnLongClickListener { true }
        web.isHapticFeedbackEnabled = false
        setupLongPressCopy()

        bar = EditText(this).apply {
            hint = getString(R.string.hint)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            gravity = Gravity.CENTER_VERTICAL
            textSize = 16f
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F1F3F4"))
                cornerRadius = dp(26).toFloat()
            }
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    go(text.toString())
                    true
                } else false
            }
        }
        val lp = LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(10), dp(8), dp(10), dp(10))
        }
        root.addView(bar, lp)

        setContentView(root)

        intent?.data?.let { web.loadUrl(it.toString()) }
        openBar()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var startX = 0f
    private var startY = 0f

    private val touchJs = """
        (function(){
          if(window.__miniInit)return;
          window.__miniInit=1; window.__miniLink='';
          document.addEventListener('touchstart',function(e){
            var l='';
            try{
              var t=e.target;
              var a=t.closest&&t.closest('a[href]');
              if(a){l=a.href;}
              else{var i=t.closest&&t.closest('img'); if(i)l=i.currentSrc||i.src||'';}
            }catch(x){}
            window.__miniLink=(typeof l==='string')?l:'';
          },{capture:true,passive:true});
        })();
    """.trimIndent()

    private fun copyLink(raw: String?) {
        if (raw.isNullOrEmpty() || !(raw.startsWith("http://") || raw.startsWith("https://"))) return
        val clip = ClipData.newPlainText("link", cleanUrl(raw))
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        }
    }

    private val copyRunnable = Runnable {
        web.evaluateJavascript("(function(){return window.__miniLink||''})()") { v ->
            var link: String? = try {
                org.json.JSONTokener(v ?: "").nextValue()?.toString()
            } catch (e: Exception) {
                null
            }
            if (link.isNullOrEmpty() || link == "null") {
                val r = web.hitTestResult
                link = when (r.type) {
                    WebView.HitTestResult.SRC_ANCHOR_TYPE,
                    WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE,
                    WebView.HitTestResult.IMAGE_TYPE -> r.extra
                    else -> null
                }
            }
            if (link.isNullOrEmpty()) {
                Toast.makeText(this, "DEBUG: no link found under finger", Toast.LENGTH_SHORT).show()
            } else {
                copyLink(link)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupLongPressCopy() {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        web.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = e.x
                    startY = e.y
                    handler.removeCallbacks(copyRunnable)
                    handler.postDelayed(copyRunnable, 2000)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(e.x - startX) > slop || Math.abs(e.y - startY) > slop)
                        handler.removeCallbacks(copyRunnable)
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (e.eventTime - e.downTime < 2000) {
                        Toast.makeText(this, "DEBUG: touch cancelled at " + (e.eventTime - e.downTime) + "ms", Toast.LENGTH_SHORT).show()
                    }
                    handler.removeCallbacks(copyRunnable)
                }
                MotionEvent.ACTION_POINTER_DOWN,
                MotionEvent.ACTION_UP -> handler.removeCallbacks(copyRunnable)
            }
            false
        }
    }

    private val trackers = setOf(
        "fbclid", "gclid", "dclid", "msclkid", "igshid", "si", "yclid",
        "mc_cid", "mc_eid", "ref_src", "_ga", "spm"
    )

    private fun cleanUrl(raw: String): String {
        return try {
            var u = Uri.parse(raw)
            val host = u.host ?: return raw
            if (host.contains("google.") && u.path == "/url") {
                (u.getQueryParameter("q") ?: u.getQueryParameter("url"))?.let { u = Uri.parse(it) }
            }
            if (u.isOpaque) return raw
            val b = u.buildUpon().clearQuery()
            for (k in u.queryParameterNames) {
                if (k.startsWith("utm_") || k in trackers) continue
                for (v in u.getQueryParameters(k)) b.appendQueryParameter(k, v)
            }
            b.build().toString()
        } catch (e: Exception) {
            raw
        }
    }

    private fun openBar() {
        bar.requestFocus()
        bar.post {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(bar, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun go(input: String) {
        val q = input.trim()
        if (q.isEmpty()) return
        val url = when {
            q.startsWith("http://") || q.startsWith("https://") -> q
            !q.contains(' ') && q.contains('.') -> "https://$q"
            else -> "https://www.google.com/search?q=" + Uri.encode(q)
        }
        web.loadUrl(url)
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(bar.windowToken, 0)
        bar.clearFocus()
        web.requestFocus()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.data?.let { web.loadUrl(it.toString()) }
    }
}
