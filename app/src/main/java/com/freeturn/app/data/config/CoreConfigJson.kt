package com.freeturn.app.data.config

import com.freeturn.app.data.DnsList
import com.freeturn.app.data.server.ServerOpts
import com.freeturn.app.data.vk.VkAccount
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Зеркало `config.ClientJSON` из ядра. Декодер в Go строгий
 * (`DisallowUnknownFields`) и молча не теряет опечатки, поэтому имена полей
 * менять только вместе с Go-схемой.
 */
@Serializable
data class CoreConfigJson(
    val peer: String,
    val clientId: String,
    val subUrl: String,
    val provider: String,
    val routes: Boolean,
    val turn: Turn,
    val proxy: Proxy,
    @SerialName("vk") val relay: Relay,
    val obf: Obf,
    val dns: Dns,
    val log: Log,
    /** Только для `proxy.mode = tcp`: в udp ядро отвергает любое отличие от своего дефолта. */
    val kcp: Kcp? = null,
    val tunnel: Tunnel,
    /** Только для `provider = sfu`: темп видеотрека, null - дефолты ядра. */
    val sfu: Sfu? = null,
) {
    @Serializable
    data class Sfu(val fps: Int, val batch: Int)

    @Serializable
    data class Turn(
        val n: Int,
        val transport: String,
        val host: String,
        val port: String,
        val staggerMs: Int? = null
    )

    @Serializable
    data class Proxy(val mode: String, val listen: String, val bond: Boolean? = null)

    @Serializable
    data class Kcp(
        val noDelay: Int,
        val interval: Int,
        val resend: Int,
        val nc: Int,
        val sndWnd: Int,
        val rcvWnd: Int,
        val mtu: Int,
        val ackNoDelay: Boolean,
    )

    @Serializable
    data class Relay(
        val links: List<String>,
        val streamsPerCred: Int,
        val manualCaptcha: Boolean,
        val platform: String,
        /** Сессии аккаунтов VK для Relay; пустой список не шлём - старые AAR его не знают. */
        val accounts: List<Account>? = null,
        /** Выбран аккаунт: ядро входит им сразу, без гостя. */
        val accountsOnly: Boolean? = null,
    )

    @Serializable
    data class Account(val p: String, val remixsid: String, val ua: String, val secChUa: String)

    @Serializable
    data class Obf(val profile: String, val key: String, val timingMs: Int)

    @Serializable
    data class Dns(val mode: String, val servers: List<String>)

    @Serializable
    data class Log(val debug: Boolean)

    @Serializable
    data class Tunnel(val mode: String, val config: String, val mtu: Int)

    companion object {
        // null в kcp/bond опускается ради дефолтов ядра и совместимости со старыми AAR.
        private val json = Json { encodeDefaults = true; explicitNulls = false }

        const val TRANSPORT_TCP = "tcp"
        const val TRANSPORT_UDP = "udp"
        const val PROXY_MODE_TCP = "tcp"
        const val PROXY_MODE_UDP = "udp"
        const val TUNNEL_MODE_NONE = "none"
        const val TUNNEL_MODE_AWG = "awg"
        const val PLATFORM_MOBILE = "mobile"

        // Зеркало amnezia-ключей парсера ядра (internal/tunnel/wgconf). Только для
        // подписи в UI: ядру всегда уходит awg, так что расхождение не рвёт связь.
        private val AMNEZIA_CONFIG_KEYS = setOf(
            "jc", "jmin", "jmax", "s1", "s2", "s3", "s4",
            "h1", "h2", "h3", "h4", "headerprotectionkey",
            "i1", "i2", "i3", "i4", "i5",
            "contentpaddingaddition", "rekeyaftertime", "rekeytimeout",
            "rejectaftertime", "keepalivetimeout", "maxhandshakeattempts",
            "randomtrailers", "disablecookies"
        )

        fun isAmneziaConfig(conf: String): Boolean =
            conf.lineSequence().any { rawLine ->
                val line = rawLine.substringBefore('#').substringBefore(';').trim()
                val key = line.substringBefore('=').trim().lowercase()
                key in AMNEZIA_CONFIG_KEYS
            }

        fun encode(cfg: CoreConfigJson): String = json.encodeToString(cfg)
    }
}

/**
 * Конфиг ядра для `Mobile.start`/`startTunnel`.
 *
 * [carrierDns] - DNS физической сети; уходит в `dns.servers` только когда
 * ручного списка нет и включён свитч "DNS оператора".
 */
