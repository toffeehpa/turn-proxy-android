@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.freeturn.app.ui.screens.vk

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.freeturn.app.R
import com.freeturn.app.data.vk.VkAccount
import com.freeturn.app.data.vk.VkAvatars
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

private const val LOGIN_URL = "https://m.vk.ru/login"

/**
 * Профиль читается в той же WebView, пока сессия жива: те же куки и персона,
 * что у входа, и те же запросы, что делает веб-версия VK. Итог - в window.__ftProfile.
 */
private const val PROFILE_JS = """(function(){
  var form = function(o){ return Object.keys(o).map(function(k){ return k + '=' + encodeURIComponent(o[k]); }).join('&'); };
  var post = function(url, body, cred){ return fetch(url, {method: 'POST', credentials: cred ? 'include' : 'omit',
    headers: {'Content-Type': 'application/x-www-form-urlencoded'}, body: form(body)}).then(function(r){ return r.json(); }); };
  post('https://login.vk.ru/?act=web_token', {version: 1, app_id: 6287487}, true)
    .then(function(t){
      var token = t && t.data && t.data.access_token;
      if (!token) throw 0;
      return post('https://api.vk.ru/method/users.get?v=5.282&client_id=6287487', {fields: 'photo_100', access_token: token}, false);
    })
    .then(function(u){
      var p = (u && u.response || [])[0] || {};
      window.__ftProfile = JSON.stringify({id: p.id || 0, name: ((p.first_name || '') + ' ' + (p.last_name || '')).trim(), photo: p.photo_100 || ''});
    })
    .catch(function(){ window.__ftProfile = '{}'; });
})();"""

private suspend fun WebView.eval(script: String): String = suspendCancellableCoroutine { cont ->
    evaluateJavascript(script) { cont.resume(it.orEmpty()) }
}

/** Значение evaluateJavascript - JSON; строку разворачиваем, null и undefined дают пусто. */
private fun jsString(raw: String): String = runCatching { JSONArray("[$raw]").optString(0) }
    .getOrDefault("").takeUnless { it == "null" }.orEmpty()

/** Значение куки [name] для [url]; DELETED - так VK гасит куку, это не сессия. */
private fun cookie(url: String, name: String): String =
    CookieManager.getInstance().getCookie(url).orEmpty()
        .split(';')
        .map { it.trim() }
        .firstOrNull { it.startsWith("$name=") }
        ?.removePrefix("$name=")
        ?.takeIf { it.isNotBlank() && it != "DELETED" }
        .orEmpty()

/** sec-ch-ua из navigator.userAgentData.brands - ровно то, что видел VK при входе. */
private fun secChUa(brandsJson: String): String = runCatching {
    val arr = JSONArray(JSONArray("[$brandsJson]").getString(0))
    (0 until arr.length()).joinToString(", ") { i ->
        val b = arr.getJSONObject(i)
        "\"${b.getString("brand")}\";v=\"${b.getString("version")}\""
    }
}.getOrDefault("")

/**
 * Вход в аккаунт VK на его же странице: пароль, код и капчу человек вводит сам, мы
 * забираем только куки сессии. Сессия этой WebView после входа стирается - следующий
 * аккаунт начинается с чистого листа.
 */
@Composable
fun VkLoginDialog(
    onLoggedIn: (VkAccount) -> Unit,
    onDismiss: () -> Unit
) {
    val done by rememberUpdatedState(onLoggedIn)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.vk_login_title), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.vk_login_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) {
                            Text(stringResource(R.string.captcha_close))
                        }
                    }
                )
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                VkLoginWebView(onLoggedIn = { done(it) })
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun VkLoginWebView(onLoggedIn: (VkAccount) -> Unit) {
    val scope = rememberCoroutineScope()
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            CookieManager.getInstance().removeAllCookies(null)
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // Как у капчи: метка wv выдаёт встроенный браузер.
                settings.userAgentString = settings.userAgentString.replace("; wv)", ")")
                var captured = false
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        val p = cookie("https://login.vk.ru", "p")
                        val remixsid = cookie("https://vk.ru", "remixsid")
                        if (captured || p.isEmpty() || remixsid.isEmpty()) return
                        captured = true
                        val ua = view.settings.userAgentString
                        scope.launch {
                            val brands = view.eval("JSON.stringify(navigator.userAgentData ? navigator.userAgentData.brands : [])")
                            view.eval(PROFILE_JS)
                            // Профиль - украшение: не ответил за ~10 с - аккаунт сохраняется без него.
                            var profile = JSONObject()
                            for (i in 0 until 30) {
                                delay(300)
                                val raw = jsString(view.eval("window.__ftProfile"))
                                if (raw.isNotEmpty()) {
                                    profile = runCatching { JSONObject(raw) }.getOrDefault(profile)
                                    break
                                }
                            }
                            CookieManager.getInstance().removeAllCookies(null)
                            val userId = profile.optLong("id")
                            val photo = profile.optString("photo")
                            if (userId != 0L && photo.startsWith("https://")) VkAvatars.save(context.applicationContext, userId, photo, ua)
                            onLoggedIn(VkAccount(
                                p = p, remixsid = remixsid, ua = ua, secChUa = secChUa(brands),
                                userId = userId, name = profile.optString("name")
                            ))
                        }
                    }
                }
                loadUrl(LOGIN_URL)
            }
        },
        onRelease = { it.destroy() }
    )
}
