package com.nuvio.app.bestcine.cast

internal data class LanInterfaceCandidate(
    val name: String,
    val ipv4: String,
)

internal object BestCineCastDiscoveryHelpers {
    val SSDP_SEARCH_TARGETS: List<String> = listOf(
        "urn:schemas-upnp-org:service:AVTransport:1",
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "upnp:rootdevice",
        "ssdp:all",
    )

    /**
     * Portas e caminhos XML DLNA/UPnP mais comuns em Smart TVs (Samsung Tizen/Orsay,
     * LG webOS, Sony Bravia, TCL/Hisense/Philips/Android TV, Kodi e BubbleUPnP).
     */
    val SMART_TV_LAN_SCAN_PORTS: List<Pair<Int, List<String>>> = listOf(
        9197 to listOf("/dmr"),
        7676 to listOf("/smp_15_", "/smp_2_", "/smp_7_", "/smp_10_", "/smp_22_", "/smp_4_", "/smp_18_"),
        52235 to listOf("/dmr/SamsungMRDesc.xml"),
        52323 to listOf("/dmr.xml"),
        49152 to listOf("/description.xml", "/rootDesc.xml", "/MediaRenderer/desc.xml", "/upnp/desc.xml"),
        49153 to listOf("/description.xml", "/rootDesc.xml"),
        38400 to listOf("/description.xml"),
        1400 to listOf("/xml/device_description.xml", "/description.xml"),
        1990 to listOf("/description.xml", "/dmr.xml"),
        2869 to listOf("/upnphost/udhisapi.dll?content=uuid:0", "/description.xml"),
        8200 to listOf("/rootDesc.xml", "/description.xml"),
        55000 to listOf("/dmr/ddd.xml", "/description.xml"),
    )

    val SMART_TV_EXTRA_TARGETED_PORTS: List<Pair<Int, List<String>>> = listOf(
        49154 to listOf("/description.xml", "/rootDesc.xml"),
        49155 to listOf("/description.xml", "/rootDesc.xml"),
        9119 to listOf("/screen_sharing", "/dmr"),
        64321 to listOf("/dmr.xml", "/description.xml"),
        10243 to listOf("/description.xml", "/rootDesc.xml"),
        8080 to listOf("/description.xml", "/dmr.xml", "/rootDesc.xml"),
        8008 to listOf("/ssdp/device-desc.xml", "/description.xml"),
        5000 to listOf("/description.xml", "/rootDesc.xml"),
        1417 to listOf("/description.xml"),
        3000 to listOf("/description.xml"),
    )

    fun isValidIpv4Address(ip: String?): Boolean {
        val parts = ip?.trim()?.split('.') ?: return false
        if (parts.size != 4) return false
        return parts.all { part ->
            val v = part.toIntOrNull()
            v != null && v in 0..255 && part == v.toString()
        }
    }

