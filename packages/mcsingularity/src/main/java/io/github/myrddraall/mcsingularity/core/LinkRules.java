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

    /** Acceleration-card surcharge: {@code 1 + cards * increasePerCard}. */
    public static double speedFactor(int accelerationCards, double increasePerCard) {
        return 1 + Math.max(0, accelerationCards) * increasePerCard;
    }

    /**
     * {@code perBlock × volume^exponent × surcharge}, rounded; volume is {@code range³}. Grows faster
     * than the volume for an exponent above 1, as AE2 spatial does without pylons.
     */
    public static long cost(int perBlock, int range, double exponent, double surcharge) {
        double volume = (double) range * range * range;
        return Math.round(perBlock * Math.pow(volume, exponent) * surcharge);
    }

    /** What a pad pays for one scan of its own area; its Acceleration Cards raise it. */
    public static long scanCost(Costs costs, int range, int accelerationCards) {
        return cost(costs.scan(), range, costs.exponent(),
                speedFactor(accelerationCards, costs.speedIncreasePerCard()));
    }

    /**
     * What each pad pays for a teleport after their scans, {@code [a, b]}, scans not included.
     * A pad whose scan found something pays the send cost for its own area, raised by its
     * Acceleration Cards; a pad that gets arrivals pays the receive cost for the sender's area.
     * On a two-way swap where both scans found something, each pad pays both.
     */
    public static long[] transferCosts(Costs costs, int rangeA, int speedA, boolean aSends,
            int rangeB, int speedB, boolean bSends) {
        double inc = costs.speedIncreasePerCard();
        long a = 0;
        long b = 0;
        if (aSends) {
            a += cost(costs.send(), rangeA, costs.exponent(), speedFactor(speedA, inc));
            b += cost(costs.receive(), rangeA, costs.exponent(), 1);
        }
        if (bSends) {
            b += cost(costs.send(), rangeB, costs.exponent(), speedFactor(speedB, inc));
            a += cost(costs.receive(), rangeB, costs.exponent(), 1);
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

    /** AE per tick drawn from the grid: {@code rate * (1 + energyCards * boostPerCard)}. */
    public static double chargeRate(int rate, int energyCards, double boostPerCard) {
        return rate * (1 + Math.max(0, energyCards) * boostPerCard);
    }

    /**
     * AE per block for a scan, a send and receiving, the exponent on the volume, and the surcharge
     * per Acceleration Card on scans and sends.
     */
    public record Costs(int scan, int send, int receive, double exponent, double speedIncreasePerCard) {}
}
