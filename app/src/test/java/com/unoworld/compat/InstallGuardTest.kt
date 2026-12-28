package com.unoworld.compat

import org.junit.Assert.*
import org.junit.Test

class InstallGuardTest {
    @Test fun onlyOurTargetIsBlockedWhetherTheCallerWasBrowserOrApp() {
        val name = "com.unoworld.compat"
        assertTrue(blocksAnotherInstall(name, name, active = true, committed = false))
        assertTrue(blocksAnotherInstall(name, name, active = false, committed = true))
        assertFalse(blocksAnotherInstall(name, name, active = false, committed = false))
        assertFalse(blocksAnotherInstall(name, null, active = true, committed = true))
        assertFalse(blocksAnotherInstall(name, "other", active = true, committed = true))
    }
    @Test fun slowButActiveInstallIsNeverCancelled() {
        val guard = InstallProgress()
        assertFalse(guard.observe(8, .4f, true, 0))
        assertTrue(guard.observe(8, .4f, true, 7_200_000))
        assertFalse(guard.mayCancel(8,.4f,true,7_200_000))
        assertFalse(guard.mayCancel(8,.4f,false,7_200_000))
        assertFalse(guard.observe(8, .5f, true, 7_200_100))
    }
    @Test fun idleRequestMustRemainInactiveAndBeTheExactSameSession() {
        val guard = InstallProgress()
        assertFalse(guard.observe(11,.81f,false,0))
        assertFalse(guard.mayCancel(11,.81f,false,STALL_MS-1))
        assertTrue(guard.observe(11,.81f,false,STALL_MS))
        assertTrue(guard.mayCancel(11,.81f,false,STALL_MS))
        assertFalse(guard.mayCancel(11,.82f,false,STALL_MS))
        assertFalse(guard.mayCancel(11,.81f,true,STALL_MS))
        assertFalse(guard.mayCancel(12,.81f,false,STALL_MS))
        assertFalse(guard.observe(11,.82f,false,STALL_MS+1))
        assertFalse(guard.mayCancel(11,.82f,false,STALL_MS+1))
        guard.observe(11,.82f,true,STALL_MS+40_000)
        guard.observe(11,.82f,false,STALL_MS*2+1)
        assertFalse(guard.mayCancel(11,.82f,false,STALL_MS*2+2))
        guard.observe(11,null,null,STALL_MS*4)
        assertFalse(guard.mayCancel(11,.82f,false,STALL_MS*4))
    }
}
