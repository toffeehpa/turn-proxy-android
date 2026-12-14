package com.freeturn.app.data.config

import java.security.SecureRandom

private val HEX_DIGITS = "0123456789abcdef".toCharArray()

internal fun ByteArray.toHex(): String {
    val out = CharArray(size * 2)
    for (i in indices) {
        val v = this[i].toInt() and 0xFF
        out[i * 2] = HEX_DIGITS[v ushr 4]
        out[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
    }
    return String(out)
}

object DnsMode {
    const val AUTO = "auto"
    const val PLAIN = "plain"
    const val DOH = "doh"
    val VALUES = listOf(AUTO, PLAIN, DOH)
}

object Provider {
    // Через TURN-реле звонков. "vk" - wire-значение ядра (config.ClientJSON, freeturn://).
    const val RELAY = "vk"
    /** Без реле: DTLS+OBF прямо на peer; не спасает, если IP VPS недоступен. */
    const val DIRECT = "direct"
    /** Видеотрек через SFU звонка, который начал мост на сервере; TURN не нужен. */
    const val SFU = "sfu"
    /** Wire-значение Relay без ссылки: ядро само начинает звонок гостем VK Teams. */
    const val TEAMS = "vkteams"
    val VALUES = listOf(RELAY, DIRECT, SFU)
}

/**
 * Пресеты SFU-канала: кадр уходит раз в 1/fps, и пакет ждёт ближайшего, а batch -
 * сколько пакетов влезает в кадр. Пресет задаёт только сторону клиента (отдача);
 * темп обратного направления держит sfubridge на сервере.
 */
object SfuPreset {
    const val LATENCY = "latency"
    const val BALANCED = "balanced"
    const val SAVER = "saver"
    val VALUES = listOf(LATENCY, BALANCED, SAVER)

    fun toCore(preset: String): CoreConfigJson.Sfu? = when (preset) {
        LATENCY -> CoreConfigJson.Sfu(fps = 240, batch = 16)
        SAVER -> CoreConfigJson.Sfu(fps = 60, batch = 64)
        // Баланс - дефолты ядра (120/64): поле не шлём, старый AAR его бы не понял.
        else -> null
    }
}

object ObfProfile {
    const val NONE = "none"
    const val RTPOPUS = "rtpopus"
    const val RTPOPUS2 = "rtpopus2"
    const val RTPOPUS3 = "rtpopus3"
    const val RTPVP8 = "rtpvp8"
    const val RTPH264 = "rtph264"
    val VALUES = listOf(NONE, RTPOPUS, RTPOPUS2, RTPOPUS3, RTPVP8, RTPH264)

    fun usesTiming(profile: String): Boolean =
        profile == RTPOPUS || profile == RTPOPUS2 || profile == RTPOPUS3

    fun unsupported(profile: String?): Boolean = !profile.isNullOrBlank() && profile !in VALUES

    // Пейсинг (-obf-timing), мс. 20 = ptime Opus, эталон для мимикрии; выше 60 поток
    // уже не похож на живой звонок и упирается в потолок ~1 пакет на интервал.
    const val TIMING_OFF = 0
    const val TIMING_MAX = 60
    const val TIMING_STEP = 5

    private val KEY_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun isValidKey(key: String): Boolean = key.matches(KEY_REGEX)

    fun generateKey(): String =
        ByteArray(32).also { SecureRandom().nextBytes(it) }.toHex()
}

// Ядро не принимает IPv6-адреса в скобках.
object HostPort {
    private val REGEX = Regex("""^[\w.\-]+:\d{1,5}$""")

    fun isValid(value: String): Boolean =
        value.matches(REGEX) && value.substringAfterLast(":").toInt() in 1..65535
}

object ClientId {
    private val ID_REGEX = Regex("^[0-9a-f]{32}$")

    fun isValid(id: String): Boolean = id.matches(ID_REGEX)

    fun generate(): String =
        ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
}

/** Режим проброса (-mode): udp - датаграммы WireGuard, tcp - поток Xray/sing-box. */
object ProxyMode {
    const val UDP = "udp"
    const val TCP = "tcp"
    val VALUES = listOf(UDP, TCP)
}

object TunnelTransport {
    const val NONE = "none"
    const val WIREGUARD = "wireguard"
    const val DEFAULT_TUNNEL_NAME = "freeturn-wg"
    val VALUES = listOf(NONE, WIREGUARD)
}

object SplitTunnelMode {
    const val ALL = "all"
    const val INCLUDE = "include"
    const val EXCLUDE = "exclude"
    val VALUES = listOf(ALL, INCLUDE, EXCLUDE)
}
