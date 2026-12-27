public record Trade(
    long buyOrderId,
    long sellOrderId,
    String symbol,
    long executionPriceTicks,
    long quantity,
    long executedAtNanos
) {}
