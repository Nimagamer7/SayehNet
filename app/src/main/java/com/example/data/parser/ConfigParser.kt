package com.example.data.parser

import android.util.Base64
import com.example.data.db.ProxyConfigEntity
import com.example.data.model.ProxyProtocol
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object ConfigParser {

    private val uriRegex = Regex(
        """(vless|vmess|trojan|ss)://[^\s<>"'`]+""",
        RegexOption.IGNORE_CASE
    )

    fun parseBulk(rawInput: String): List<ProxyConfigEntity> {
        val trimmed = rawInput.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return emptyList()

        // Try direct JSON first (full V2Ray config, outbound object, or JSON array)
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val fromJson = parseJson(trimmed)
            if (fromJson.isNotEmpty()) return fromJson
        }

        val results = mutableListOf<ProxyConfigEntity>()

        // Try matching direct URIs
        val matches = uriRegex.findAll(trimmed)
            .map { it.value.trimEnd(',', ';', ')', '،', '؛', '»', '"', '\'') }
            .toList()
        if (matches.isNotEmpty()) {
            for (uri in matches) {
                parseSingleUri(uri)?.let { results.add(it) }
            }
            if (results.isNotEmpty()) return results
        }

        // Try Base64 decoding (common for V2Ray subscription payloads)
        val decoded = decodeBase64Flexible(trimmed)?.removePrefix("\uFEFF")
        if (decoded != null && decoded != trimmed) {
            if (decoded.trim().startsWith("{") || decoded.trim().startsWith("[")) {
                val fromJson = parseJson(decoded)
                if (fromJson.isNotEmpty()) return fromJson
            }
            val nestedMatches = uriRegex.findAll(decoded)
                .map { it.value.trimEnd(',', ';', ')', '،', '؛', '»', '"', '\'') }
                .toList()
            for (uri in nestedMatches) {
                parseSingleUri(uri)?.let { results.add(it) }
            }
        }

        return results
    }

    fun parseSingleUri(uri: String): ProxyConfigEntity? {
        val cleaned = uri.trim()
        return runCatching {
            when {
                cleaned.startsWith("vmess://", ignoreCase = true) -> parseVmess(cleaned)
                cleaned.startsWith("vless://", ignoreCase = true) -> parseVless(cleaned)
                cleaned.startsWith("trojan://", ignoreCase = true) -> parseTrojan(cleaned)
                cleaned.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(cleaned)
                else -> null
            }
        }.getOrNull()
    }

    private fun parseVmess(uri: String): ProxyConfigEntity? {
        val afterScheme = uri.substringAfter("://").trim()
        val fragmentRemark = if (afterScheme.contains("#")) {
            urlDecode(afterScheme.substringAfter("#"))
        } else ""
        val encoded = afterScheme.substringBefore("#").trim()
        val jsonStr = decodeBase64Flexible(encoded) ?: return null
        val obj = JSONObject(jsonStr)

        val address = obj.optString("add", "").trim()
        val port = obj.optString("port", obj.optInt("port", 0).toString()).toIntOrNull() ?: 0
        val id = obj.optString("id", "").trim()
        if (address.isEmpty() || port !in 1..65535 || id.isEmpty()) return null

        val remark = obj.optString("ps", fragmentRemark).ifBlank { "$address:$port" }
        val network = obj.optString("net", "tcp").lowercase().ifBlank { "tcp" }
        val tlsRaw = obj.optString("tls", "none").lowercase()
        val security = when (tlsRaw) {
            "tls", "true", "1" -> "tls"
            "reality" -> "reality"
            else -> "none"
        }
        val sni = obj.optString("sni", "")
        val host = obj.optString("host", "")
        val path = obj.optString("path", "")
        val alpn = obj.optString("alpn", "")
        val fp = obj.optString("fp", "")
        val type = obj.optString("type", "none").ifBlank { "none" }
        val aid = obj.optString("aid", obj.optInt("aid", 0).toString()).toIntOrNull() ?: 0
        val scy = obj.optString("scy", "auto").ifBlank { "auto" }

        return ProxyConfigEntity(
            remark = remark,
            protocol = ProxyProtocol.VMESS.name,
            address = address,
            port = port,
            uuidOrPassword = id,
            network = network,
            security = security,
            sni = sni,
            host = host,
            path = path,
            alpn = alpn,
            fingerprint = fp,
            headerType = type,
            alterId = aid,
            cipherMethod = scy,
            rawUri = uri
        )
    }

    private fun parseVless(uri: String): ProxyConfigEntity? {
        val parsed = parseStandardUrl(uri) ?: return null
        val params = parsed.params
        val network = (params["type"] ?: "tcp").lowercase()
        val security = (params["security"] ?: "none").lowercase()
        val path = params["path"].takeUnless { it.isNullOrBlank() } ?: params["serviceName"] ?: ""
        val remark = parsed.fragment.ifBlank { "${parsed.host}:${parsed.port}" }

        return ProxyConfigEntity(
            remark = remark,
            protocol = ProxyProtocol.VLESS.name,
            address = parsed.host,
            port = parsed.port,
            uuidOrPassword = parsed.userInfo,
            network = network,
            security = security,
            sni = params["sni"] ?: "",
            host = params["host"] ?: "",
            path = path,
            alpn = params["alpn"] ?: "",
            fingerprint = params["fp"] ?: "",
            publicKey = params["pbk"] ?: "",
            shortId = params["sid"] ?: "",
            spiderX = params["spx"] ?: "",
            flow = params["flow"] ?: "",
            headerType = params["headerType"] ?: "none",
            cipherMethod = params["encryption"] ?: "none",
            rawUri = uri
        )
    }

    private fun parseTrojan(uri: String): ProxyConfigEntity? {
        val parsed = parseStandardUrl(uri) ?: return null
        val params = parsed.params
        val network = (params["type"] ?: "tcp").lowercase()
        val security = (params["security"] ?: "tls").lowercase()
        val path = params["path"].takeUnless { it.isNullOrBlank() } ?: params["serviceName"] ?: ""
        val remark = parsed.fragment.ifBlank { "${parsed.host}:${parsed.port}" }

        return ProxyConfigEntity(
            remark = remark,
            protocol = ProxyProtocol.TROJAN.name,
            address = parsed.host,
            port = parsed.port,
            uuidOrPassword = parsed.userInfo,
            network = network,
            security = security,
            sni = params["sni"] ?: params["peer"] ?: parsed.host,
            host = params["host"] ?: "",
            path = path,
            alpn = params["alpn"] ?: "",
            fingerprint = params["fp"] ?: "",
            publicKey = params["pbk"] ?: "",
            shortId = params["sid"] ?: "",
            spiderX = params["spx"] ?: "",
            headerType = params["headerType"] ?: "none",
            rawUri = uri
        )
    }

    private fun parseShadowsocks(uri: String): ProxyConfigEntity? {
        val body = uri.substringAfter("://").trim()
        val remark = if (body.contains("#")) urlDecode(body.substringAfter("#")) else ""
        val withoutFragment = body.substringBefore("#")
        val withoutQuery = withoutFragment.substringBefore("?")

        val (method, password, host, port) = if (withoutQuery.contains("@")) {
            // SIP002: ss://BASE64(method:password)@host:port
            val userInfoRaw = withoutQuery.substringBeforeLast("@")
            val hostPortRaw = withoutQuery.substringAfterLast("@")
            val decodedUserInfo = if (userInfoRaw.contains(":")) {
                urlDecode(userInfoRaw)
            } else {
                decodeBase64Flexible(userInfoRaw) ?: urlDecode(userInfoRaw)
            }
            if (!decodedUserInfo.contains(":")) return null
            val m = decodedUserInfo.substringBefore(":")
            val p = decodedUserInfo.substringAfter(":")
            val (h, prt) = splitHostPort(hostPortRaw) ?: return null
            Quad(m, p, h, prt)
        } else {
            // Legacy: ss://BASE64(method:password@host:port)
            val decoded = decodeBase64Flexible(withoutQuery) ?: return null
            if (!decoded.contains("@")) return null
            val userPart = decoded.substringBeforeLast("@")
            val serverPart = decoded.substringAfterLast("@")
            if (!userPart.contains(":")) return null
            val m = userPart.substringBefore(":")
            val p = userPart.substringAfter(":")
            val (h, prt) = splitHostPort(serverPart) ?: return null
            Quad(m, p, h, prt)
        }

        if (host.isBlank() || port !in 1..65535 || method.isBlank() || password.isBlank()) return null

        return ProxyConfigEntity(
            remark = remark.ifBlank { "$host:$port" },
            protocol = ProxyProtocol.SHADOWSOCKS.name,
            address = host,
            port = port,
            uuidOrPassword = password,
            network = "tcp",
            security = "none",
            cipherMethod = method,
            rawUri = uri
        )
    }

    private fun parseJson(jsonText: String): List<ProxyConfigEntity> {
        val out = mutableListOf<ProxyConfigEntity>()
        runCatching {
            val trimmed = jsonText.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    parseOutboundOrRootObject(item)?.let { out.add(it) }
                }
            } else {
                val root = JSONObject(trimmed)
                if (root.has("outbounds")) {
                    val remark = root.optString("remarks", root.optString("remark", ""))
                    val outbounds = root.optJSONArray("outbounds") ?: return@runCatching
                    for (i in 0 until outbounds.length()) {
                        val ob = outbounds.optJSONObject(i) ?: continue
                        val proto = ob.optString("protocol", "").lowercase()
                        if (proto in setOf("vless", "vmess", "trojan", "shadowsocks")) {
                            parseOutboundObject(ob, remark)?.let { out.add(it) }
                        }
                    }
                } else {
                    parseOutboundOrRootObject(root)?.let { out.add(it) }
                }
            }
        }
        return out
    }

    private fun parseOutboundOrRootObject(obj: JSONObject): ProxyConfigEntity? {
        if (obj.has("protocol") && obj.has("settings")) {
            return parseOutboundObject(obj, obj.optString("remarks", obj.optString("tag", "")))
        }
        // Check if it's a raw VMess JSON object
        if (obj.has("add") && obj.has("port") && obj.has("id")) {
            val encoded = Base64.encodeToString(
                obj.toString().toByteArray(StandardCharsets.UTF_8),
                Base64.NO_WRAP
            )
            return parseVmess("vmess://$encoded")
        }
        return null
    }

    private fun parseOutboundObject(ob: JSONObject, fallbackRemark: String): ProxyConfigEntity? {
        val proto = ob.optString("protocol", "").lowercase()
        val settings = ob.optJSONObject("settings") ?: return null
        val stream = ob.optJSONObject("streamSettings")
        val net = stream?.optString("network", "tcp")?.lowercase() ?: "tcp"
        val security = stream?.optString("security", "none")?.lowercase() ?: "none"

        val tlsObj = stream?.optJSONObject("tlsSettings")
        val realityObj = stream?.optJSONObject("realitySettings")
        val wsObj = stream?.optJSONObject("wsSettings")
        val grpcObj = stream?.optJSONObject("grpcSettings")
        val httpObj = stream?.optJSONObject("httpSettings")
        val tcpObj = stream?.optJSONObject("tcpSettings")
        val xhttpObj = stream?.optJSONObject("xhttpSettings") ?: stream?.optJSONObject("splithttpSettings")
        val httpUpgradeObj = stream?.optJSONObject("httpupgradeSettings")

        val sni = realityObj?.optString("serverName", "")?.ifBlank {
            tlsObj?.optString("serverName", "") ?: ""
        } ?: tlsObj?.optString("serverName", "") ?: ""

        val fp = realityObj?.optString("fingerprint", "")?.ifBlank {
            tlsObj?.optString("fingerprint", "") ?: ""
        } ?: tlsObj?.optString("fingerprint", "") ?: ""

        val pbk = realityObj?.optString("publicKey", "") ?: ""
        val sid = realityObj?.optString("shortId", "") ?: ""
        val spx = realityObj?.optString("spiderX", "") ?: ""
        val alpn = tlsObj?.optJSONArray("alpn")?.let { arr ->
            (0 until arr.length()).joinToString(",") { arr.optString(it) }
        } ?: ""

        val wsHeaderHost = wsObj?.optJSONObject("headers")?.let { headers ->
            headers.optString("Host", "").ifBlank { headers.optString("host", "") }
        } ?: ""
        val transportHost = when (net) {
            "xhttp", "splithttp" -> xhttpObj?.optString("host", "") ?: ""
            "httpupgrade" -> httpUpgradeObj?.optString("host", "") ?: ""
            "http", "h2" -> httpObj?.optJSONArray("host")?.optString(0, "") ?: ""
            else -> wsObj?.optString("host", "")?.ifBlank { wsHeaderHost } ?: wsHeaderHost
        }
        val path = when (net) {
            "ws" -> wsObj?.optString("path", "") ?: ""
            "grpc" -> grpcObj?.optString("serviceName", "") ?: ""
            "http", "h2" -> httpObj?.optString("path", "") ?: ""
            "xhttp", "splithttp" -> xhttpObj?.optString("path", "") ?: ""
            "httpupgrade" -> httpUpgradeObj?.optString("path", "") ?: ""
            else -> ""
        }
        val headerType = tcpObj?.optJSONObject("header")?.optString("type", "none") ?: "none"

        return when (proto) {
            "vless", "vmess" -> {
                val address: String
                val port: Int
                val id: String
                val flow: String
                val alterId: Int
                val cipher: String

                val defaultCipher = if (proto == "vmess") "auto" else "none"
                if (settings.has("address")) {
                    // Xray-core v26 flat settings format (also supports optional nested users[0])
                    val nestedUser = settings.optJSONArray("users")?.optJSONObject(0)
                    address = settings.optString("address", "")
                    port = settings.optInt("port", 0)
                    id = settings.optString("id", "").ifBlank { nestedUser?.optString("id", "") ?: "" }
                    flow = settings.optString("flow", "").ifBlank { nestedUser?.optString("flow", "") ?: "" }
                    alterId = if (settings.has("alterId")) settings.optInt("alterId", 0) else (nestedUser?.optInt("alterId", 0) ?: 0)
                    cipher = settings.optString("security", "")
                        .ifBlank { settings.optString("encryption", "") }
                        .ifBlank { nestedUser?.optString("security", "") ?: "" }
                        .ifBlank { nestedUser?.optString("encryption", "") ?: "" }
                        .ifBlank { defaultCipher }
                } else {
                    // Legacy vnext format
                    val vnext = settings.optJSONArray("vnext")?.optJSONObject(0) ?: return null
                    val user = vnext.optJSONArray("users")?.optJSONObject(0) ?: return null
                    address = vnext.optString("address", "")
                    port = vnext.optInt("port", 0)
                    id = user.optString("id", "")
                    flow = user.optString("flow", "")
                    alterId = user.optInt("alterId", 0)
                    cipher = user.optString("security", "")
                        .ifBlank { user.optString("encryption", "") }
                        .ifBlank { defaultCipher }
                }
                if (address.isBlank() || port !in 1..65535 || id.isBlank()) return null

                val entity = ProxyConfigEntity(
                    remark = fallbackRemark.ifBlank { ob.optString("tag", "$address:$port") },
                    protocol = if (proto == "vless") ProxyProtocol.VLESS.name else ProxyProtocol.VMESS.name,
                    address = address,
                    port = port,
                    uuidOrPassword = id,
                    network = net,
                    security = security,
                    sni = sni,
                    host = transportHost,
                    path = path,
                    alpn = alpn,
                    fingerprint = fp,
                    publicKey = pbk,
                    shortId = sid,
                    spiderX = spx,
                    flow = flow,
                    headerType = headerType,
                    alterId = alterId,
                    cipherMethod = cipher
                )
                entity.copy(rawUri = exportToUri(entity))
            }
            "trojan", "shadowsocks" -> {
                val address: String
                val port: Int
                val pass: String
                val method: String

                if (settings.has("address")) {
                    // Xray-core v26 flat settings format
                    address = settings.optString("address", "")
                    port = settings.optInt("port", 0)
                    pass = settings.optString("password", "")
                    method = settings.optString("method", "aes-256-gcm")
                } else {
                    // Legacy servers format
                    val server = settings.optJSONArray("servers")?.optJSONObject(0) ?: return null
                    address = server.optString("address", "")
                    port = server.optInt("port", 0)
                    pass = server.optString("password", "")
                    method = server.optString("method", "aes-256-gcm")
                }
                if (address.isBlank() || port !in 1..65535) return null

                val entity = ProxyConfigEntity(
                    remark = fallbackRemark.ifBlank { ob.optString("tag", "$address:$port") },
                    protocol = if (proto == "trojan") ProxyProtocol.TROJAN.name else ProxyProtocol.SHADOWSOCKS.name,
                    address = address,
                    port = port,
                    uuidOrPassword = pass,
                    network = net,
                    security = if (proto == "trojan" && security == "none") "tls" else security,
                    sni = sni,
                    host = transportHost,
                    path = path,
                    alpn = alpn,
                    fingerprint = fp,
                    publicKey = pbk,
                    shortId = sid,
                    spiderX = if (proto == "trojan") spx else "",
                    headerType = if (proto == "trojan") headerType else "none",
                    cipherMethod = method
                )
                entity.copy(rawUri = exportToUri(entity))
            }
            else -> null
        }
    }

    fun exportToUri(config: ProxyConfigEntity): String {
        val protocol = ProxyProtocol.fromString(config.protocol)
        val encodedRemark = urlEncode(config.remark)
        return when (protocol) {
            ProxyProtocol.VMESS -> {
                val obj = JSONObject().apply {
                    put("v", "2")
                    put("ps", config.remark)
                    put("add", config.address)
                    put("port", config.port.toString())
                    put("id", config.uuidOrPassword)
                    put("aid", config.alterId.toString())
                    put("scy", config.cipherMethod.ifBlank { "auto" })
                    put("net", config.network.ifBlank { "tcp" })
                    put("type", config.headerType.ifBlank { "none" })
                    put("host", config.host)
                    put("path", config.path)
                    put("tls", if (config.security == "none") "" else config.security)
                    put("sni", config.sni)
                    put("alpn", config.alpn)
                    put("fp", config.fingerprint)
                }
                val b64 = Base64.encodeToString(
                    obj.toString().toByteArray(StandardCharsets.UTF_8),
                    Base64.NO_WRAP
                )
                "vmess://$b64"
            }
            ProxyProtocol.VLESS -> {
                val params = linkedMapOf<String, String>()
                params["encryption"] = config.cipherMethod.ifBlank { "none" }
                params["security"] = config.security.ifBlank { "none" }
                params["type"] = config.network.ifBlank { "tcp" }
                if (config.sni.isNotBlank()) params["sni"] = config.sni
                if (config.fingerprint.isNotBlank()) params["fp"] = config.fingerprint
                if (config.publicKey.isNotBlank()) params["pbk"] = config.publicKey
                if (config.shortId.isNotBlank()) params["sid"] = config.shortId
                if (config.spiderX.isNotBlank()) params["spx"] = config.spiderX
                if (config.flow.isNotBlank()) params["flow"] = config.flow
                if (config.alpn.isNotBlank()) params["alpn"] = config.alpn
                if (config.host.isNotBlank()) params["host"] = config.host
                if (config.path.isNotBlank()) {
                    if (config.network == "grpc") params["serviceName"] = config.path
                    else params["path"] = config.path
                }
                if (config.headerType != "none" && config.headerType.isNotBlank()) {
                    params["headerType"] = config.headerType
                }
                val query = params.entries.joinToString("&") { "${it.key}=${urlEncode(it.value)}" }
                "vless://${urlEncode(config.uuidOrPassword)}@${formatHost(config.address)}:${config.port}?$query#$encodedRemark"
            }
            ProxyProtocol.TROJAN -> {
                val params = linkedMapOf<String, String>()
                params["security"] = config.security.ifBlank { "tls" }
                params["type"] = config.network.ifBlank { "tcp" }
                if (config.sni.isNotBlank()) params["sni"] = config.sni
                if (config.fingerprint.isNotBlank()) params["fp"] = config.fingerprint
                if (config.publicKey.isNotBlank()) params["pbk"] = config.publicKey
                if (config.shortId.isNotBlank()) params["sid"] = config.shortId
                if (config.spiderX.isNotBlank()) params["spx"] = config.spiderX
                if (config.alpn.isNotBlank()) params["alpn"] = config.alpn
                if (config.host.isNotBlank()) params["host"] = config.host
                if (config.path.isNotBlank()) {
                    if (config.network == "grpc") params["serviceName"] = config.path
                    else params["path"] = config.path
                }
                if (config.headerType != "none" && config.headerType.isNotBlank()) {
                    params["headerType"] = config.headerType
                }
                val query = params.entries.joinToString("&") { "${it.key}=${urlEncode(it.value)}" }
                "trojan://${urlEncode(config.uuidOrPassword)}@${formatHost(config.address)}:${config.port}?$query#$encodedRemark"
            }
            ProxyProtocol.SHADOWSOCKS -> {
                val userInfo = "${config.cipherMethod.ifBlank { "aes-256-gcm" }}:${config.uuidOrPassword}"
                val b64 = Base64.encodeToString(
                    userInfo.toByteArray(StandardCharsets.UTF_8),
                    Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
                )
                "ss://$b64@${formatHost(config.address)}:${config.port}#$encodedRemark"
            }
        }
    }

    fun exportAllAsBase64(configs: List<ProxyConfigEntity>): String {
        val joined = configs.joinToString("\n") { it.rawUri.ifBlank { exportToUri(it) } }
        return Base64.encodeToString(joined.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
    }

    private data class ParsedUrl(
        val userInfo: String,
        val host: String,
        val port: Int,
        val params: Map<String, String>,
        val fragment: String
    )

    private data class Quad(val method: String, val password: String, val host: String, val port: Int)

    private fun parseStandardUrl(uri: String): ParsedUrl? {
        val body = uri.substringAfter("://")
        val fragment = if (body.contains("#")) urlDecode(body.substringAfter("#")) else ""
        val withoutFragment = body.substringBefore("#")
        val authorityAndPath = withoutFragment.substringBefore("?")
        val queryString = if (withoutFragment.contains("?")) withoutFragment.substringAfter("?") else ""

        if (!authorityAndPath.contains("@")) return null
        val userInfo = urlDecode(authorityAndPath.substringBeforeLast("@"))
        val hostPort = authorityAndPath.substringAfterLast("@").substringBefore("/")
        val (host, port) = splitHostPort(hostPort) ?: return null
        if (host.isBlank() || port !in 1..65535) return null

        val params = mutableMapOf<String, String>()
        if (queryString.isNotBlank()) {
            for (pair in queryString.split("&")) {
                if (pair.contains("=")) {
                    val k = urlDecode(pair.substringBefore("="))
                    val v = urlDecode(pair.substringAfter("="))
                    params[k] = v
                }
            }
        }
        return ParsedUrl(userInfo, host, port, params, fragment)
    }

    private fun splitHostPort(raw: String): Pair<String, Int>? {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("[")) {
            val host = trimmed.substringAfter("[").substringBefore("]")
            val portStr = trimmed.substringAfter("]:", "")
            val port = portStr.toIntOrNull() ?: return null
            host to port
        } else {
            val idx = trimmed.lastIndexOf(":")
            if (idx <= 0) return null
            val host = trimmed.substring(0, idx)
            val port = trimmed.substring(idx + 1).toIntOrNull() ?: return null
            host to port
        }
    }

    private fun formatHost(host: String): String {
        return if (host.contains(":") && !host.startsWith("[")) "[$host]" else host
    }

    fun decodeBase64Flexible(input: String): String? {
        val cleaned = input.replace("\\s+".toRegex(), "")
        if (cleaned.length < 8) return null
        val normalized = cleaned.replace('-', '+').replace('_', '/')
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }
        return runCatching {
            val bytes = Base64.decode(padded, Base64.DEFAULT)
            String(bytes, StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun urlDecode(value: String): String {
        return runCatching {
            URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(value)
    }

    private fun urlEncode(value: String): String {
        return runCatching {
            URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }.getOrDefault(value)
    }
}