    fun isPrivateLanIpv4(ip: String?): Boolean {
        if (!isValidIpv4Address(ip)) return false
        val octets = ip!!.trim().split('.').map { it.toInt() }
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 192 && b == 168 -> true
            a == 10 -> true
            a == 172 && b in 16..31 -> true
            else -> false
        }
    }

    fun isUnusableLanIpv4(ip: String?): Boolean {
        if (!isValidIpv4Address(ip)) return true
        val octets = ip!!.trim().split('.').map { it.toInt() }
        val a = octets[0]
        val b = octets[1]
        return a == 0 ||
            a == 127 ||
            (a == 169 && b == 254) || // link-local sem DHCP
            (a == 100 && b in 64..127) || // CGNAT operadora (4G/5G/Tailscale)
            a >= 224 // multicast / reservado
    }

    fun extractSubnetPrefix(ip: String?): String? {
        if (!isValidIpv4Address(ip)) return null
        val parts = ip!!.trim().split('.')
        return "${parts[0]}.${parts[1]}.${parts[2]}"
    }

    /**
     * Escolhe o melhor IPv4 de rede Wi-Fi/LAN local entre as interfaces do aparelho.
     * Prioriza estritamente Wi-Fi (`en0` no iOS/macOS, `wlan0` no Android) com IP privado
     * RFC1918, rejeitando interfaces celulares (`pdp_ip*`, `rmnet*`), VPN (`utun*`, `tun*`,
     * `ipsec*`, `ppp*`), peer-to-peer Apple (`awdl*`, `llw*`) e loopback.
     */
    fun selectBestLanIpv4(candidates: List<LanInterfaceCandidate>): String? {
        return candidates
            .filter { !isUnusableLanIpv4(it.ipv4) }
            .mapNotNull { candidate ->
                val score = scoreLanInterface(candidate.name, candidate.ipv4)
                if (score <= 0) null else candidate.ipv4.trim() to score
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun scoreLanInterface(rawName: String, ipv4: String): Int {
        val name = rawName.trim().lowercase()
        // Nunca selecionar interfaces celulares, VPNs, AirDrop/AWDL ou loopback
        if (name.startsWith("lo") ||
            name.startsWith("pdp_ip") ||
            name.startsWith("rmnet") ||
            name.startsWith("ccmni") ||
            name.startsWith("utun") ||
            name.startsWith("tun") ||
            name.startsWith("tap") ||
            name.startsWith("ppp") ||
            name.startsWith("ipsec") ||
            name.startsWith("awdl") ||
            name.startsWith("llw") ||
            name.startsWith("bridge") ||
            name.startsWith("anpi")
        ) {
            return 0
        }

        val privateBonus = if (isPrivateLanIpv4(ipv4)) 100 else 10
        val ifaceBonus = when {
            name == "en0" || name == "wlan0" -> 50
            name.startsWith("en") || name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("wi") -> 35
            else -> 15
        }
        return privateBonus + ifaceBonus
    }

    fun parseSsdpLocation(raw: String): String? =
        raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.takeIf {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }

    fun buildSsdpMSearchPayloads(
        targets: List<String> = SSDP_SEARCH_TARGETS,
        hostHeader: String = "239.255.255.250:1900",
        mxSeconds: Int = 2,
    ): List<String> = targets.map { st ->
        buildString {
            append("M-SEARCH * HTTP/1.1\r\n")
            append("HOST: $hostHeader\r\n")
            append("MAN: \"ssdp:discover\"\r\n")
            append("MX: $mxSeconds\r\n")
            append("ST: $st\r\n")
            append("\r\n")
        }
    }

    fun buildDlnaCandidateUrlsForHost(
        ip: String,
        includeExtraPorts: Boolean = true,
    ): List<String> {
        val cleanIp = ip.trim()
        if (!isValidIpv4Address(cleanIp)) return emptyList()
        val specs = if (includeExtraPorts) {
            SMART_TV_LAN_SCAN_PORTS + SMART_TV_EXTRA_TARGETED_PORTS
        } else {
            SMART_TV_LAN_SCAN_PORTS
        }
        return buildList {
            for ((port, paths) in specs) {
                for (path in paths) {
                    add("http://$cleanIp:$port$path")
                }
            }
        }
    }

    fun parseDeviceDescriptionXml(locationUrl: String, xml: String): BestCineCastDevice? {
        val avTransportPath = extractServiceControlUrl(xml, "AVTransport") ?: return null
        val renderingPath = extractServiceControlUrl(xml, "RenderingControl")
        val urlBase = extractXmlTag(xml, "URLBase")?.trim()?.takeIf { it.isNotBlank() } ?: locationUrl
        val friendlyName = extractXmlTag(xml, "friendlyName")?.trim()?.takeIf { it.isNotBlank() }
            ?: extractHostFromUrl(locationUrl)
            ?: "Smart TV"
        val manufacturer = extractXmlTag(xml, "manufacturer")?.trim().orEmpty()
        val modelName = extractXmlTag(xml, "modelName")?.trim().orEmpty()
        val udn = extractXmlTag(xml, "UDN")?.trim()?.takeIf { it.isNotBlank() } ?: locationUrl
        val controlUrl = resolveRelativeUrl(urlBase, avTransportPath) ?: return null
        val renderingUrl = renderingPath?.let { resolveRelativeUrl(urlBase, it) }

        return BestCineCastDevice(
            id = udn,
            friendlyName = decodeXmlEntities(friendlyName),
            manufacturer = decodeXmlEntities(manufacturer),
            modelName = decodeXmlEntities(modelName),
            hostIp = extractHostFromUrl(locationUrl).orEmpty(),
            locationUrl = locationUrl,
            avTransportControlUrl = controlUrl,
            renderingControlUrl = renderingUrl,
        )
    }

    fun extractServiceControlUrl(xml: String, serviceKeyword: String): String? {
        val serviceRegex = Regex("<service\\b[^>]*>([\\s\\S]*?)</service>", RegexOption.IGNORE_CASE)
        for (match in serviceRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val serviceType = extractXmlTag(block, "serviceType").orEmpty()
            if (serviceType.contains(serviceKeyword, ignoreCase = true)) {
                val ctrl = extractXmlTag(block, "controlURL")?.trim()
                if (!ctrl.isNullOrBlank()) return ctrl
            }
        }
        return null
    }

    fun extractXmlTag(xml: String, tagName: String): String? {
        val regex = Regex("<(?:[\\w-]+:)?$tagName\\b[^>]*>([\\s\\S]*?)</(?:[\\w-]+:)?$tagName>", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.getOrNull(1)
    }

    fun resolveRelativeUrl(baseUrl: String, path: String): String? {
        val clean = path.trim()
        if (clean.isEmpty()) return null
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return clean
        }
        val schemeIdx = baseUrl.indexOf("://")
        if (schemeIdx <= 0) return null
        val pathIdx = baseUrl.indexOf('/', schemeIdx + 3)
        val origin = if (pathIdx > 0) baseUrl.substring(0, pathIdx) else baseUrl
        return if (clean.startsWith("/")) {
            "$origin$clean"
        } else {
            val dir = if (pathIdx > 0) baseUrl.substringBeforeLast('/') else origin
            "$dir/$clean"
        }
    }

    fun extractHostFromUrl(url: String): String? {
        val afterScheme = url.substringAfter("://", "")
        if (afterScheme.isBlank()) return null
        val authority = afterScheme.substringBefore('/')
        return authority.substringBefore(':').takeIf { it.isNotBlank() }
    }

    fun decodeXmlEntities(input: String): String =
        input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
}
