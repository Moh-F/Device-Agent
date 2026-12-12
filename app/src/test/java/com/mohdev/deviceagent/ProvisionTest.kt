// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import com.mohdev.deviceagent.core.Provision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProvisionTest {
    @Test fun commandsForAndroid14() {
        val c = Provision.commands("p", 34)
        assertEquals("appops set p PROJECT_MEDIA allow", c[0])
        assertTrue(c.contains("appops set p ACCESS_RESTRICTED_SETTINGS allow"))
        assertTrue(c.contains("pm grant p android.permission.WRITE_SECURE_SETTINGS"))
        assertTrue(c.contains("appops set p WRITE_SETTINGS allow"))
    }

    @Test fun noRestrictedSettingsBefore13() {
        assertFalse(Provision.commands("p", 25).any { it.contains("ACCESS_RESTRICTED_SETTINGS") })
    }
}
