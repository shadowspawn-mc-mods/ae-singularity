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
     * Cost for each side of an operation, {@code [costA, costB]}.
     * Volume is the sender's range cubed, as in the old mod; spatial uses each side's own volume.
     */
    public static long[] operationCost(LinkMode mode, int rangeA, int rangeB, int energyCardsA, int energyCardsB,
            Costs costs) {
        long volA = (long) rangeA * rangeA * rangeA;
        long volB = (long) rangeB * rangeB * rangeB;
        double fa = costFactor(energyCardsA, costs.reductionPerCard());
        double fb = costFactor(energyCardsB, costs.reductionPerCard());
        return switch (mode) {
            case ENTITY_ONEWAY_TO_A -> new long[] {
                    Math.round(costs.receive() * volB * fa), Math.round(costs.send() * volB * fb) };
            case ENTITY_ONEWAY_TO_B -> new long[] {
                    Math.round(costs.send() * volA * fa), Math.round(costs.receive() * volA * fb) };
            case ENTITY_TWOWAY -> new long[] {
                    Math.round(costs.send() * volA * fa), Math.round(costs.send() * volB * fb) };
            case SPATIAL_TWOWAY -> new long[] {
                    Math.round(costs.spatialSwap() * volA * fa), Math.round(costs.spatialSwap() * volB * fb) };
            case NONE -> new long[] { 0, 0 };
        };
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

    public record Costs(int send, int receive, int spatialSwap, double reductionPerCard) {}
}
