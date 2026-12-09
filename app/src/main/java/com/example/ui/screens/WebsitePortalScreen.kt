package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import com.example.auth.AppLockCredentialStore
import com.example.auth.AppSession
import com.example.data.LocalTransactionStore
import com.example.data.MemberAppLinkStore
import com.example.data.MemberStore
import com.example.data.MemberTakaJomaStore
import com.example.data.MonthlySalesStore
import com.example.ui.components.AppFrostedGlassBackground
import com.example.ui.components.GlassCardSurface
import com.example.ui.components.GlassTopBarContainer
import com.example.ui.components.NetaiBrandLogoBadge
import com.example.ui.theme.BrandDeep
import com.example.ui.theme.BrandHeroStart
import com.example.ui.theme.GlassTextPrimary
import com.example.ui.theme.GlassTextSecondary
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.NeonPurple
import org.json.JSONArray
import org.json.JSONObject

private const val LOCAL_WEB_HOST = "appassets.local"
private const val LOCAL_WEB_BASE_URL = "https://$LOCAL_WEB_HOST/index.html"
private const val DESKTOP_WEB_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebsitePortalScreen(
    liveWebsiteUrl: String,
    memberCode: String? = null,
    activeSession: AppSession = AppSession.LoggedOut,
    onSwitchToMobileMode: () -> Unit,
    onOpenExternalBrowser: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRobolectricEnv = remember {
        Build.FINGERPRINT.contains("robolectric", ignoreCase = true)
    }

    var useLiveWebsite by remember(liveWebsiteUrl) { mutableStateOf(true) }
    var isDesktopView by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var defaultUserAgent by remember { mutableStateOf<String?>(null) }
    var lastRequestedUrl by remember { mutableStateOf("") }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(uris.toTypedArray())
        pendingFileCallback = null
    }

    val resolvedLiveUrl = remember(liveWebsiteUrl, memberCode) {
        appendMemberQuery(liveWebsiteUrl.ifBlank { MemberAppLinkStore.DEFAULT_WEBSITE_URL }, memberCode)
    }
    val resolvedLiveHost = remember(resolvedLiveUrl) {
        runCatching { resolvedLiveUrl.toUri().host?.lowercase() }.getOrNull().orEmpty()
    }
    val resolvedLocalUrl = remember(memberCode) {
        appendMemberQuery(LOCAL_WEB_BASE_URL, memberCode)
    }
    val targetUrl = if (useLiveWebsite) resolvedLiveUrl else resolvedLocalUrl

    val hydrationPayloadJson = remember(context, activeSession, memberCode) {
        buildAndroidHydrationPayloadJson(
            context = context,
            activeSession = activeSession,
            memberCode = memberCode
        )
    }

    fun buildHydrationScript(desktopMode: Boolean): String {
        val preferMobile = !desktopMode
        return """
            (function() {
              if (window.__hisabHydrateFromAndroid) {
                var payload = $hydrationPayloadJson;
                payload.preferMobileLayout = $preferMobile;
                window.__hisabHydrateFromAndroid(payload);
              }
            })();
        """.trimIndent()
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onSwitchToMobileMode()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("website_portal_screen")
    ) {
        AppFrostedGlassBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            GlassTopBarContainer {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NetaiBrandLogoBadge(
                        size = 32.dp,
                        glowColor = NeonCyan,
                        contentDescription = "Web Software Mode",
                        modifier = Modifier
                    )
                    Spacer(modifier = Modifier.width(6.dp))

                    // Dual-mode segmented switch: Mobile Mode | Web Software
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BrandDeep.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onSwitchToMobileMode)
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                                    .testTag("website_switch_mobile_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.PhoneAndroid,
                                        contentDescription = "Switch to Mobile App Mode",
                                        tint = BrandDeep,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Mobile",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = BrandDeep,
                                        maxLines = 1
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BrandHeroStart
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Language,
                                        contentDescription = "Web Software Active",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Web",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // PC / Desktop View Toggle
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = if (isDesktopView) NeonPurple.copy(alpha = 0.22f) else BrandDeep.copy(alpha = 0.08f),
                        border = BorderStroke(
                            1.dp,
                            if (isDesktopView) NeonPurple.copy(alpha = 0.65f) else BrandDeep.copy(alpha = 0.16f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(11.dp))
                            .clickable {
                                val nextDesktop = !isDesktopView
                                isDesktopView = nextDesktop
                                val wv = webViewRef
                                if (wv != null) {
                                    val baseUa = defaultUserAgent ?: wv.settings.userAgentString
                                    wv.settings.userAgentString = if (nextDesktop) DESKTOP_WEB_USER_AGENT else baseUa
                                    val host = runCatching { wv.url?.toUri()?.host?.lowercase() }.getOrNull().orEmpty()
                                    if (host == LOCAL_WEB_HOST ||
                                        host == "netaichandroroy-droid.github.io" ||
                                        (resolvedLiveHost.isNotEmpty() && host == resolvedLiveHost)
                                    ) {
                                        val mode = if (nextDesktop) "website" else "mobile"
                                        wv.evaluateJavascript(
                                            "window.__hisabSetLayoutMode && window.__hisabSetLayoutMode('$mode');",
                                            null
                                        )
                                    } else {
                                        wv.reload()
                                    }
                                }
                            }
                            .testTag("website_desktop_mode_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Computer,
                                contentDescription = "Toggle PC View",
                                tint = BrandDeep,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "PC",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BrandDeep,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = if (useLiveWebsite) {
                            NeonEmerald.copy(alpha = 0.16f)
                        } else {
                            NeonCyan.copy(alpha = 0.16f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (useLiveWebsite) NeonEmerald.copy(alpha = 0.45f) else NeonCyan.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(11.dp))
                            .clickable { useLiveWebsite = !useLiveWebsite }
                            .testTag("website_source_toggle_button")
                    ) {
                        Text(
                            text = if (useLiveWebsite) "Live" else "Built-in",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = BrandDeep,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }

                    IconButton(
                        onClick = { webViewRef?.reload() },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("website_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Reload web software",
                            tint = BrandDeep,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    IconButton(
                        onClick = { onOpenExternalBrowser(resolvedLiveUrl) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("website_external_browser_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInBrowser,
                            contentDescription = "Open in External Browser",
                            tint = BrandDeep,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    color = NeonCyan,
                    trackColor = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }

            if (isRobolectricEnv) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    GlassCardSurface(
                        accentColor = NeonCyan,
                        secondaryGlow = NeonBlue,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Website & Web Software Mode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = GlassTextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = targetUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = GlassTextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onSwitchToMobileMode) {
                            Text("Back to Mobile Mode")
                        }
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#050B18"))
                            defaultUserAgent = settings.userAgentString
                            settings.apply {
                                javaScriptEnabled = true
                                javaScriptCanOpenWindowsAutomatically = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                loadsImagesAutomatically = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                                allowFileAccess = false
                                allowContentAccess = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            }
                            setDownloadListener { downloadUrl, _, _, _, _ ->
                                val cleanUrl = downloadUrl?.trim().orEmpty()
                                if (cleanUrl.startsWith("https://", ignoreCase = true) ||
                                    cleanUrl.startsWith("http://", ignoreCase = true)
                                ) {
                                    MemberAppLinkStore.openUrlSafely(ctx, cleanUrl)
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }

                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: FileChooserParams?
                                ): Boolean {
                                    pendingFileCallback?.onReceiveValue(null)
                                    pendingFileCallback = filePathCallback
                                    val acceptTypes = fileChooserParams?.acceptTypes
                                        ?.map { it.trim() }
                                        ?.filter { it.isNotEmpty() }
                                        ?.toTypedArray()
                                        ?.takeIf { it.isNotEmpty() }
                                        ?: arrayOf("*/*")
                                    return runCatching {
                                        fileChooserLauncher.launch(acceptTypes)
                                        true
                                    }.getOrElse {
                                        pendingFileCallback?.onReceiveValue(null)
                                        pendingFileCallback = null
                                        false
                                    }
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUri = request?.url ?: return null
                                    if (!reqUri.host.equals(LOCAL_WEB_HOST, ignoreCase = true)) {
                                        return null
                                    }
                                    val rawPath = reqUri.path.orEmpty().trimStart('/').ifBlank { "index.html" }
                                    if (rawPath.contains("..")) return null
                                    val assetPath = "web/$rawPath"
                                    return runCatching {
                                        val stream = ctx.assets.open(assetPath)
                                        WebResourceResponse(
                                            guessMimeType(rawPath),
                                            "UTF-8",
                                            stream
                                        )
                                    }.getOrNull()
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val uri = request?.url ?: return false
                                    val urlStr = uri.toString()
                                    if (uri.scheme.equals("hisabkhata", ignoreCase = true)) {
                                        onSwitchToMobileMode()
                                        return true
                                    }
                                    val host = uri.host?.lowercase().orEmpty()
                                    val matchesCustomLiveHost = resolvedLiveHost.isNotEmpty() &&
                                        (host == resolvedLiveHost || host.endsWith(".$resolvedLiveHost"))
                                    val allowedInWebView = host == LOCAL_WEB_HOST ||
                                        matchesCustomLiveHost ||
                                        host == "netaichandroroy-droid.github.io" ||
                                        host.endsWith(".firebaseapp.com") ||
                                        host.endsWith(".web.app") ||
                                        host == "accounts.google.com"
                                    if (allowedInWebView) {
                                        return false
                                    }
                                    MemberAppLinkStore.openUrlSafely(ctx, urlStr)
                                    return true
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true &&
                                        request.url?.host != LOCAL_WEB_HOST &&
                                        useLiveWebsite
                                    ) {
                                        view?.post { useLiveWebsite = false }
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?
                                ) {
                                    val status = errorResponse?.statusCode ?: 0
                                    if (request?.isForMainFrame == true &&
                                        status >= 400 &&
                                        request.url?.host != LOCAL_WEB_HOST &&
                                        useLiveWebsite
                                    ) {
                                        view?.post { useLiveWebsite = false }
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loadProgress = 100
                                    val host = runCatching { url?.toUri()?.host?.lowercase() }.getOrNull().orEmpty()
                                    if (host.isNotEmpty() && host != LOCAL_WEB_HOST && useLiveWebsite) {
                                        val checkNotFoundJs = """
                                            (function(){
                                              var txt = ((document.body && document.body.innerText) || '') + ' ' + (document.title || '');
                                              return txt.indexOf('Error: Page not found') !== -1 ||
                                                txt.indexOf('The requested URL was not found on this server') !== -1 ||
                                                txt.indexOf("There isn't a GitHub Pages site here") !== -1;
                                            })();
                                        """.trimIndent()
                                        view?.evaluateJavascript(checkNotFoundJs) { res ->
                                            if (res == "true") {
                                                view.post { useLiveWebsite = false }
                                            }
                                        }
                                    }
                                    if (host == LOCAL_WEB_HOST ||
                                        host == "netaichandroroy-droid.github.io" ||
                                        (resolvedLiveHost.isNotEmpty() && host == resolvedLiveHost)
                                    ) {
                                        view?.evaluateJavascript(buildHydrationScript(isDesktopView), null)
                                    }
                                }
                            }
                            webViewRef = this
                            lastRequestedUrl = targetUrl
                            loadUrl(targetUrl)
                        }
                    },
                    update = { wv ->
                        webViewRef = wv
                        if (lastRequestedUrl != targetUrl || wv.url.isNullOrBlank()) {
                            lastRequestedUrl = targetUrl
                            wv.loadUrl(targetUrl)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                )
            }
        }
    }
}

private fun appendMemberQuery(baseUrl: String, memberCode: String?): String {
    val cleanCode = memberCode?.trim().orEmpty()
    if (cleanCode.isEmpty()) return baseUrl
    return runCatching {
        baseUrl.toUri()
            .buildUpon()
            .appendQueryParameter("member", cleanCode)
            .build()
            .toString()
    }.getOrDefault(baseUrl)
}

private fun guessMimeType(path: String): String {
    return when {
        path.endsWith(".html", ignoreCase = true) -> "text/html"
        path.endsWith(".css", ignoreCase = true) -> "text/css"
        path.endsWith(".js", ignoreCase = true) -> "application/javascript"
        path.endsWith(".webmanifest", ignoreCase = true) -> "application/manifest+json"
        path.endsWith(".json", ignoreCase = true) -> "application/json"
        path.endsWith(".png", ignoreCase = true) -> "image/png"
        path.endsWith(".svg", ignoreCase = true) -> "image/svg+xml"
        else -> "application/octet-stream"
    }
}

internal fun buildAndroidHydrationPayloadJson(
    context: android.content.Context,
    activeSession: AppSession,
    memberCode: String? = null
): String {
    val credentialStore = AppLockCredentialStore(context)
    val txList = LocalTransactionStore(context).loadAll()
    val members = MemberStore(context).loadAll()
    val deposits = MemberTakaJomaStore(context).loadAll()
    val sales = MonthlySalesStore(context).loadAll()

    val root = JSONObject()
    root.put("preferMobileLayout", true)

    val txArr = JSONArray()
    txList.forEach { tx ->
        txArr.put(
            JSONObject().apply {
                put("id", tx.id)
                put("userId", tx.userId)
                put("type", tx.type)
                put("amount", tx.amount)
                put("category", tx.category)
                put("note", tx.note)
                put("date", tx.date)
                put("account", tx.account)
            }
        )
    }
    root.put("transactions", txArr)

    val membersArr = JSONArray()
    members.forEach { m ->
        membersArr.put(
            JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                put("designation", m.designation)
                put("phone", m.phone)
                put("depot", m.depot)
                put("code", m.code)
                put("area", m.area)
                put("isActive", m.isActive)
                put("passwordHash", m.passwordHash)
                put("salesAmount", m.salesAmount)
                put("memberCategory", m.resolvedCategory)
            }
        )
    }
    root.put("members", membersArr)

    val depositsArr = JSONArray()
    deposits.forEach { d ->
        depositsArr.put(
            JSONObject().apply {
                put("id", d.id)
                put("memberId", d.memberId)
                put("name", d.name)
                put("code", d.code)
                put("depot", d.depot)
                put("designation", d.designation)
                put("area", d.area)
                put("bankName", d.bankName)
                put("amount", d.amount)
                put("date", d.date)
                put("note", d.note)
                put("approvalStatus", d.approvalStatus)
                put("createdAtMs", d.createdAtMs)
                put("reviewedAtMs", d.reviewedAtMs)
            }
        )
    }
    root.put("memberTakaJoma", depositsArr)

    val salesArr = JSONArray()
    sales.forEach { s ->
        salesArr.put(
            JSONObject().apply {
                put("id", s.id)
                put("yearMonth", s.yearMonth)
                put("code", s.code)
                put("name", s.name)
                put("tpSales", s.tpSales)
                put("tpPlusVat", s.tpPlusVat)
            }
        )
    }
    root.put("monthlySales", salesArr)

    root.put(
        "adminAuth",
        JSONObject().apply {
            put("loginId", credentialStore.getLoginId())
            put("passwordHash", credentialStore.getPasswordHash())
            put("defaultPassword", credentialStore.isUsingDefaultPassword())
        }
    )

    when (activeSession) {
        AppSession.Admin -> {
            root.put(
                "session",
                JSONObject().apply {
                    put("role", "admin")
                    put("loginId", credentialStore.getLoginId())
                }
            )
        }

        is AppSession.MemberUser -> {
            val activeMember = members.firstOrNull { it.id == activeSession.memberId }
            if (activeMember != null) {
                root.put(
                    "session",
                    JSONObject().apply {
                        put("role", "member")
                        put("memberId", activeMember.id)
                        put("memberCode", activeMember.code.ifBlank { memberCode.orEmpty() })
                        put("name", activeMember.name)
                    }
                )
            }
        }

        AppSession.LoggedOut -> Unit
    }

    return root.toString()
}
