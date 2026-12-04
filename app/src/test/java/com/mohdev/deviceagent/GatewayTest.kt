// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import com.mohdev.deviceagent.core.Gateway
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GatewayTest {
    @Test fun parsesAgentLink() {
        assertEquals(Triple("192.168.178.25", 8765, "abcdefghij12"), Gateway.parse("http://192.168.178.25:8765/?token=abcdefghij12"))
    }

    @Test fun rejectsPublicOrBadLinks() {
        assertNull(Gateway.parse("http://8.8.8.8:8765/?token=abcdefghij12"))
        assertNull(Gateway.parse("http://192.168.178.25:8765/"))
        assertNull(Gateway.parse(""))
    }
}
