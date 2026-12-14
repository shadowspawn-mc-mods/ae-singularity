package io.github.myrddraall.aesingularity.core;

import static io.github.myrddraall.aesingularity.core.PadMode.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LinkRulesTest {
    private static final LinkRules.Costs COSTS = new LinkRules.Costs(1, 120, 40, 1.35, 0.25, 0.15);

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
        assertEquals(curve(1, 3), LinkRules.scanCost(COSTS, side(3, 0, 0)));
        assertEquals(Math.round(Math.pow(27, 1.35) * 2), LinkRules.scanCost(COSTS, side(3, 4, 0))); // 4 cards: x2
    }

    @Test
    void oneWaySenderPaysSendReceiverPaysReceiveOnTheSendersVolume() {
        assertArrayEquals(new long[] { curve(120, 3), curve(40, 3) },
                LinkRules.transferCosts(COSTS, side(3, 0, 0), true, side(1, 0, 0), false));
        assertArrayEquals(new long[] { curve(40, 1), curve(120, 1) },
                LinkRules.transferCosts(COSTS, side(3, 0, 0), false, side(1, 0, 0), true));
    }

    @Test
    void swapWithBothSidesFindingSomethingPaysSendAndReceiveOnBoth() {
        assertArrayEquals(new long[] { curve(120, 1) + curve(40, 2), curve(120, 2) + curve(40, 1) },
                LinkRules.transferCosts(COSTS, side(1, 0, 0), true, side(2, 0, 0), true));
    }

    @Test
    void accelerationCardsRaiseTheirOwnSendNotTheReceive() {
        // A has 2 cards: +50% on its send; B's receive is unchanged.
        assertArrayEquals(new long[] { 180, 40 }, LinkRules.transferCosts(COSTS, side(1, 2, 0), true, side(1, 0, 0), false));
    }

    @Test
    void energyCardsCutEverythingTheirPadPays() {
        // B has 4 Energy Cards (60% off): its receive drops, A's send does not.
        assertArrayEquals(new long[] { 120, 16 }, LinkRules.transferCosts(COSTS, side(1, 0, 0), true, side(1, 0, 4), false));
        assertEquals(Math.round(Math.pow(27, 1.35) * 0.4), LinkRules.scanCost(COSTS, side(3, 0, 4)));
        assertEquals(0, LinkRules.energyFactor(10, 0.15));
    }

    @Test
    void equalDistributionChargesOneMoreCellEach() {
        assertEquals(0, LinkRules.parallelCells(0, 3));
        assertEquals(1, LinkRules.parallelCells(4, 0));
        assertEquals(3, LinkRules.parallelCells(4, 2));
        assertEquals(4, LinkRules.parallelCells(4, 9));
    }

    private static LinkRules.Side side(int range, int accelerationCards, int energyCards) {
        return new LinkRules.Side(range, accelerationCards, energyCards);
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

    @Test
    void cardChangesAddUp() {
        // 4 Acceleration (+100%) and 2 Energy (-30%): 1 + 1.0 - 0.3 = 170%, as the tooltip shows it.
        assertArrayEquals(new long[] { 204, 40 }, LinkRules.transferCosts(COSTS, side(1, 4, 2), true, side(1, 0, 0), false));
    }

    @Test
    void swapCostIsPerBlockOverTheCubeWithCards() {
        // 3x3x3 at exponent 1: 27 blocks x 100 = 2700; 4 Acceleration and 2 Energy make it 170%.
        var linear = new LinkRules.Costs(1, 1, 1, 1.0, 0.25, 0.15);
        assertEquals(2700, LinkRules.swapCost(linear, 100, side(3, 0, 0), 3));
        assertEquals(4590, LinkRules.swapCost(linear, 100, side(3, 4, 2), 3));
        // The cube given is used, not the pad's own range: a range-5 pad swapping a 1x1x1 cube.
        assertEquals(100, LinkRules.swapCost(linear, 100, side(5, 0, 0), 1));
    }

    @Test
    void shipInterferenceIsLookedUpOnlyWhenItMatters() {
        // A swap could start and nothing is known to be in the way: look now, so the swap never runs blind.
        assertTrue(LinkRules.recheckShipInterference(true, false, 7));
        // Known to be blocked, or not ready: only once a second, however long that lasts.
        for (long t = 1; t < LinkRules.SHIP_INTERFERENCE_RECHECK; t++) {
            assertFalse(LinkRules.recheckShipInterference(true, true, t), "blocked, tick " + t);
            assertFalse(LinkRules.recheckShipInterference(false, false, t), "not ready, tick " + t);
        }
        assertTrue(LinkRules.recheckShipInterference(false, false, LinkRules.SHIP_INTERFERENCE_RECHECK * 3));
        assertTrue(LinkRules.recheckShipInterference(true, true, LinkRules.SHIP_INTERFERENCE_RECHECK * 3));
    }
}
