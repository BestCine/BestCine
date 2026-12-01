package com.nuvio.app.bestcine.cast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BestCineCastDiscoveryHelpersTest {
    @Test
    fun selectBestLanIpv4PrefersIosWifiEn0OverCellularAndVpn() {
        val selected = BestCineCastDiscoveryHelpers.selectBestLanIpv4(
            listOf(
                LanInterfaceCandidate("lo0", "127.0.0.1"),
                LanInterfaceCandidate("pdp_ip0", "10.145.22.8"),
                LanInterfaceCandidate("utun3", "10.8.0.2"),
                LanInterfaceCandidate("awdl0", "169.254.11.22"),
                LanInterfaceCandidate("en0", "192.168.15.42"),
            ),
        )
        assertEquals("192.168.15.42", selected)
    }

    @Test
    fun selectBestLanIpv4RejectsCgnatAndLinkLocal() {
        val selected = BestCineCastDiscoveryHelpers.selectBestLanIpv4(
            listOf(
                LanInterfaceCandidate("en0", "169.254.10.20"),
                LanInterfaceCandidate("en1", "100.64.12.34"),
                LanInterfaceCandidate("pdp_ip0", "192.168.1.5"),
            ),
        )
        assertNull(selected)
    }

    @Test
    fun ipv4ValidationAndSubnetPrefix() {
        assertTrue(BestCineCastDiscoveryHelpers.isValidIpv4Address("192.168.0.105"))
        assertTrue(BestCineCastDiscoveryHelpers.isPrivateLanIpv4("10.0.0.25"))
        assertTrue(BestCineCastDiscoveryHelpers.isPrivateLanIpv4("172.16.5.10"))
        assertFalse(BestCineCastDiscoveryHelpers.isPrivateLanIpv4("172.32.5.10"))
        assertFalse(BestCineCastDiscoveryHelpers.isValidIpv4Address("192.168.1.999"))
        assertFalse(BestCineCastDiscoveryHelpers.isValidIpv4Address("abc.def.ghi.jkl"))
        assertEquals("192.168.15", BestCineCastDiscoveryHelpers.extractSubnetPrefix("192.168.15.42"))
    }

    @Test
    fun parseSsdpLocationHandlesMixedCaseHeaders() {
        val raw = "HTTP/1.1 200 OK\r\n" +
            "CACHE-CONTROL: max-age=1800\r\n" +
            "location: http://192.168.15.20:9197/dmr \r\n" +
            "ST: urn:schemas-upnp-org:service:AVTransport:1\r\n\r\n"
        assertEquals("http://192.168.15.20:9197/dmr", BestCineCastDiscoveryHelpers.parseSsdpLocation(raw))
    }

    @Test
    fun parseDeviceDescriptionXmlParsesSamsungAndRelativeControlUrls() {
        val xml = """
            <?xml version="1.0"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>[TV] Samsung 55&apos; Sala</friendlyName>
                <manufacturer>Samsung Electronics</manufacturer>
                <modelName>UN55CU7700</modelName>
                <UDN>uuid:abc-123</UDN>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/AVTransport1</controlURL>
                  </service>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                    <controlURL>upnp/control/RenderingControl1</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()

        val dev = BestCineCastDiscoveryHelpers.parseDeviceDescriptionXml("http://192.168.15.20:9197/dmr/desc.xml", xml)
        assertNotNull(dev)
        assertEquals("[TV] Samsung 55' Sala", dev.friendlyName)
        assertEquals("192.168.15.20", dev.hostIp)
        assertEquals("http://192.168.15.20:9197/upnp/control/AVTransport1", dev.avTransportControlUrl)
        assertEquals("http://192.168.15.20:9197/dmr/upnp/control/RenderingControl1", dev.renderingControlUrl)
    }

    @Test
    fun buildDlnaCandidateUrlsForHostCoversMajorSmartTvPorts() {
        val urls = BestCineCastDiscoveryHelpers.buildDlnaCandidateUrlsForHost("192.168.1.50", includeExtraPorts = true)
        assertTrue(urls.contains("http://192.168.1.50:9197/dmr"))
        assertTrue(urls.contains("http://192.168.1.50:7676/smp_15_"))
        assertTrue(urls.contains("http://192.168.1.50:49152/description.xml"))
        assertTrue(urls.contains("http://192.168.1.50:52323/dmr.xml"))
        assertTrue(urls.contains("http://192.168.1.50:1990/description.xml"))
    }
}
