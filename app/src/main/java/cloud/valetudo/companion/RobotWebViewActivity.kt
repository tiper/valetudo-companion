package cloud.valetudo.companion

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.View
import android.webkit.HttpAuthHandler
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible

/**
 * Shows the Valetudo web interface inside this app.
 *
 * A WebView's network requests belong to the app that hosts it, so per-app VPN tools
 * (WireGuard's per-app mode, TrackerControl, ...) route them like the rest of this app.
 * A Custom Tab would instead run inside the browser and bypass that routing.
 */
class RobotWebViewActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var errorView: View
    private lateinit var robotUri: Uri
    private val pendingAuth = mutableListOf<HttpAuthHandler>()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_robot_webview)

        val url = intent.getStringExtra(EXTRA_URL) ?: run { finish(); return }
        robotUri = url.toUri()

        webView = findViewById(R.id.webview)
        errorView = findViewById(R.id.error_view)
        val progress = findViewById<ProgressBar>(R.id.progress)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.isVisible = newProgress < 100
            }
        }
        webView.webViewClient = RobotClient()

        findViewById<Button>(R.id.retry_button).setOnClickListener { webView.reload() }
        findViewById<Button>(R.id.close_button).setOnClickListener { finish() }

        onBackPressedDispatcher.addCallback(this) {
            if (webView.canGoBack()) webView.goBack() else finish()
        }

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(url)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    private fun showError(message: String?) {
        errorView.isVisible = message != null
        webView.isVisible = message == null
        message?.let { findViewById<TextView>(R.id.error_text).text = it }
    }

    private inner class RobotClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val target = request.url
            // Stay inside the app for the robot itself; hand any other link (docs, GitHub) to the system.
            if (target.host == robotUri.host && target.port == robotUri.port) return false
            openExternally(target)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) = showError(null)

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) showError(getString(R.string.webview_error, robotUri, error.description))
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            showError(getString(R.string.webview_error, robotUri, getString(R.string.webview_ssl_error)))
        }

        override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) {
            // Several requests can ask at once; answer them all from one dialog.
            pendingAuth += handler
            if (pendingAuth.size == 1) askForLogin(host)
        }
    }

    /** Valetudo's optional basic auth. The WebView keeps the login for this session. */
    private fun askForLogin(host: String) {
        val form = layoutInflater.inflate(R.layout.dialog_login, null)
        fun answer(action: (HttpAuthHandler) -> Unit) {
            pendingAuth.forEach(action)
            pendingAuth.clear()
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.login_title, host))
            .setView(form)
            .setPositiveButton(R.string.dialog_action_ok) { _, _ ->
                val user = form.findViewById<EditText>(R.id.username).text.toString()
                val password = form.findViewById<EditText>(R.id.password).text.toString()
                answer { it.proceed(user, password) }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> answer { it.cancel() } }
            .setOnCancelListener { answer { it.cancel() } }
            .show()
    }

    companion object {
        private const val EXTRA_URL = "url"

        fun open(context: Context, url: String) {
            context.startActivity(Intent(context, RobotWebViewActivity::class.java).putExtra(EXTRA_URL, url))
        }
    }
}

/** Opens [uri] in whatever app handles it, usually the browser. */
fun Context.openExternally(uri: Uri) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "No http:// intent handler installed.", Toast.LENGTH_LONG).show()
    }
}
