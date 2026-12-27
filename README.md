# In-Memory Stock Order Matching Engine (Java)

A low-latency limit order matching engine built in plain Java (java.util.* and java.util.concurrent.*). Implements price-time priority First-In-First-Out matching, symbol-level thread sharding, and O(1) order cancellation via lazy delete.



### Key Design Decisions

- Price Value Type: All prices are stored as long ticks with each unit representing a penny. So $275.00 looks like 27_500L.

- Symbol-Level Sharding: Orders are deterministicially routed by Math.floorMod(symbol.hashCode(), shardCount) to dedicated single-threaded ExecutorService workers. Each OrderBook executes single-threaded with zero synchronized lock contention while allowing distinct symbols to match in parallel across CPU cores.

- Lazy Delete (O(1) for cancelling an order): Standard PriorityQueue.remove() requires an O(n) linear scan which will cause massive latency spikes during live production. Instead of deleting this way, orders are indexed into a HashMap and cancelling an order changes a flag which takes O(1) time. These flagged orders will then later be ignored when it comes time to match orders.

- Manually Trigger C2 JIT for Metrics: Runs 20k unrecorded orders as a warm up, so that the compiler converts the hot loops into machine code. Once this happens code execution will be much more predictable and closer in performance to that of a typical server. Recording latency metrics begins right after C2 Just In Time compilation activates and runs 100k orders.



### Metrics

##### 100k Orders
##### 10 Symbols
##### 77,818 Trades actually executed (Completely filled by a counter party)
##### 50% of orders - E2E Latency: ~1.02 ms
##### 95% of orders - E2E Latency: ~5.79 ms
##### 99% of orders - E2E Latency: ~7.49 ms

*Note: End-to-end latency includes full async queue wait time and matching execution for 100,000 orders split between 4 worker shards.*



### How to Run *(Enter in Terminal)*

Compile all classes: [`javac *.java`]

Run Unit Tests: [`java OrderBookTest`]

Run 100k Order ms Latency Test: [`java Main`]
