package com.companion.codeforces

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var statementWeb: WebView
    private var pendingCode = ""
    private var pendingLanguage = "Python 3"
    private var pendingContest = 0
    private var pendingIndex = "A"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep the app below the status bar and above the navigation bar.
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.statusBarColor = Color.rgb(9, 13, 24)
        window.navigationBarColor = Color.rgb(9, 13, 24)
        window.decorView.systemUiVisibility = 0

        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)

        web = WebView(this)
        statementWeb = WebView(this)
        statementWeb.settings.javaScriptEnabled = true
        statementWeb.settings.domStorageEnabled = true
        statementWeb.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url?.contains("codeforces.com/contest/") == true) {
                    view?.evaluateJavascript("(function(){var e=document.querySelector('.problem-statement');return e?e.innerHTML:''})()") { value ->
                        val decoded = try { org.json.JSONTokener(value).nextValue() as? String ?: "" } catch (_: Exception) { "" }
                        val safe = org.json.JSONObject.quote(decoded)
                        web.evaluateJavascript("window.onStatementLoaded && window.onStatementLoaded($safe, ${if (decoded.isBlank()) "'Could not extract the statement. Check your connection or open the official page.'" else "null"})", null)
                    }
                }
            }
        }
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.settings.allowContentAccess = true
        cookies.setAcceptThirdPartyCookies(web, true)
        web.webChromeClient = WebChromeClient()
        web.addJavascriptInterface(Bridge(), "Android")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                // Keep Codeforces authentication and its redirects inside this same WebView
                // so its session cookies remain available to the submission form.
                val host = request?.url?.host ?: return false
                return if (host == "codeforces.com" || host.endsWith(".codeforces.com")) {
                    false
                } else {
                    false
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                cookies.flush()
                if (url?.startsWith("https://codeforces.com") == true ||
                    url?.startsWith("https://www.codeforces.com") == true) {
                    val lang = pendingLanguage.replace("'", "\\'")
                    val code = pendingCode.replace("\\", "\\\\").replace("`", "\\`").replace("$", "\\$")
                    val onSubmit = url.contains("/submit")
                    val script = """
                        (function(){
                          if (!document.getElementById('cc-return')) {
                            const b=document.createElement('button'); b.id='cc-return'; b.textContent='← Return to Companion';
                            b.style='position:fixed;bottom:16px;right:12px;z-index:999999;background:#326de0;color:white;border:0;border-radius:24px;padding:12px 16px;font:bold 14px sans-serif;box-shadow:0 4px 18px #0008';
                            b.onclick=function(){Android.goHome()}; document.body.appendChild(b);
                          }
                          ${if (onSubmit) """
                          const code = `$code`;
                          const selects = [...document.querySelectorAll('select')];
                          const wanted = '${lang.lowercase()}';
                          const hints = wanted.includes('python') ? ['python 3','python'] : wanted.includes('c++20') ? ['gnu g++20','gnu c++20','c++20'] : wanted.includes('c++17') ? ['gnu g++17','gnu c++17','c++17'] : wanted.includes('java') ? ['java 21','java'] : wanted.includes('javascript') ? ['node.js','javascript'] : wanted.includes('c#') ? ['c#','csharp'] : wanted.includes('go') ? ['go'] : wanted.includes('rust') ? ['rust'] : [];
                          const sel = selects.find(s => [...s.options].some(o => hints.some(h=>o.text.toLowerCase().includes(h))));
                          if(sel){ const opt=[...sel.options].find(o=>hints.some(h=>o.text.toLowerCase().includes(h))); if(opt){sel.value=opt.value;sel.dispatchEvent(new Event('change',{bubbles:true}));} }
                          const area=document.querySelector('textarea[name="source"]')||document.querySelector('textarea');
                          if(area){area.value=code;area.dispatchEvent(new Event('input',{bubbles:true}));area.dispatchEvent(new Event('change',{bubbles:true}));}
                          const n=document.createElement('div');n.style='position:sticky;top:0;z-index:99998;background:#172554;color:white;padding:12px;font:14px sans-serif;border-radius:8px;margin:8px';
                          n.textContent='Companion prefilled your code. Review the problem, language and source, then press Submit on Codeforces.';document.body.prepend(n);
                          """ else ""}
                        })();
                    """.trimIndent()
                    view?.evaluateJavascript(script, null)
                }
            }
        }

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.rgb(9, 13, 24))
        root.setOnApplyWindowInsetsListener { v, insets ->
            val top = insets.systemWindowInsetTop
            val bottom = insets.systemWindowInsetBottom
            v.setPadding(0, top, 0, bottom)
            insets
        }
        root.addView(web, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        root.requestApplyInsets()
        web.loadUrl("file:///android_asset/index.html")
    }

    inner class Bridge {
        @JavascriptInterface fun loadProblemStatement(contestId: Int, index: String) {
            runOnUiThread { statementWeb.loadUrl("https://codeforces.com/contest/$contestId/problem/$index") }
        }
        @JavascriptInterface fun openSubmission(contestId: Int, submissionId: Int) { runOnUiThread { web.loadUrl("https://codeforces.com/contest/$contestId/submission/$submissionId") } }
        @JavascriptInterface fun openProblem(url: String) { runOnUiThread { web.loadUrl(url) } }
        @JavascriptInterface fun openLogin() {
            runOnUiThread {
                CookieManager.getInstance().setAcceptCookie(true)
                web.loadUrl("https://codeforces.com/enter")
            }
        }
        @JavascriptInterface fun prepareSubmission(contestId: Int, index: String, code: String, language: String) {
            pendingContest = contestId
            pendingIndex = index
            pendingCode = code
            pendingLanguage = language
            runOnUiThread {
                CookieManager.getInstance().flush()
                web.loadUrl("https://codeforces.com/contest/$contestId/submit")
            }
        }
        @JavascriptInterface fun goHome() {
            runOnUiThread {
                CookieManager.getInstance().flush()
                web.loadUrl("file:///android_asset/index.html")
            }
        }
        @JavascriptInterface fun isLoggedIn(): Boolean {
            val cookie = CookieManager.getInstance().getCookie("https://codeforces.com") ?: return false
            return cookie.split(";").any { it.trim().startsWith("JSESSIONID=") }
        }
    }

    @Deprecated("Deprecated in Java") override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
