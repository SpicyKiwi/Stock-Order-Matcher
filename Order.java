import java.util.Comparator;

public class Order {
    public enum Side { BUY, SELL }

    private final long orderId;
    private final String symbol;
    private final Side side;
    private final long priceTicks;
    private long remainingQty;
    private final long timestampNanos;
    private boolean canceled = false;

    public Order(long orderId, String symbol, Side side, long priceTicks, long quantity) {
        this.orderId = orderId;
        this.symbol = symbol;
        this.side = side;
        this.priceTicks = priceTicks;
        this.remainingQty = quantity;
        this.timestampNanos = System.nanoTime();
    }

    public long getOrderId() { return orderId; }
    public String getSymbol() { return symbol; }
    public Side getSide() { return side; }
    public long getPriceTicks() { return priceTicks; }
    public long getRemainingQty() { return remainingQty; }
    public long getTimestampNanos() { return timestampNanos; }
    public boolean isCanceled() { return canceled; }

    public void fill(long qty) {
        this.remainingQty -= qty;
    }

    public void cancel() {
        this.canceled = true;
    }

    // Highest price first; tie-break by oldest timestamp
    public static final Comparator<Order> BID_COMPARATOR = Comparator
            .comparingLong(Order::getPriceTicks).reversed()
            .thenComparingLong(Order::getTimestampNanos);

    // Lowest price first; tie-break by oldest timestamp
    public static final Comparator<Order> ASK_COMPARATOR = Comparator
            .comparingLong(Order::getPriceTicks)
            .thenComparingLong(Order::getTimestampNanos);
}
