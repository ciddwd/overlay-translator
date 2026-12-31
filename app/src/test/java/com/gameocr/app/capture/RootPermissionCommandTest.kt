package com.gameocr.app.capture

import com.gameocr.app.shizuku.accessibilitySettingsCommand
import com.gameocr.app.shizuku.overlayPermissionAppOpsCommand
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class RootPermissionCommandTest {
    @Test fun argumentsKeepNestedClassesLiteralAndDoNotAllowShellSyntax() {
        val list = "other/.Outer\$Reader:com.gameocr.app.debug/com.gameocr.app.trigger.GameOcrAccessibilityService"
        assertEquals(
            "'settings' '--user' '10' 'put' 'secure' 'enabled_accessibility_services' '$list'",
            rootPermissionLine(accessibilitySettingsCommand(10, list)),
        )
        assertNotNull(rootPermissionLine(overlayPermissionAppOpsCommand("com.gameocr.app.debug", "10")))
        for (bad in listOf("pkg/.A\nbad", "a/.B;bad", "a/.Bad'", "a/.B bad", "a/.B|bad", "a/.B\$(bad)")) {
            assertNull(rootPermissionLine(accessibilitySettingsCommand(0, bad)))
        }
    }

    @Test fun resultConsumesOnlyItsOwnFrameEvenOnFailure() {
        val stream = ("other/.阅读器\n__ST_RC=0\n" +
            "ignored\n__ST_RC=1\n" +
            "unexpected\nsecond line\n__ST_RC=0\n" +
            "__ST_RC=0\nIMAGE").byteInputStream()
        assertEquals("other/.阅读器", readRootCommandResult(stream))
        assertNull(readRootCommandResult(stream))
        assertNull(readRootCommandResult(stream))
        assertEquals("", readRootCommandResult(stream))
        assertEquals("IMAGE", stream.readBytes().toString(Charsets.UTF_8))
    }

    @Test fun partialOutputIsNeverTreatedAsAnEmptyList() {
        assertNull(readRootCommandResult("__ST_RC=0\n".byteInputStream(), requireOutput = true))
        assertEquals("", readRootCommandResult("\n__ST_RC=0\n".byteInputStream(), requireOutput = true))
        assertNull(readRootCommandResult("other/.A\n".byteInputStream()))
        assertNull(readRootCommandResult("other/.A\n__ST_RC=0".byteInputStream()))
        assertEquals("null", readRootCommandResult("null\n__ST_RC=0\n".byteInputStream()))
    }

    @Test(expected = IOException::class)
    fun oversizedResponsesCannotTruncateTheServiceList() {
        readRootCommandResult(("a".repeat(65_537) + "\n__ST_RC=0\n").byteInputStream())
    }
}
