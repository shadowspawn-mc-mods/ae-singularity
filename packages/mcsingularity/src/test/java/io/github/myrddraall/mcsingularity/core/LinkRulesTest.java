package io.github.myrddraall.mcsingularity.core;

import static io.github.myrddraall.mcsingularity.core.PadMode.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LinkRulesTest {
    private static final LinkRules.Costs COSTS = new LinkRules.Costs(10, 2000, 500, 0.25);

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
    void scanCostIsPerBlockOfTheScannersArea() {
        assertEquals(10L * 27, LinkRules.scanCost(COSTS, 3, 0));
        assertEquals(10L * 27 / 2, LinkRules.scanCost(COSTS, 3, 2));
    }

    @Test
    void oneWaySenderPaysSendReceiverPaysReceiveOnTheSendersVolume() {
        // A sends range 3 (27 blocks) to B (range 1).
        assertArrayEquals(new long[] { 2000L * 27, 500L * 27 },
                LinkRules.transferCosts(COSTS, 3, 0, true, 1, 0, false));
        assertArrayEquals(new long[] { 500L, 2000L },
                LinkRules.transferCosts(COSTS, 3, 0, false, 1, 0, true));
    }

    @Test
    void swapWithBothSidesFindingSomethingPaysSendAndReceiveOnBoth() {
        // A range 1, B range 2 (8 blocks): each pays its own send and receives the other's volume.
        assertArrayEquals(new long[] { 2000L + 500L * 8, 2000L * 8 + 500L },
                LinkRules.transferCosts(COSTS, 1, 0, true, 2, 0, true));
    }

    @Test
    void energyCardsDiscountTheirOwnSide() {
        // A has 2 cards (half price): its send halves, B's receive does not.
        assertArrayEquals(new long[] { 1000, 500 }, LinkRules.transferCosts(COSTS, 1, 2, true, 1, 0, false));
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
