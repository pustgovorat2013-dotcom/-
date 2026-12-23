package com.example.tghub

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.webkit.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

data class PlatformTab(
    val id: String,
    val title: String,
    val url: String,
    var isDesktop: Boolean = false
)

class MainActivity : AppCompatActivity() {

    private lateinit var webContainer: FrameLayout
    private lateinit var tabsBar: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var btnDesktop: Button

    private val tabs = listOf(
        PlatformTab("tg", "TG Web K", "https://web.telegram.org/k/", isDesktop = false),
        PlatformTab("rutube", "Rutube", "https://studio.rutube.ru/", isDesktop = true),
        PlatformTab("vk", "VK Видео", "https://vk.com/video", isDesktop = false),
        PlatformTab("ok", "ОК", "https://ok.ru/video", isDesktop = false),
        PlatformTab("sibnet", "Sibnet", "https://video.sibnet.ru/upload/", isDesktop = true)
    )

    private val webViews = mutableMapOf<String, WebView>()
    private val tabButtons = mutableMapOf<String, Button>()
    private var currentTab: PlatformTab? = null

    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = fileUploadCallback
            fileUploadCallback = null
            if (callback == null) return@registerForActivityResult

            if (result.resultCode == RESULT_OK && result.data != null) {
                val data = result.data!!
                val uris = mutableListOf<Uri>()
                data.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) {
                        uris.add(clip.getItemAt(i).uri)
                    }
                } ?: data.data?.let { uris.add(it) }
                callback.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
            } else {
                callback.onReceiveValue(null)
            }
        }

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webContainer = findViewById(R.id.webContainer)
        tabsBar = findViewById(R.id.tabsBar)
        tvTitle = findViewById(R.id.tvTitle)
        btnDesktop = findViewById(R.id.btnDesktop)

        findViewById<Button>(R.id.btnBack).setOnClickListener {
            val wv = currentTab?.let { webViews[it.id] }
            if (wv != null && wv.canGoBack()) wv.goBack()
        }

        findViewById<Button>(R.id.btnReload).setOnClickListener {
            currentTab?.let { webViews[it.id]?.reload() }
        }

        btnDesktop.setOnClickListener {
            val tab = currentTab ?: return@setOnClickListener
            tab.isDesktop = !tab.isDesktop
            updateDesktopButtonUI(tab.isDesktop)
            webViews[tab.id]?.let { wv ->
                applyUserAgent(wv, tab.isDesktop)
                wv.reload()
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = currentTab?.let { webViews[it.id] }
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        setupTabsUI()
        switchToTab(tabs.first())
    }

    private fun setupTabsUI() {
        tabs.forEach { tab ->
            val btn = Button(this).apply {
                text = tab.title
                textSize = 12f
                isAllCaps = false
                setPadding(24, 0, 24, 0)
                setTextColor(0xFFB0B0C0.toInt())
                setBackgroundColor(0x00000000)
                setOnClickListener { switchToTab(tab) }
            }
            tabButtons[tab.id] = btn
            tabsBar.addView(btn)
        }
    }

    private fun switchToTab(tab: PlatformTab) {
        currentTab?.let { prev ->
            webViews[prev.id]?.apply {
                onPause()
                visibility = View.GONE
            }
            tabButtons[prev.id]?.apply {
                setBackgroundColor(0x00000000)
                setTextColor(0xFFB0B0C0.toInt())
            }
        }

        currentTab = tab
        tvTitle.text = tab.title
        updateDesktopButtonUI(tab.isDesktop)

        tabButtons[tab.id]?.apply {
            setBackgroundColor(0xFF252535.toInt())
            setTextColor(0xFFFFFFFF.toInt())
        }

        val webView = webViews.getOrPut(tab.id) {
            createWebView(tab).also { wv ->
                webContainer.addView(wv)
                wv.loadUrl(tab.url)
            }
        }

        webView.visibility = View.VISIBLE
        webView.onResume()
    }

    private fun updateDesktopButtonUI(isDesktop: Boolean) {
        btnDesktop.setTextColor(if (isDesktop) 0xFF4FC3F7.toInt() else 0xFFA0A0B0.toInt())
        btnDesktop.text = if (isDesktop) "ПК ✓" else "ПК"
    }

    private fun applyUserAgent(webView: WebView, isDesktop: Boolean) {
        webView.settings.userAgentString = if (isDesktop) DESKTOP_UA else null
        webView.settings.useWideViewPort = isDesktop
        webView.settings.loadWithOverviewMode = isDesktop
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(tab: PlatformTab): WebView {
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

            applyUserAgent(this, tab.isDesktop)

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
                    fileUploadCallback?.onReceiveValue(null)
                    fileUploadCallback = filePathCallback

                    val acceptTypes = fileChooserParams?.acceptTypes
                        ?.filter { it.isNotBlank() }
                        ?.toTypedArray()

                    val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = when {
                            acceptTypes.isNullOrEmpty() -> "*/*"
                            acceptTypes.size == 1 -> acceptTypes[0]
                            else -> "*/*"
                        }
                        if (!acceptTypes.isNullOrEmpty()) {
                            putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes)
                        }
                        if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                    }

                    val videoPickIntent = Intent(Intent.ACTION_PICK).apply {
                        setDataAndType(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*")
                    }

                    val chooser = Intent.createChooser(contentIntent, "Выберите видео или файл").apply {
                        putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(videoPickIntent))
                    }

                    return try {
                        fileChooserLauncher.launch(chooser)
                        true
                    } catch (_: Exception) {
                        fileUploadCallback?.onReceiveValue(null)
                        fileUploadCallback = null
                        false
                    }
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        currentTab?.let { webViews[it.id]?.onPause() }
        CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        currentTab?.let { webViews[it.id]?.onResume() }
    }

    override fun onDestroy() {
        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null
        webViews.values.forEach { it.destroy() }
        webViews.clear()
        super.onDestroy()
    }
}
