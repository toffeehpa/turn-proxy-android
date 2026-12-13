package com.freeturn.app.data.vk

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Сессия аккаунта VK после входа в WebView: Relay берёт её, когда VK не пускает гостя.
 * Пароль не хранится - только куки p (login.vk.ru) и remixsid и персона входа.
 */
data class VkAccount(
    val id: String = UUID.randomUUID().toString(),
    val p: String,
    val remixsid: String,
    val ua: String,
    val secChUa: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    /** id и имя профиля VK; 0 и пусто - профиль при входе не прочитался. */
    val userId: Long = 0,
    val name: String = ""
)

/**
 * Список после входа [login]: повторный вход в тот же профиль (или с той же p)
 * обновляет запись на месте - id, а с ним выбор аккаунта, сохраняется.
 */
fun List<VkAccount>.withLogin(login: VkAccount): List<VkAccount> {
    val same = { a: VkAccount -> a.p == login.p || (login.userId != 0L && a.userId == login.userId) }
    val i = indexOfFirst(same)
    if (i < 0) return this + login
    val rest = filterNot(same).toMutableList()
    rest.add(minOf(i, rest.size), login.copy(id = this[i].id))
    return rest
}

object VkAccountJson {
    fun encodeList(list: List<VkAccount>): String = JSONArray().apply {
        list.forEach { a ->
            put(JSONObject().apply {
                put("id", a.id)
                put("p", a.p)
                put("remixsid", a.remixsid)
                put("ua", a.ua)
                put("secChUa", a.secChUa)
                put("addedAt", a.addedAt)
                put("userId", a.userId)
                put("name", a.name)
            })
        }
    }.toString()

    fun decodeList(raw: String?): List<VkAccount> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val p = o.optString("p")
                if (p.isBlank()) return@mapNotNull null
                VkAccount(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                    p = p,
                    remixsid = o.optString("remixsid"),
                    ua = o.optString("ua"),
                    secChUa = o.optString("secChUa"),
                    addedAt = o.optLong("addedAt"),
                    userId = o.optLong("userId"),
                    name = o.optString("name")
                )
            }
        }.getOrDefault(emptyList())
    }
}
