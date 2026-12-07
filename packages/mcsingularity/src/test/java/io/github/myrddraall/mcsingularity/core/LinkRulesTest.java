package io.github.myrddraall.mcsingularity.core;

import static io.github.myrddraall.mcsingularity.core.PadMode.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LinkRulesTest {
    private static final LinkRules.Costs COSTS = new LinkRules.Costs(2000, 500, 5000, 0.25);

    @Test
    void resolvesLinkModes() {
        assertEquals(LinkMode.ENTITY_TWOWAY, LinkRules.resolve(ENTITY, ENTITY));
        assertEquals(LinkMode.ENTITY_ONEWAY_TO_B, LinkRules.resolve(ENTITY, RECEIVE_ONLY));
        assertEquals(LinkMode.ENTITY_ONEWAY_TO_A, LinkRules.resolve(RECEIVE_ONLY, ENTITY));
        assertEquals(LinkMode.NONE, LinkRules.resolve(RECEIVE_ONLY, RECEIVE_ONLY));
        assertEquals(LinkMode.SPATIAL_TWOWAY, LinkRules.resolve(SPATIAL, SPATIAL));
        assertEquals(LinkMode.ENTITY_TWOWAY, LinkRules.resolve(SPATIAL, ENTITY));
    }

    @Test
    void oneWayCostUsesSenderVolume() {
        // A sends range 3 (27 blocks) to receive-only B.
        assertArrayEquals(new long[] { 2000L * 27, 500L * 27 },
                LinkRules.operationCost(LinkMode.ENTITY_ONEWAY_TO_B, 3, 1, 0, 0, COSTS));
    }

    @Test
    void energyCardsDiscountTheirOwnSide() {
        var cost = LinkRules.operationCost(LinkMode.ENTITY_TWOWAY, 1, 1, 2, 0, COSTS);
        assertArrayEquals(new long[] { 1000, 2000 }, cost);
        assertEquals(0, LinkRules.costFactor(5, 0.25));
    }

    @Test
    void cooldownReducesPerCardAndNeverHitsZero() {
        assertEquals(40, LinkRules.cooldown(40, 0, 0.2));
        assertEquals(24, LinkRules.cooldown(40, 2, 0.2));
        assertEquals(1, LinkRules.cooldown(40, 5, 0.2));
    }

    @Test
    void redstoneModes() {
        assertTrue(SendMode.PULSE.allows(false, true));
        assertFalse(SendMode.PULSE.allows(true, false));
        assertTrue(SendMode.LOW_SIGNAL.allows(false, false));
        assertFalse(ReceiveMode.HIGH_SIGNAL.allows(false, false));
        assertFalse(SendMode.NEVER.allows(true, true));
        assertFalse(ReceiveMode.NEVER.allows(true, true));
    }

    @Test
    void activities() {
        assertEquals(PadActivity.NEEDS_SIGNAL, SendMode.HIGH_SIGNAL.activity(false, false));
        assertEquals(PadActivity.SIGNAL_BLOCKS, ReceiveMode.LOW_SIGNAL.activity(true, false));
        assertEquals(PadActivity.PULSE_READY, SendMode.PULSE.activity(true, true));
        assertEquals(PadActivity.WAITING_PULSE, SendMode.PULSE.activity(true, false));
        assertEquals(PadActivity.NEVER, SendMode.NEVER.activity(false, false));
        assertEquals(PadActivity.ACTIVE, ReceiveMode.IGNORE.activity(false, false));
        assertEquals(PadActivity.ACTIVE, SendMode.SCAN_ON_PULSE.activity(false, true));
        assertEquals(PadActivity.WAITING_PULSE, ReceiveMode.PULSE.activity(true, false));
        assertEquals(PadActivity.PULSE_READY, ReceiveMode.PULSE.activity(false, true));
    }
}
