package me.lovelace.loveclaims.gems;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CoreRecipeTest {

    @Test
    void upgradeRecipesNeedThePreviousTier() {
        assertEquals(List.of(), AnchorCores.requiredCores("core_craft_1"));
        assertEquals(List.of(1), AnchorCores.requiredCores("core_craft_2"));
        assertEquals(List.of(2), AnchorCores.requiredCores("core_craft_3"));
    }

    @Test
    void gridMustHoldExactlyTheRequiredCores() {
        assertTrue(AnchorCores.coresMatch(List.of(1), List.of(1)));
        assertFalse(AnchorCores.coresMatch(List.of(1), List.of()), "a plain copper ingot in the centre is not a core");
        assertFalse(AnchorCores.coresMatch(List.of(1), List.of(2)), "wrong tier");
        assertFalse(AnchorCores.coresMatch(List.of(1), List.of(1, 1)), "extra core");
        assertTrue(AnchorCores.coresMatch(List.of(), List.of()));
        assertTrue(AnchorCores.coresMatch(List.of(2, 1), List.of(1, 2)), "order does not matter");
    }

    @Test
    void coreIngredientTierIsParsed() {
        assertEquals(2, GemRegistry.coreTier("core:2"));
        assertEquals(3, GemRegistry.coreTier(" CORE: 3 "));
        assertEquals(0, GemRegistry.coreTier("core:9"));
        assertEquals(0, GemRegistry.coreTier("IRON_INGOT"));
        assertEquals(0, GemRegistry.coreTier(List.of("COPPER_INGOT")));
        assertEquals(0, GemRegistry.coreTier(null));
    }
}
