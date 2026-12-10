package me.lovelace.loveclaims.gems;

import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.api.LoveClaimsAPI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.*;

class BasicGemApiTest {
    @BeforeEach
    void setup() {
        MockBukkit.mock().addSimpleWorld("world");
        MockBukkit.createMockPlugin("LoveCore");
        assertTrue(MockBukkit.load(LoveClaims.class).isEnabled());
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void offersOnlyBasicGems() {
        var ids = LoveClaimsAPI.getInstance().getBasicGemIds();
        assertTrue(ids.containsAll(java.util.List.of("domain", "demos", "ceres", "vita")), ids.toString());
        assertFalse(ids.contains("modified_domain"));
        assertFalse(ids.contains("imperium_domain"));
    }

    @Test
    void createsBasicGemButRefusesOthers() {
        var api = LoveClaimsAPI.getInstance();
        var stack = api.createBasicGem("DEMOS", 2);
        assertNotNull(stack);
        assertEquals(2, stack.getAmount());
        assertNull(api.createBasicGem("imperium_domain", 1));
        assertNull(api.createBasicGem("nope", 1));
        assertNull(api.createBasicGem(null, 1));
    }
}
