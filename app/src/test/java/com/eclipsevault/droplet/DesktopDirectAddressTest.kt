package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.desktop.parseDirectDesktopAddress
import com.eclipsevault.droplet.core.desktop.parseTailnetDesktopAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DesktopDirectAddressTest {
    @Test fun acceptsOnlyTailnetIpv4OriginsOnTheDesktopPort() {
        assertEquals("https://100.64.0.0:46328/", parseTailnetDesktopAddress("https://100.64.0.0:46328").toString())
        assertEquals("100.127.255.255", parseTailnetDesktopAddress("https://100.127.255.255:46328/").host)
        for (value in listOf("https://100.63.255.255:46328/", "https://100.128.0.0:46328/",
            "https://192.168.1.5:46328/", "https://100.64.0.1/", "https://100.64.0.1:46328/jobs",
            "https://user@100.64.0.1:46328/", "https://100.64.0.1:46328/?token=private",
            "https://100.64.0.1:46328/#fragment", "http://100.64.0.1:46328/")) {
            assertThrows(IllegalArgumentException::class.java) { parseTailnetDesktopAddress(value) }
        }
    }

    @Test fun acceptsAnIpv6AddressWithPortOrATunnelHostname() {
        assertEquals(46328, parseDirectDesktopAddress("https://[2001:db8::123]:46328").port)
        assertEquals("pc.example.ts.net", parseDirectDesktopAddress("https://pc.example.ts.net").host)
    }

    @Test fun rejectsInsecureOrNonOriginAddresses() {
        for (value in listOf("http://example.net", "https://user@example.net", "https://example.net/path",
            "https://example.net/?token=private", "https://example.net/#fragment")) {
            assertThrows(IllegalArgumentException::class.java) { parseDirectDesktopAddress(value) }
        }
    }
}
