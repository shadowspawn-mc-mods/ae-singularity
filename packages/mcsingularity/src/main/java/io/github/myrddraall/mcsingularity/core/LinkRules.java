package io.github.myrddraall.mcsingularity.core;

/**
 * Link mode, energy cost and cooldown rules, ported from mc-ae-quantum.
 */
public final class LinkRules {
    private LinkRules() {}

    public static LinkMode resolve(PadMode a, PadMode b) {
        if (a.swapsSpace && b.swapsSpace) {
            return LinkMode.SPATIAL_TWOWAY;
        }
        if (a.sendsEntities && b.receivesEntities && b.sendsEntities && a.receivesEntities) {
            return LinkMode.ENTITY_TWOWAY;
        }
        if (a.sendsEntities && b.receivesEntities) {
            return LinkMode.ENTITY_ONEWAY_TO_B;
        }
        if (b.sendsEntities && a.receivesEntities) {
            return LinkMode.ENTITY_ONEWAY_TO_A;
        }
        return LinkMode.NONE;
    }

    /** Energy-card discount: {@code max(0, 1 - cards * reductionPerCard)}. */
    public static double costFactor(int energyCards, double reductionPerCard) {
        return Math.max(0, 1 - energyCards * reductionPerCard);
    }

    /**
     * {@code perBlock × range³ × energy-card discount}, rounded. Every cost is per block of the
     * volume involved: a pad's own area for its scan and its send, the sender's area for receiving.
     */
    public static long cost(int perBlock, int range, int energyCards, double reductionPerCard) {
        long volume = (long) range * range * range;
        return Math.round(perBlock * volume * costFactor(energyCards, reductionPerCard));
    }

    /** What a pad pays for one scan of its own area. */
    public static long scanCost(Costs costs, int range, int energyCards) {
        return cost(costs.scan(), range, energyCards, costs.reductionPerCard());
    }

    /**
     * What each pad pays for a teleport after their scans, {@code [a, b]}, scans not included.
     * A pad whose scan found something pays the send cost for its own area; a pad that gets
     * arrivals pays the receive cost for the sender's area. On a two-way swap where both scans
     * found something, each pad pays both.
     */
    public static long[] transferCosts(Costs costs, int rangeA, int cardsA, boolean aSends,
            int rangeB, int cardsB, boolean bSends) {
        double r = costs.reductionPerCard();
        long a = 0;
        long b = 0;
        if (aSends) {
            a += cost(costs.send(), rangeA, cardsA, r);
            b += cost(costs.receive(), rangeA, cardsB, r);
        }
        if (bSends) {
            b += cost(costs.send(), rangeB, cardsB, r);
            a += cost(costs.receive(), rangeB, cardsA, r);
        }
        return new long[] { a, b };
    }

    /**
     * Cooldown in ticks after an operation: {@code max(1, round(base * max(0, 1 - cards * reduction)))}.
     * <p>
     * The old mod multiplied the reduction by range cubed, which drove any cooldown to 1 tick with a
     * single card on a range-3 pad. This applies the per-card reduction once.
     */
    public static int cooldown(int base, int accelerationCards, double reductionPerCard) {
        double factor = Math.max(0, 1 - accelerationCards * reductionPerCard);
        return Math.max(1, (int) Math.round(base * factor));
    }

    /** AE per tick drawn from the grid: {@code rate * (1 + cards * reduction)}, as in the old mod. */
    public static double chargeRate(int rate, int accelerationCards, double reductionPerCard) {
        return rate * (1 + accelerationCards * reductionPerCard);
    }

    /** AE per block of volume for a scan, a send and receiving; Energy Cards discount each. */
    public record Costs(int scan, int send, int receive, double reductionPerCard) {}
}
