package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.desktop.parseDirectDesktopAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DesktopDirectAddressTest {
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
