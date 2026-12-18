package io.github.hazymorning.ginko.render

import android.net.Uri
import android.os.SystemClock
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import io.github.hazymorning.ginko.ha.HaImage
import io.github.hazymorning.ginko.ha.HaImages
import io.github.hazymorning.ginko.template.TemplatePermissions
import java.io.ByteArrayInputStream

/** [intercept] runs on a WebView background thread. */
internal class PageRequests(
    private val appIcons: AppIcons,
    assets: WebViewAssetLoader.AssetsPathHandler,
    private val homeAssistantImages: HaImages,
    private val page: () -> Page,
    private val onBlocked: (permission: String) -> Unit,
) {
    /** [deadline] is the [SystemClock.uptimeMillis] by which the page must be ready. */
    class Page(
        val document: String,
        val permissions: RenderPermissions,
        val appIconTargets: Set<String>,
        val deadline: Long,
    )

    private val loader =
        WebViewAssetLoader
            .Builder()
            .addPathHandler(DOCUMENT_PREFIX) {
                val current = page()
                documentResponse(current.document, current.permissions)
            }.addPathHandler(ASSETS_PREFIX, assets)
            .build()

    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (url.host != WebViewAssetLoader.DEFAULT_DOMAIN) {
            val host = TemplatePermissions.hostOf(url)
            if (host != null && host in page().permissions.internetHosts) return null
            host?.let { onBlocked(TemplatePermissions.internet(it)) }
            return status(FORBIDDEN, "Forbidden")
        }
        val path = url.encodedPath.orEmpty()
        if (path.startsWith(HOME_ASSISTANT_PREFIX)) {
            val current = page()
            if (!current.permissions.homeAssistant) {
                onBlocked(TemplatePermissions.HOME_ASSISTANT)
                return status(FORBIDDEN, "Forbidden")
            }
            if (request.method != "GET") return status(METHOD_NOT_ALLOWED, "Method Not Allowed")
            val query = url.encodedQuery?.let { "?$it" }.orEmpty()
            val timeoutMillis = current.deadline - SystemClock.uptimeMillis() - SHOW_IMAGE_MILLIS
            val image = homeAssistantImages.fetch(path.removePrefix(HOME_ASSISTANT_PREFIX) + query, timeoutMillis)
            return when (image) {
                is HaImage.Image -> response(image.mimeType, image.bytes)
                is HaImage.Unavailable -> status(image.code, image.reason)
            }
        }
        // Asset loader path handlers don't get the query string.
        if (path.startsWith(APP_ICON_PREFIX)) return appIcon(url)
        // WebView requests a favicon itself; a 404 would show as a page error.
        if (path == FAVICON_PATH) return status(NO_CONTENT, "No Content")
        return loader.shouldInterceptRequest(url) ?: notFound()
    }

    private fun appIcon(url: Uri): WebResourceResponse {
        val target = url.path.orEmpty().removePrefix(APP_ICON_PREFIX)
        val tint =
            url.getQueryParameter(TINT_PARAMETER)?.let { value ->
                IconTint.parse(value) ?: return status(BAD_REQUEST, "Bad Request")
            }
        if (target !in page().appIconTargets) return notFound()
        return appIcons.png(target, tint)?.let { response("image/png", it) } ?: notFound()
    }

    companion object {
        const val ORIGIN = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}"
        const val DOCUMENT_URL = "$ORIGIN/widget/index.html"
        private const val DOCUMENT_PREFIX = "/widget/"
        private const val APP_ICON_PREFIX = "/app-icon/"
        private const val TINT_PARAMETER = "tint"
        private const val ASSETS_PREFIX = "/assets/"

        private const val HOME_ASSISTANT_PREFIX = "/ha/"
        private const val FAVICON_PATH = "/favicon.ico"
        private const val NO_CONTENT = 204
        private const val BAD_REQUEST = 400
        private const val FORBIDDEN = 403
        private const val METHOD_NOT_ALLOWED = 405

        /** What a page needs after its last image to decode it and report ready. */
        private const val SHOW_IMAGE_MILLIS = 1_000L

        /** Covers fetch, WebSocket and beacons, which interception can't see. */
        fun contentSecurityPolicy(permissions: RenderPermissions): String {
            val hosts = permissions.internetHosts.joinToString("") { " https://$it" }
            val sockets = permissions.internetHosts.joinToString("") { " wss://$it" }
            return listOf(
                "default-src 'none'",
                "script-src 'self' 'unsafe-inline' 'unsafe-eval'$hosts",
                "style-src 'self' 'unsafe-inline'$hosts",
                "img-src 'self' data: blob:$hosts",
                "font-src 'self' data:$hosts",
                "media-src 'self' data: blob:$hosts",
                "connect-src 'self'$hosts$sockets",
                "form-action 'none'",
                "base-uri 'none'",
                // Inserted HTML must pass page-guard.js's default policy.
                "require-trusted-types-for 'script'",
                "trusted-types default",
            ).joinToString("; ")
        }

        private fun documentResponse(document: String, permissions: RenderPermissions) = WebResourceResponse(
            "text/html",
            "utf-8",
            200,
            "OK",
            mapOf(
                "Cache-Control" to "no-store",
                "Content-Security-Policy" to contentSecurityPolicy(permissions),
                "X-DNS-Prefetch-Control" to "off",
                "Referrer-Policy" to "no-referrer",
            ),
            ByteArrayInputStream(document.toByteArray()),
        )

        fun response(mimeType: String, body: ByteArray) = WebResourceResponse(
            mimeType,
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(body),
        )

        fun notFound() = status(404, "Not Found")

        fun status(code: Int, reason: String) =
            WebResourceResponse("text/plain", "utf-8", code, reason, emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
}
