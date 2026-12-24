package com.example.tghub

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

private data class HubTab(
    val id: String,
    val title: String,
    val url: String,
    var desktopMode: Boolean = false
)

class MainActivity : AppCompatActivity() {

    private lateinit var webContainer: FrameLayout
    private lateinit var tabsBar: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var btnDesktop: Button

    private val tabs = listOf(
        HubTab("tg", "TG Web K", "https://web.telegram.org/k/", desktopMode = false),
        HubTab("max", "Max Web", "https://web.max.ru/", desktopMode = false),
        HubTab("tankie", "Tankie Tube", "https://tankie.tube/", desktopMode = true),
        HubTab("ok", "OK", "https://ok.ru/", desktopMode = false),
        HubTab("vk", "VK", "https://vk.com/", desktopMode = false)
    )

    private val webViews = mutableMapOf<String, WebView>()
    private val tabButtons = mutableMapOf<String, Button>()
    private var activeTab: HubTab? = null

    private var uploadCallback: ValueCallback<Array<Uri>>? = null
    private var allowMultipleUpload = false

    private val photoPickerSingle =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            deliverUris(uri?.let { listOf(it) }.orEmpty())
        }

    private val photoPickerMultiple =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
            deliverUris(uris)
        }

    private val legacyPickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val list = mutableListOf<Uri>()
            if (res.resultCode == RESULT_OK && res.data != null) {
                val data = res.data!!
                data.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) {
                        list.add(clip.getItemAt(i).uri)
                    }
                } ?: data.data?.let { list.add(it) }
            }
            deliverUris(list)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webContainer = findViewById(R.id.webContainer)
        tabsBar = findViewById(R.id.tabsBar)
        tvTitle = findViewById(R.id.tvTitle)
        btnDesktop = findViewById(R.id.btnDesktop)

        findViewById<Button>(R.id.btnBack).setOnClickListener {
            val wv = activeTab?.let { webViews[it.id] }
            if (wv != null && wv.canGoBack()) wv.goBack()
        }

        findViewById<Button>(R.id.btnReload).setOnClickListener {
            activeTab?.let { webViews[it.id]?.reload() }
        }

        btnDesktop.setOnClickListener {
            val tab = activeTab ?: return@setOnClickListener
            tab.desktopMode = !tab.desktopMode
            syncDesktopButton(tab.desktopMode)
            webViews[tab.id]?.let { wv ->
                applyUserAgent(wv, tab.desktopMode)
                wv.reload()
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = activeTab?.let { webViews[it.id] }
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        buildTabButtons()
        selectTab(tabs.first())
    }

    private fun deliverUris(uris: List<Uri>) {
        val cb = uploadCallback
        uploadCallback = null
        if (cb == null) return

        if (uris.isEmpty()) {
            cb.onReceiveValue(null)
            return
        }

        // Передаём исходные Uri напрямую без промежуточного копирования и перекодирования
        val validUris = uris.filter { uri ->
            try {
                contentResolver.openAssetFileDescriptor(uri, "r")?.close()
                true
            } catch (_: Exception) {
                false
            }
        }
        cb.onReceiveValue(if (validUris.isEmpty()) null else validUris.toTypedArray())
    }

    private fun buildTabButtons() {
        tabsBar.removeAllViews()
        tabs.forEach { tab ->
            val button = Button(this).apply {
                text = tab.title
                textSize = 12f
                isAllCaps = false
                setPadding(24, 0, 24, 0)
                setTextColor(0xFFB0B0C0.toInt())
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener { selectTab(tab) }
            }
            tabButtons[tab.id] = button
            tabsBar.addView(button)
        }
    }

    private fun selectTab(tab: HubTab) {
        activeTab?.let { prev ->
            webViews[prev.id]?.apply {
                onPause()
                visibility = View.GONE
            }
            tabButtons[prev.id]?.apply {
                setBackgroundColor(Color.TRANSPARENT)
                setTextColor(0xFFB0B0C0.toInt())
            }
        }

        activeTab = tab
        tvTitle.text = tab.title
        syncDesktopButton(tab.desktopMode)

        tabButtons[tab.id]?.apply {
            setBackgroundColor(0xFF252535.toInt())
            setTextColor(Color.WHITE)
        }

        val wv = webViews.getOrPut(tab.id) {
            createWebView(tab).also { created ->
                webContainer.addView(created)
                created.loadUrl(tab.url)
            }
        }
        wv.visibility = View.VISIBLE
        wv.onResume()
    }

    private fun syncDesktopButton(desktop: Boolean) {
        btnDesktop.setTextColor(if (desktop) 0xFF4FC3F7.toInt() else 0xFFA0A0B0.toInt())
        btnDesktop.text = if (desktop) "ПК ✓" else "ПК"
    }

    private fun applyUserAgent(webView: WebView, desktop: Boolean) {
        webView.settings.userAgentString = if (desktop) DESKTOP_UA else null
        webView.settings.useWideViewPort = desktop
        webView.settings.loadWithOverviewMode = desktop
    }

    private fun openDirectVideoPicker() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                if (allowMultipleUpload) {
                    photoPickerMultiple.launch(req)
                } else {
                    photoPickerSingle.launch(req)
                }
                return
            }
        } catch (_: Exception) {
            // Фолбэк на классический выбор видео из галереи
        }

        val intent = Intent(Intent.ACTION_PICK).apply {
            setDataAndType(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*")
            if (allowMultipleUpload) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }
        try {
            legacyPickerLauncher.launch(intent)
        } catch (_: Exception) {
            deliverUris(emptyList())
        }
    }

    private fun openMediaSheet() {
        val dialog = Dialog(this).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(true)
            setOnCancelListener { deliverUris(emptyList()) }
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#121217"))
            setPadding(32, 36, 32, 48)
        }

        // Слева: Фото и видео
        val leftMediaBtn = Button(this).apply {
            text = "Фото и видео"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#252535"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 16
            }
            setOnClickListener {
                dialog.dismiss()
                openDirectVideoPicker()
            }
        }

        // Справа: Галерея
        val rightGalleryBtn = Button(this).apply {
            text = "Галерея"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#252535"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 16
            }
            setOnClickListener {
                dialog.dismiss()
                val intent = Intent(Intent.ACTION_PICK).apply {
                    setDataAndType(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*")
                    if (allowMultipleUpload) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                try {
                    legacyPickerLauncher.launch(intent)
                } catch (_: Exception) {
                    openDirectVideoPicker()
                }
            }
        }

        container.addView(leftMediaBtn)
        container.addView(rightGalleryBtn)

        dialog.setContentView(container)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(tab: HubTab): WebView {
        return WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(0xFF0D0D11.toInt())

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = true
                allowContentAccess = true
            }

            applyUserAgent(this, tab.desktopMode)

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this@apply, true)

            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    uploadCallback?.onReceiveValue(null)
                    uploadCallback = filePathCallback
                    allowMultipleUpload =
                        fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE

                    return try {
                        if (tab.id == "tg" || tab.id == "max") {
                            openDirectVideoPicker()
                        } else {
                            openMediaSheet()
                        }
                        true
                    } catch (_: Exception) {
                        deliverUris(emptyList())
                        false
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        activeTab?.let { webViews[it.id]?.onPause() }
        CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        activeTab?.let { webViews[it.id]?.onResume() }
    }

    override fun onDestroy() {
        uploadCallback?.onReceiveValue(null)
        uploadCallback = null
        webViews.values.forEach { it.destroy() }
        webViews.clear()
        super.onDestroy()
    }

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
