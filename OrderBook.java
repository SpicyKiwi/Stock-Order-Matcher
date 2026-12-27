import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public class OrderBook {
    private final String symbol;
    private final PriorityQueue<Order> bids = new PriorityQueue<>(Order.BID_COMPARATOR);
    private final PriorityQueue<Order> asks = new PriorityQueue<>(Order.ASK_COMPARATOR);
    private final Map<Long, Order> orderIndex = new HashMap<>();

    public OrderBook(String symbol) {
        this.symbol = symbol;
    }

    public List<Trade> processOrder(Order incoming) {
        List<Trade> trades = new ArrayList<>();

        if (incoming.getSide() == Order.Side.BUY) {
            matchBuy(incoming, trades);
            if (incoming.getRemainingQty() > 0) {
                bids.offer(incoming);
                orderIndex.put(incoming.getOrderId(), incoming);
            }
        } else {
            matchSell(incoming, trades);
            if (incoming.getRemainingQty() > 0) {
                asks.offer(incoming);
                orderIndex.put(incoming.getOrderId(), incoming);
            }
        }
        return trades;
    }

    public boolean cancelOrder(long orderId) {
        Order order = orderIndex.remove(orderId);
        if (order == null || order.isCanceled() || order.getRemainingQty() == 0) {
            return false;
        }
        order.cancel();
        return true;
    }

    private void matchBuy(Order buy, List<Trade> trades) {
        while (buy.getRemainingQty() > 0 && !asks.isEmpty()) {
            Order bestAsk = asks.peek();
            if (bestAsk.isCanceled()) {
                asks.poll(); // Lazy delete on tombstoned order
                continue;
            }
            if (buy.getPriceTicks() < bestAsk.getPriceTicks()) {
                break; // No price overlap
            }

            long fillQty = Math.min(buy.getRemainingQty(), bestAsk.getRemainingQty());
            buy.fill(fillQty);
            bestAsk.fill(fillQty);

            trades.add(new Trade(
                buy.getOrderId(), bestAsk.getOrderId(), symbol,
                bestAsk.getPriceTicks(), fillQty, System.nanoTime()
            ));

            if (bestAsk.getRemainingQty() == 0) {
                asks.poll();
                orderIndex.remove(bestAsk.getOrderId());
            }
        }
    }

    private void matchSell(Order sell, List<Trade> trades) {
        while (sell.getRemainingQty() > 0 && !bids.isEmpty()) {
            Order bestBid = bids.peek();
            if (bestBid.isCanceled()) {
                bids.poll();
                continue;
            }
            if (sell.getPriceTicks() > bestBid.getPriceTicks()) {
                break; // No price overlap
            }

            long fillQty = Math.min(sell.getRemainingQty(), bestBid.getRemainingQty());
            sell.fill(fillQty);
            bestBid.fill(fillQty);

            trades.add(new Trade(
                bestBid.getOrderId(), sell.getOrderId(), symbol,
                bestBid.getPriceTicks(), fillQty, System.nanoTime()
            ));

            if (bestBid.getRemainingQty() == 0) {
                bids.poll();
                orderIndex.remove(bestBid.getOrderId());
            }
        }
    }
}
