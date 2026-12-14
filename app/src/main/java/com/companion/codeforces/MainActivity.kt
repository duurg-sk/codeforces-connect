package com.companion.codeforces

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var statementWeb: WebView
    private lateinit var cfWeb: WebView
    private var pendingCode = ""
    private var pendingLanguage = "Python 3"
    private var pendingProblemIndex = ""
    private var pendingAction = ""
    private var submissionFormInjected = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.statusBarColor = Color.rgb(9, 13, 24)
        window.navigationBarColor = Color.rgb(9, 13, 24)
        window.decorView.systemUiVisibility = 0

        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)

        fun configuredWebView(): WebView {
            return WebView(this).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                webChromeClient = WebChromeClient()
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            }
        }

        web = configuredWebView()
        statementWeb = configuredWebView()
        cfWeb = configuredWebView()
        web.addJavascriptInterface(Bridge(), "Android")

        statementWeb.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url?.contains("codeforces.com/contest/") == true) {
                    view?.evaluateJavascript("(function(){var e=document.querySelector('.problem-statement');return e?e.innerHTML:''})()") { value ->
                        val decoded = try { JSONTokener(value).nextValue() as? String ?: "" } catch (_: Exception) { "" }
                        val safe = JSONObject.quote(decoded)
                        val error = if (decoded.isBlank()) JSONObject.quote("Could not load the statement. Check your connection.") else "null"
                        web.evaluateJavascript("window.onStatementLoaded && window.onStatementLoaded($safe, $error)", null)
                    }
                }
            }
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                cookies.flush()
                if (url?.startsWith("https://codeforces.com") == true ||
                    url?.startsWith("https://www.codeforces.com") == true) {
                    view?.evaluateJavascript("""
                        (function(){
                          if (!document.getElementById('cc-return')) {
                            const b=document.createElement('button'); b.id='cc-return'; b.textContent='← Return to Codeforces Connect';
                            b.style='position:fixed;bottom:16px;right:12px;z-index:999999;background:#326de0;color:white;border:0;border-radius:24px;padding:12px 16px;font:bold 14px sans-serif;box-shadow:0 4px 18px #0008';
                            b.onclick=function(){Android.goHome()}; document.body.appendChild(b);
                          }
                        })();
                    """.trimIndent(), null)
                }
            }
        }

        cfWeb.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                cookies.flush()
                when (pendingAction) {
                    "submit" -> {
                        val pageUrl = url.orEmpty()
                        if (pageUrl.contains("/enter") || pageUrl.contains("/login")) {
                            finishSubmission("Codeforces redirected to its login page. Your signed-in session was not available in the submission WebView. Open Connect account → Log in, then retry.", false, 0)
                        } else if (!submissionFormInjected && pageUrl.contains("/submit")) {
                            submissionFormInjected = true
                            injectAndSubmit()
                        } else if (submissionFormInjected) {
                            inspectSubmissionResponse()
                        }
                    }
                    "source" -> extractSubmissionSource()
                }
            }
        }

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.rgb(9, 13, 24))
        root.addView(web, FrameLayout.LayoutParams(-1, -1))
        root.addView(statementWeb, FrameLayout.LayoutParams(1, 1))
        root.addView(cfWeb, FrameLayout.LayoutParams(1, 1))
        statementWeb.visibility = android.view.View.INVISIBLE
        cfWeb.visibility = android.view.View.INVISIBLE
        setContentView(root)
        web.loadUrl("file:///android_asset/index.html")
    }

    private fun injectAndSubmit() {
        val code = JSONObject.quote(pendingCode)
        val language = JSONObject.quote(pendingLanguage)
        val script = """
            (function(){
              const code=$code, language=$language, problemIndex=${JSONObject.quote(pendingProblemIndex)};
              const forms=[...document.forms];
              const form=forms.find(f=>f.querySelector('select[name="programTypeId"]') && f.querySelector('textarea[name="source"]')) || document.querySelector('#submitForm') || forms.find(f=>f.querySelector('textarea[name="source"]'));
              const select=form?.querySelector('select[name="programTypeId"]') || document.querySelector('select[name="programTypeId"]');
              // Codeforces' standard submit form names this field submittedProblemIndex.
              // Keep the older alias as a fallback for alternate contest pages.
              const problemSelect=form?.querySelector('select[name="submittedProblemIndex"],select[name="submittedProblemCode"]')
                || document.querySelector('select[name="submittedProblemIndex"],select[name="submittedProblemCode"]')
                || [...document.querySelectorAll('select')].find(s=>[...s.options].some(o=>{
                  const v=(o.value||'').trim().toUpperCase();
                  return v===problemIndex.toUpperCase() || new RegExp('^'+problemIndex.toUpperCase()+'(?:\\\\s|$)').test((o.textContent||'').trim().toUpperCase());
                }));
              const area=form?.querySelector('textarea[name="source"]') || document.querySelector('textarea[name="source"]');
              if(!form || !select || !area) {
                const title=(document.querySelector('h1,h2')?.innerText||'').trim();
                const body=(document.body?.innerText||'').slice(0,350);
                return JSON.stringify({ok:false,message:'Could not load the Codeforces submission form. Page: '+title+'. '+body});
              }
              if(!problemSelect) return JSON.stringify({ok:false,message:'Could not find the Codeforces problem selector. No submission was sent.'});
              const problemOption=[...problemSelect.options].find(o=>{
                const value=String(o.value||'').trim().toUpperCase();
                const label=(o.textContent||'').replace(/\\s+/g,' ').trim().toUpperCase();
                return value===problemIndex.toUpperCase() ||
                  value.endsWith('/'+problemIndex.toUpperCase()) ||
                  label===problemIndex.toUpperCase() ||
                  label.startsWith(problemIndex.toUpperCase()+' -') ||
                  label.startsWith(problemIndex.toUpperCase()+' ');
              });
              if(!problemOption) return JSON.stringify({ok:false,message:'Could not select problem '+problemIndex+' in the Codeforces submission form. No submission was sent.'});
              problemSelect.value=problemOption.value;
              problemSelect.dispatchEvent(new Event('change',{bubbles:true}));
              const l=language.toLowerCase();
              const option=[...select.options].find(o=>{
                const t=(o.textContent||'').toLowerCase().replace(/\s+/g,' ').trim();
                if(l.startsWith('python')) return /python\s*3/.test(t);
                if(l.includes('c++20')) return /g\+\+\s*20|c\+\+\s*20/.test(t);
                if(l.includes('c++17')) return /g\+\+\s*17|c\+\+\s*17/.test(t);
                if(l.includes('java')) return /java/.test(t);
                if(l.includes('javascript')) return /node\.js|javascript/.test(t);
                if(l.includes('c#')) return /c#|csharp/.test(t);
                if(l.includes('go')) return /go\s*\(/.test(t) || /^go\b/.test(t);
                if(l.includes('rust')) return /rust/.test(t);
                return false;
              });
              if(!option) return JSON.stringify({ok:false,message:'Codeforces does not list a matching '+language+' option. No submission was sent.'});
              select.value=option.value;
              select.dispatchEvent(new Event('change',{bubbles:true}));
              if(select.value!==option.value) return JSON.stringify({ok:false,message:'Could not set the selected Codeforces language. No submission was sent.'});
              const editorHost=form.querySelector('.CodeMirror');
              const codeEditor=editorHost && editorHost.CodeMirror;
              if(codeEditor && typeof codeEditor.setValue==='function') codeEditor.setValue(code);
              area.value=code;
              area.dispatchEvent(new Event('input',{bubbles:true}));
              area.dispatchEvent(new Event('change',{bubbles:true}));
              const controls=[...form.querySelectorAll('input[type="submit"],button[type="submit"],input.submit,button.submit,button,input[type="button"]')];
              const submit=controls.find(x=>{
                const label=[x.value,x.textContent,x.getAttribute('aria-label'),x.title].filter(Boolean).join(' ').trim().toLowerCase();
                return /(^|\s)submit(\s|$)/.test(label);
              });
              if(submit && !submit.disabled && typeof form.requestSubmit==='function') {
                form.requestSubmit(submit);
                return JSON.stringify({ok:true,message:'Submission form dispatched.'});
              }
              if(typeof form.requestSubmit==='function') {
                form.requestSubmit();
                return JSON.stringify({ok:true,message:'Submission form dispatched.'});
              }
              if(typeof form.submit==='function') {
                form.submit();
                return JSON.stringify({ok:true,message:'Submission form dispatched.'});
              }
              return JSON.stringify({ok:false,message:'The Codeforces form loaded, but its Submit control is disabled or unavailable. Check whether Codeforces requires login or verification.'});
            })();
        """.trimIndent()
        cfWeb.evaluateJavascript(script) { value ->
            val result = try { JSONObject(JSONTokener(value).nextValue() as String) } catch (_: Exception) { JSONObject() }
            if (!result.optBoolean("ok", false)) {
                finishSubmission(result.optString("message", "Could not prepare the submission."), false, 0)
            } else {
                web.evaluateJavascript("window.onSubmissionResult && window.onSubmissionResult('Submission request sent. Waiting for Codeforces confirmation…', false, 0)", null)
                // Some Codeforces responses do not trigger a WebView page-finished callback
                // (for example, when validation or an intermediate response keeps the same URL).
                // Always inspect the resulting document after a short delay as a fallback.
                cfWeb.postDelayed({
                    if (pendingAction == "submit" && submissionFormInjected) {
                        inspectSubmissionResponse()
                    }
                }, 3000)
            }
        }
    }

    private fun inspectSubmissionResponse() {
        cfWeb.evaluateJavascript("""
            (function(){
              const text=(document.body?.innerText||'').slice(0,5000);
              const links=[...document.querySelectorAll('a[href]')].map(a=>a.href);
              const match=links.join(' ').match(/\/submission\/(\d+)/);
              const id=match?Number(match[1]):0;
              const url=location.href;
              const title=(document.title||'').slice(0,160);
              const stillForm=!!(document.querySelector('form#submitForm textarea[name="source"]') || document.querySelector('textarea[name="source"]'));
              const login=/login|enter your handle|you are not authorized/i.test(text) && !/submitted/i.test(text);
              const error=/error|invalid|csrf|too fast|not allowed|must be logged/i.test(text);
              const ok=!!id || /solution submitted|submission has been successfully|submitted successfully/i.test(text);
              return JSON.stringify({text:text.slice(0,1400),id:id,ok:ok,bad:login,url:url,title:title,stillForm:stillForm,error:error});
            })();
        """.trimIndent()) { value ->
            val result = try { JSONObject(JSONTokener(value).nextValue() as String) } catch (_: Exception) { JSONObject() }
            val id = result.optInt("id", 0)
            val bad = result.optBoolean("bad", false)
            val ok = result.optBoolean("ok", false) && !bad
            val message = when {
                bad -> "Codeforces requires you to sign in again. Open Connect account → Log in, then retry."
                ok -> "Your solution was submitted to Codeforces."
                else -> {
                    val details = result.optString("text", "").replace("\\s+".toRegex(), " ").take(650)
                    val url = result.optString("url", "")
                    val title = result.optString("title", "")
                    val state = if (result.optBoolean("stillForm")) "The submission form is still open." else "The submission form has changed or redirected."
                    "Submission NOT confirmed. $state Page: $title ($url). Codeforces says: $details"
                }
            }
            finishSubmission(message, ok, id)
        }
    }

    private fun finishSubmission(message: String, success: Boolean, submissionId: Int) {
        pendingAction = ""
        submissionFormInjected = false
        web.evaluateJavascript("window.onSubmissionResult && window.onSubmissionResult(${JSONObject.quote(message)}, $success, $submissionId)", null)
    }

    private fun extractSubmissionSource() {
        cfWeb.evaluateJavascript("""
            (function(){
              const node=document.querySelector('#program-source-text') || document.querySelector('.program-source') || document.querySelector('pre');
              const text=(document.body?.innerText||'');
              if(!node) return JSON.stringify({ok:false,message:/login|enter your handle/i.test(text)?'Sign in to Codeforces inside the app to view this source.':'Could not locate the source code on this submission page.'});
              return JSON.stringify({ok:true,code:node.innerText||node.textContent||''});
            })();
        """.trimIndent()) { value ->
            val result = try { JSONObject(JSONTokener(value).nextValue() as String) } catch (_: Exception) { JSONObject() }
            pendingAction = ""
            val code = result.optString("code", "")
            web.evaluateJavascript(
                "window.onSourceLoaded && window.onSourceLoaded('Codeforces submission', ${JSONObject.quote(code)}, ${if (result.optBoolean("ok")) "null" else JSONObject.quote(result.optString("message", "Source unavailable"))})",
                null
            )
        }
    }

    private val compilerKeyAlias = "codeforces_connect_compiler_key"
    private val compilerPrefs by lazy { getSharedPreferences("compiler_api", MODE_PRIVATE) }

    private fun encryptionKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(compilerKeyAlias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                compilerKeyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun readCompilerApiKey(): String? {
        return try {
            val stored = compilerPrefs.getString("encrypted_key", null) ?: return null
            val parts = stored.split(":")
            if (parts.size != 2) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), javax.crypto.spec.GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Exception) { null }
    }

    private fun storeCompilerApiKey(value: String): Boolean {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
            val encrypted = Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            compilerPrefs.edit().putString("encrypted_key", "$iv:$encrypted").commit()
        } catch (_: Exception) { false }
    }

    inner class Bridge {
        @JavascriptInterface fun hasCompilerApiKey(): Boolean = readCompilerApiKey() != null
        @JavascriptInterface fun saveCompilerApiKey(value: String): Boolean {
            val cleaned = value.trim()
            return cleaned.isNotEmpty() && storeCompilerApiKey(cleaned)
        }
        @JavascriptInterface fun removeCompilerApiKey() {
            compilerPrefs.edit().remove("encrypted_key").apply()
        }

        @JavascriptInterface fun runCode(language: String, version: String, code: String, input: String) {
            Thread {
                var output = ""
                var connection: HttpURLConnection? = null
                try {
                    val apiKey = readCompilerApiKey()
                    if (apiKey.isNullOrBlank()) {
                        output = "Add your OnlineCompiler API key in API Settings first."
                        runOnUiThread {
                            web.evaluateJavascript("window.onCodeRunResult && window.onCodeRunResult(${JSONObject.quote(output)})", null)
                        }
                        return@Thread
                    }
                    val fileName = when (language) {
                        "python" -> "main.py"
                        "cpp" -> "main.cpp"
                        "java" -> "Main.java"
                        "javascript" -> "main.js"
                        "csharp" -> "Main.cs"
                        "go" -> "main.go"
                        "rust" -> "main.rs"
                        else -> "main.txt"
                    }
                    val payload = JSONObject()
                        .put("language", language)
                        .put("version", version)
                        .put("files", org.json.JSONArray().put(JSONObject().put("name", fileName).put("content", code)))
                        .put("stdin", input)
                        .put("args", org.json.JSONArray())
                        .put("compile_timeout", 15000)
                        .put("run_timeout", 8000)
                    val conn = (URL("https://api.onlinecompiler.io/api/v2/piston/execute").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 30000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Authorization", apiKey)
                    }
                    connection = conn
                    conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                    val status = conn.responseCode
                    val stream = if (status in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
                    if (status !in 200..299) {
                        val detail = try { JSONObject(body).optString("message", body) } catch (_: Exception) { body }
                        output = when (status) {
                            401, 403 -> "OnlineCompiler rejected the API key. Check API Settings and paste the REST API key from your dashboard.\n$detail"
                            429 -> "OnlineCompiler rate limit reached. Wait a little and try again.\n$detail"
                            else -> "OnlineCompiler error ($status): " + detail.take(1200)
                        }
                    } else {
                        val response = JSONObject(body)
                        val compile = response.optJSONObject("compile")
                        val run = response.optJSONObject("run")
                        output = buildString {
                            val compileText = compile?.optString("output").orEmpty()
                            val stdout = run?.optString("stdout").orEmpty()
                            val stderr = run?.optString("stderr").orEmpty()
                            val message = response.optString("message").orEmpty()
                            if (compileText.isNotBlank()) append(compileText)
                            if (stdout.isNotBlank()) append(stdout)
                            if (stderr.isNotBlank()) { if (isNotEmpty()) append("\\n"); append(stderr) }
                            if (message.isNotBlank()) { if (isNotEmpty()) append("\\n"); append(message) }
                            if (isEmpty()) append("(No output)")
                        }
                    }
                } catch (e: Exception) {
                    output = "Could not run code: " + (e.message ?: "Network or execution error")
                } finally {
                    connection?.disconnect()
                }
                val safeOutput = JSONObject.quote(output)
                runOnUiThread {
                    web.evaluateJavascript("window.onCodeRunResult && window.onCodeRunResult($safeOutput)", null)
                }
            }.start()
        }

        @JavascriptInterface fun loadProblemStatement(contestId: Int, index: String) {
            runOnUiThread { statementWeb.loadUrl("https://codeforces.com/contest/$contestId/problem/$index") }
        }
        @JavascriptInterface fun loadSubmissionSource(contestId: Int, submissionId: Int) {
            runOnUiThread {
                pendingAction = "source"
                cfWeb.loadUrl("https://codeforces.com/contest/$contestId/submission/$submissionId")
            }
        }
        @JavascriptInterface fun openProblem(url: String) { runOnUiThread { web.loadUrl(url) } }
        @JavascriptInterface fun openLogin() {
            runOnUiThread {
                cookiesFlush()
                web.loadUrl("https://codeforces.com/enter")
            }
        }
        @JavascriptInterface fun prepareSubmission(contestId: Int, index: String, code: String, language: String) {
            runOnUiThread {
                pendingCode = code
                pendingLanguage = language
                pendingProblemIndex = index
                pendingAction = "submit"
                submissionFormInjected = false
                cookiesFlush()
                cfWeb.loadUrl("https://codeforces.com/contest/$contestId/submit")
                // Never leave the UI stuck on the initial "Sending…" message if the
                // WebView is blocked by a login redirect, challenge, or failed navigation.
                cfWeb.postDelayed({
                    if (pendingAction == "submit") {
                        cfWeb.evaluateJavascript("""
                            (function(){
                              return JSON.stringify({
                                url: location.href,
                                title: document.title || '',
                                text: (document.body?.innerText || '').slice(0, 1800),
                                ready: document.readyState
                              });
                            })();
                        """.trimIndent()) { raw ->
                            if (pendingAction == "submit") {
                                val state = try { JSONObject(JSONTokener(raw).nextValue() as String) } catch (_: Exception) { JSONObject() }
                                val url = state.optString("url", "")
                                val text = state.optString("text", "").replace("\\s+".toRegex(), " ").take(500)
                                val title = state.optString("title", "Unknown page")
                                val detail = if (url.contains("/enter") || url.contains("/login") ||
                                    text.contains("login", true) && !text.contains("logout", true)) {
                                    "Codeforces login is not available in the submission session. Log in again through Connect account."
                                } else {
                                    "Codeforces did not finish the submission flow in time. Page: $title ($url). Response: $text"
                                }
                                finishSubmission(detail, false, 0)
                            }
                        }
                    }
                }, 20000)
            }
        }
        @JavascriptInterface fun goHome() {
            runOnUiThread {
                cookiesFlush()
                web.loadUrl("file:///android_asset/index.html")
            }
        }
        @JavascriptInterface fun isLoggedIn(): Boolean {
            val cookie = CookieManager.getInstance().getCookie("https://codeforces.com") ?: return false
            return cookie.split(";").any { it.trim().startsWith("JSESSIONID=") }
        }
    }

    private fun cookiesFlush() { CookieManager.getInstance().flush() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::web.isInitialized && web.url?.startsWith("https://codeforces.com") == true) {
            web.loadUrl("file:///android_asset/index.html")
        } else {
            super.onBackPressed()
        }
    }
}