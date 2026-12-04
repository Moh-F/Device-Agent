// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
package com.mohdev.deviceagent

import com.mohdev.deviceagent.core.Cmd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CmdTest {
    @Test fun quotingNeutralisesShellMetacharacters() {
        assertEquals("'abc'", Cmd.q("abc"))
        assertEquals("'a'\\''b'", Cmd.q("a'b"))
        assertEquals("'; rm -rf / #'", Cmd.q("; rm -rf / #"))
        assertEquals("'\$(id)'", Cmd.q("\$(id)"))
    }

    @Test fun packageNames() {
        assertTrue(Cmd.validPkg("com.netflix.ninja"))
        assertTrue(Cmd.validPkg("org.xbmc.kodi"))
        assertFalse(Cmd.validPkg("com"))
        assertFalse(Cmd.validPkg("com.a;reboot"))
        assertFalse(Cmd.validPkg("com.a b"))
        assertFalse(Cmd.validPkg(null))
    }

    @Test fun settingsKeysAndNamespaces() {
        assertTrue(Cmd.validNs("global")); assertFalse(Cmd.validNs("root"))
        assertTrue(Cmd.validSettingKey("screen_off_timeout"))
        assertTrue(Cmd.validSettingKey("hdmi_control_enabled"))
        assertFalse(Cmd.validSettingKey("a b")); assertFalse(Cmd.validSettingKey("x\$(id)"))
        assertEquals("settings put system 'screen_off_timeout' '60000'", Cmd.settingsPut("system", "screen_off_timeout", "60000"))
    }

    @Test fun keyArguments() {
        assertEquals("KEYCODE_HOME", Cmd.keyArg("HOME"))
        assertEquals("KEYCODE_DPAD_UP", Cmd.keyArg("KEYCODE_DPAD_UP"))
        assertEquals("26", Cmd.keyArg("26"))
        assertNull(Cmd.keyArg("1000")); assertNull(Cmd.keyArg("HOME;reboot")); assertNull(Cmd.keyArg(null))
    }

    @Test fun inputTextEscapesSpacesAndRejectsNonAscii() {
        assertEquals("input text 'hello%sworld'", Cmd.inputText("hello world"))
        assertEquals("input text 'it'\\''s'", Cmd.inputText("it's"))
        assertNull(Cmd.inputText("مرحبا")); assertNull(Cmd.inputText(""))
    }

    @Test fun parsers() {
        assertEquals(mapOf("a" to "1", "b" to "x=y"), Cmd.parseSettingsList("a=1\r\nb=x=y\nnoise\n"))
        assertEquals(0 to "out", Cmd.parseRc("out\r\n__rc=0\r\n"))
        assertEquals(1 to "boom", Cmd.parseRc("boom\n__rc=1"))
        assertEquals(mapOf("ro.product.model" to "AFTMM"), Cmd.parseProps("[ro.product.model]: [AFTMM]\n"))
        assertEquals(listOf("com.a.b", "org.c.d"), Cmd.parsePackages("package:com.a.b\npackage:/data/app/x.apk=org.c.d\njunk"))
    }

    @Test fun base64MatchesJdk() {
        for (s in listOf("", "f", "fo", "foo", "foob", "fooba", "foobar")) {
            assertEquals(java.util.Base64.getEncoder().encodeToString(s.toByteArray()), Cmd.base64(s.toByteArray()))
        }
        val r = ByteArray(1000) { (it * 37).toByte() }
        assertEquals(java.util.Base64.getEncoder().encodeToString(r), Cmd.base64(r))
    }

    @Test fun relayAcceptsOnlyAgentInputCommands() {
        assertTrue(Cmd.relayCommandOk("input keyevent KEYCODE_DPAD_UP"))
        assertTrue(Cmd.relayCommandOk("input keyevent --longpress KEYCODE_HOME"))
        assertTrue(Cmd.relayCommandOk("input tap 100 200"))
        assertTrue(Cmd.relayCommandOk("input swipe 1 2 3 4 300"))
        assertTrue(Cmd.relayCommandOk(Cmd.inputText("it's ok; rm -rf /")!!))
        assertFalse(Cmd.relayCommandOk("input keyevent KEYCODE_HOME; reboot"))
        assertFalse(Cmd.relayCommandOk("input text 'a'; reboot; ''"))
        assertFalse(Cmd.relayCommandOk("input text 'a'\nreboot"))
        assertFalse(Cmd.relayCommandOk("reboot"))
        assertFalse(Cmd.relayCommandOk("input tap 1 2 && reboot"))
    }

    @Test fun relayTargetIsPrivateOrTailscaleOnly() {
        assertEquals("192.168.178.25" to 5555, Cmd.relayTarget("192.168.178.25"))
        assertEquals("10.0.0.2" to 5556, Cmd.relayTarget("10.0.0.2:5556"))
        assertEquals("100.101.1.2" to 5555, Cmd.relayTarget("100.101.1.2"))
        assertNull(Cmd.relayTarget("8.8.8.8"))
        assertNull(Cmd.relayTarget("192.168.1.300"))
        assertNull(Cmd.relayTarget("example.com"))
        assertNull(Cmd.relayTarget("192.168.1.2:99999"))
    }

    @Test fun relayLinkParsesAgentUrl() {
        assertEquals("http://192.168.178.30:8765" to "abcdefghij0123456789wxyz", Cmd.relayLink("http://192.168.178.30:8765/?token=abcdefghij0123456789wxyz"))
        assertEquals("http://100.70.1.2:8765" to "abcdefghij0123456789wxyz", Cmd.relayLink(" http://100.70.1.2:8765?token=abcdefghij0123456789wxyz "))
        assertNull(Cmd.relayLink("192.168.1.2"))
        assertNull(Cmd.relayLink(""))
    }

    @Test fun injectorLines() {
        val codes = mapOf("KEYCODE_DPAD_UP" to 19, "KEYCODE_HOME" to 3)
        val kc: (String) -> Int? = { codes[it] }
        assertEquals("k 19 0", Cmd.injectLine("input keyevent KEYCODE_DPAD_UP", kc))
        assertEquals("k 3 1", Cmd.injectLine("input keyevent --longpress KEYCODE_HOME", kc))
        assertEquals("k 66 0", Cmd.injectLine("input keyevent 66", kc))
        assertNull(Cmd.injectLine("input keyevent KEYCODE_NOPE", kc))
        assertEquals("t 10 20", Cmd.injectLine("input tap 10 20", kc))
        assertEquals("s 1 2 3 4 300", Cmd.injectLine("input swipe 1 2 3 4 300", kc))
        val text = Cmd.inputText("it's 100% ok")!!
        val line = Cmd.injectLine(text, kc)!!
        assertEquals("it's 100% ok", String(java.util.Base64.getDecoder().decode(line.removePrefix("x "))))
        assertNull(Cmd.injectLine("input keyevent 19; reboot", kc))
        assertNull(Cmd.injectLine("pm uninstall x", kc))
    }

    @Test fun samsungValues() {
        assertTrue(Cmd.validSamsungKey("KEY_HDMI1"))
        assertFalse(Cmd.validSamsungKey("KEY_UP\"}"))
        assertFalse(Cmd.validSamsungKey("POWER"))
        assertTrue(Cmd.validSamsungApp("111299001912"))
        assertTrue(Cmd.validSamsungApp("org.tizen.browser"))
        assertFalse(Cmd.validSamsungApp("../x/y"))
    }
}

