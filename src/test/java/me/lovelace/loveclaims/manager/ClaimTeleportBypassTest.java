package me.lovelace.loveclaims.manager;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaimTeleportBypassTest {

    @Test
    void adminBypassSkipsWaitEvenWhenPermissionPathIsOff() {
        assertTrue(ClaimTeleport.skipsWait(true, false, false));
    }

    @Test
    void withoutAdminBypassThePermissionNeedsTheConfigOptIn() {
        assertFalse(ClaimTeleport.skipsWait(false, false, true));
        assertFalse(ClaimTeleport.skipsWait(false, true, false));
        assertTrue(ClaimTeleport.skipsWait(false, true, true));
    }

    @Test
    void ordinaryPlayerWaits() {
        assertFalse(ClaimTeleport.skipsWait(false, false, false));
    }
}
