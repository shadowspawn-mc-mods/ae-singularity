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

    /** Energy-card discount: {@code max(0, 1 - cards * discountPerCard)}. */
    public static double energyFactor(int energyCards, double discountPerCard) {
        return Math.max(0, 1 - Math.max(0, energyCards) * discountPerCard);
    }

    /**
     * {@code perBlock × volume^exponent × factor}, rounded; volume is {@code range³}. Grows faster
     * than the volume for an exponent above 1, as AE2 spatial does without pylons.
     */
    public static long cost(int perBlock, int range, double exponent, double factor) {
        double volume = (double) range * range * range;
        return Math.round(perBlock * Math.pow(volume, exponent) * factor);
    }

    /** What a pad pays for one scan of its own area: raised by its Acceleration Cards, cut by its Energy Cards. */
    public static long scanCost(Costs costs, Side pad) {
        return cost(costs.scan(), pad.range(), costs.exponent(), costs.sending(pad));
    }

    /**
     * What a pad pays for a spatial swap of a cube of side {@code range} (the smaller pad's):
     * {@code perBlock} from the config, raised by its Acceleration Cards, cut by its Energy Cards.
     */
    public static long swapCost(Costs costs, int perBlock, Side pad, int range) {
        return cost(perBlock, range, costs.exponent(), costs.sending(pad));
    }

    /**
     * What each pad pays for a teleport after their scans, {@code [a, b]}, scans not included.
     * A pad whose scan found something pays the send cost for its own area (raised by its
     * Acceleration Cards); a pad that gets arrivals pays the receive cost for the sender's area.
     * Each pad's Energy Cards cut what it pays. On a two-way swap where both scans found
     * something, each pad pays both.
     */
    public static long[] transferCosts(Costs costs, Side a, boolean aSends, Side b, boolean bSends) {
        long ca = 0;
        long cb = 0;
        if (aSends) {
            ca += cost(costs.send(), a.range(), costs.exponent(), costs.sending(a));
            cb += cost(costs.receive(), a.range(), costs.exponent(), costs.energy(b));
        }
        if (bSends) {
            cb += cost(costs.send(), b.range(), costs.exponent(), costs.sending(b));
            ca += cost(costs.receive(), b.range(), costs.exponent(), costs.energy(a));
        }
        return new long[] { ca, cb };
    }

    /**
     * Cells charging at once: one, plus one per Equal Distribution Card, up to the cells present.
     */
    public static int parallelCells(int cells, int equalDistributionCards) {
        if (cells <= 0) {
            return 0;
        }
        return Math.min(cells, 1 + Math.max(0, equalDistributionCards));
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

    /** How often a spatial pair with a pad on a ship looks again for interference while it cannot swap, in ticks. */
    public static final int SHIP_INTERFERENCE_RECHECK = 20;

    /**
     * Whether a spatial pair with a pad on a ship should look up its interference this tick (each of its cells is
     * found across grids, which is too slow for every tick): when a swap could start and the pair is not known to be
     * blocked, and otherwise once every {@link #SHIP_INTERFERENCE_RECHECK} ticks, so the status follows the ship.
     *
     * @param ready   either pad is ready to send
     * @param blocked the pair showed interference last time
     */
    public static boolean recheckShipInterference(boolean ready, boolean blocked, long gameTime) {
        return ready && !blocked || gameTime % SHIP_INTERFERENCE_RECHECK == 0;
    }

    /** A pad's size and the cards that change its costs. */
    public record Side(int range, int accelerationCards, int energyCards) {}

    /**
     * AE per block for a scan, a send and receiving, the exponent on the volume, the surcharge per
     * Acceleration Card (scans and sends) and the discount per Energy Card (everything a pad pays).
     */
    public record Costs(int scan, int send, int receive, double exponent, double speedIncreasePerCard,
            double energyDiscountPerCard) {
        double speed(Side pad) {
            return speedFactor(pad.accelerationCards(), speedIncreasePerCard);
        }

        double energy(Side pad) {
            return energyFactor(pad.energyCards(), energyDiscountPerCard);
        }

        /** Scan and send: the card changes add up, e.g. 4 Acceleration (+100%) and 2 Energy (-30%) = 170%. */
        double sending(Side pad) {
            return Math.max(0, speed(pad) - 1 + energy(pad));
        }
    }
}
