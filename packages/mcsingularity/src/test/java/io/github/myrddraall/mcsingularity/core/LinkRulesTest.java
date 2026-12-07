package io.github.myrddraall.mcsingularity.core;

import static io.github.myrddraall.mcsingularity.core.PadMode.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LinkRulesTest {
    private static final LinkRules.Costs COSTS = new LinkRules.Costs(1, 120, 40, 1.35, 0.25);

    @Test
    void resolvesLinkModes() {
        assertEquals(LinkMode.ENTITY_TWOWAY, LinkRules.resolve(ENTITY, ENTITY));
        assertEquals(LinkMode.ENTITY_ONEWAY_TO_B, LinkRules.resolve(ENTITY, RECEIVE_ONLY));
        assertEquals(LinkMode.ENTITY_ONEWAY_TO_A, LinkRules.resolve(RECEIVE_ONLY, ENTITY));
        assertEquals(LinkMode.NONE, LinkRules.resolve(RECEIVE_ONLY, RECEIVE_ONLY));
        assertEquals(LinkMode.SPATIAL_TWOWAY, LinkRules.resolve(SPATIAL, SPATIAL));
        assertEquals(LinkMode.ENTITY_TWOWAY, LinkRules.resolve(SPATIAL, ENTITY));
    }

    private static long curve(int perBlock, int range) {
        return Math.round(perBlock * Math.pow(range * range * range, 1.35));
    }

    @Test
    void costsGrowFasterThanTheVolume() {
        assertEquals(161, curve(120, 1) + curve(40, 1) + curve(1, 1));
        assertEquals(1_178_984, curve(120, 9) + curve(40, 9) + curve(1, 9), 2);
        assertTrue(curve(120, 9) / 729.0 > curve(120, 3) / 27.0, "per block rises with size");
    }

    @Test
    void scanCostIsTheScannersOwnArea() {
        assertEquals(curve(1, 3), LinkRules.scanCost(COSTS, 3, 0));
        assertEquals(Math.round(Math.pow(27, 1.35) * 2), LinkRules.scanCost(COSTS, 3, 4)); // 4 cards: x2
    }

    @Test
    void oneWaySenderPaysSendReceiverPaysReceiveOnTheSendersVolume() {
        assertArrayEquals(new long[] { curve(120, 3), curve(40, 3) },
                LinkRules.transferCosts(COSTS, 3, 0, true, 1, 0, false));
        assertArrayEquals(new long[] { curve(40, 1), curve(120, 1) },
                LinkRules.transferCosts(COSTS, 3, 0, false, 1, 0, true));
    }

    @Test
    void swapWithBothSidesFindingSomethingPaysSendAndReceiveOnBoth() {
        assertArrayEquals(new long[] { curve(120, 1) + curve(40, 2), curve(120, 2) + curve(40, 1) },
                LinkRules.transferCosts(COSTS, 1, 0, true, 2, 0, true));
    }

    @Test
    void accelerationCardsRaiseTheirOwnSendNotTheReceive() {
        // A has 2 cards: +50% on its send; B's receive is unchanged.
        assertArrayEquals(new long[] { 180, 40 }, LinkRules.transferCosts(COSTS, 1, 2, true, 1, 0, false));
    }

    @Test
    void energyCardsRaiseTheChargeRate() {
        assertEquals(600.0, LinkRules.chargeRate(200, 4, 0.5), 1e-9);
        assertEquals(200.0, LinkRules.chargeRate(200, 0, 0.5), 1e-9);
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