fun ClientConfig.toCoreJson(
    srv: ServerOpts,
    carrierDns: String? = null,
    ownClientId: String = "",
    sfu: CoreConfigJson.Sfu? = null,
    allocStaggerMs: Int? = null,
    vkAccounts: List<VkAccount> = emptyList(),
    vkAccountId: String = "",
): String {
    val dnsServers = coreDnsServers { carrierDns }
    // Выбранный аккаунт идёт один; при госте все аккаунты - запасные.
    val chosen = vkAccounts.firstOrNull { it.id == vkAccountId }
    val accounts = (chosen?.let(::listOf) ?: vkAccounts).takeIf { provider == Provider.RELAY && it.isNotEmpty() }

    val obfOn = srv.obfEnabled
    // Ядро поднимает встроенный туннель только поверх udp; UI тоже гасит выбор tcp.
    val tcpMode = srv.tcpMode && !wireGuardActive

    return CoreConfigJson.encode(
        CoreConfigJson(
            peer = serverAddress,
            clientId = clientId.ifBlank { ownClientId },
            // Подписок в приложении нет: узел всегда задан руками или ссылкой.
            subUrl = "",
            // Relay - всегда гость Teams: callLink - звонок моста или ссылка, пусто - свой звонок.
            provider = if (provider == Provider.RELAY) Provider.TEAMS else provider,
            // Маршрутами на Android рулит VpnService.
            routes = false,
            turn = CoreConfigJson.Turn(
                // Поле обязательное, а CLI без -n брал свой дефолт.
                n = if (provider == Provider.DIRECT || provider == Provider.SFU) ClientConfig.DIRECT_THREADS
                else threads.takeIf { it > 0 } ?: ClientConfig.DEFAULT_THREADS,
                transport = if (useUdp) CoreConfigJson.TRANSPORT_UDP else CoreConfigJson.TRANSPORT_TCP,
                host = if (magicSwitch) magicTurn.trim() else "",
                port = "",
                staggerMs = allocStaggerMs,
            ),
            proxy = CoreConfigJson.Proxy(
                mode = if (tcpMode) CoreConfigJson.PROXY_MODE_TCP else CoreConfigJson.PROXY_MODE_UDP,
                // В туннельном режиме порт не биндится (ядро берёт in-memory pipe),
                // но валидацию проходит и нужен прокси-режиму.
                listen = localPort,
                // Выключенный bond не отправляем: старые AAR отвергают незнакомые поля.
                bond = if (tcpMode && bond) true else null,
            ),
            relay = CoreConfigJson.Relay(
                links = listOfNotNull(callLink.takeIf { it.isNotBlank() }),
                streamsPerCred = streamsPerCred.takeIf { it > 0 }
                    ?: ClientConfig.DEFAULT_STREAMS_PER_CRED,
                manualCaptcha = manualCaptcha,
                platform = CoreConfigJson.PLATFORM_MOBILE,
                accounts = accounts?.map { CoreConfigJson.Account(it.p, it.remixsid, it.ua, it.secChUa) },
                accountsOnly = true.takeIf { chosen != null && accounts != null },
            ),
            obf = CoreConfigJson.Obf(
                profile = if (obfOn) srv.obfProfile else ObfProfile.NONE,
                key = if (obfOn) srv.obfKey else "",
                // Без профиля ядро отвергает ненулевой пейсинг.
                timingMs = if (obfOn) srv.obfTimingMs else 0,
            ),
            dns = CoreConfigJson.Dns(mode = dnsMode, servers = dnsServers),
            log = CoreConfigJson.Log(debug = debugMode),
            kcp = if (tcpMode) srv.kcp.toCoreJson() else null,
            sfu = if (provider == Provider.SFU) sfu else null,
            tunnel = CoreConfigJson.Tunnel(
                // Бэкенд туннеля один: awg лишь не глушит маскировку, на чистом
                // WG-конфиге равен wg - а wg молча срезал бы amnezia-параметры.
                mode = if (wireGuardActive) CoreConfigJson.TUNNEL_MODE_AWG
                else CoreConfigJson.TUNNEL_MODE_NONE,
                config = if (wireGuardActive) wireGuardConfig else "",
                mtu = ClientConfig.WG_MTU,
            ),
        )
    )
}

fun ClientConfig.coreDnsServers(carrierDns: () -> String?): List<String> {
    val manualDns = DnsList.normalize(customDns)
    return when {
        manualDns.isNotBlank() -> manualDns.split(",")
        useCarrierDns -> carrierDns()?.split(",").orEmpty()
        else -> emptyList()
    }.map { it.trim() }.filter { it.isNotEmpty() }
}

private fun KcpProfile.toCoreJson() = CoreConfigJson.Kcp(
    noDelay = noDelay,
    interval = interval,
    resend = resend,
    nc = nc,
    sndWnd = sndWnd,
    rcvWnd = rcvWnd,
    mtu = mtu,
    ackNoDelay = ackNoDelay,
)
