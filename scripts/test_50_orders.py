"""
Task 6: Fire 50 accepted orders at the exact same moment and summarize results.
Uses only Python standard library (no pip install needed).

Usage:
    python scripts/test_50_orders.py
    python scripts/test_50_orders.py http://localhost:8080 50
"""

from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
import json
import sys
import threading
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

BASE_URL = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "http://localhost:8080"
ORDER_COUNT = int(sys.argv[2]) if len(sys.argv) > 2 else 50
RUN_TAG = int(time.time())


def http_json(method: str, path: str, payload: dict | None = None, timeout: int = 60):
    url = f"{BASE_URL}{path}"
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    headers = {"Content-Type": "application/json"} if data is not None else {}
    req = Request(url, data=data, headers=headers, method=method)
    try:
        with urlopen(req, timeout=timeout) as resp:
            body = resp.read().decode("utf-8")
            return resp.status, (json.loads(body) if body else {})
    except HTTPError as err:
        body = err.read().decode("utf-8")
        try:
            parsed = json.loads(body)
        except json.JSONDecodeError:
            parsed = {"raw": body}
        return err.code, parsed
    except URLError as err:
        return 0, {"error": str(err.reason)}


def create_and_pay_order(index: int) -> int:
    place_status, place_body = http_json(
        "POST",
        "/customers/1/orders",
        {
            "restaurantId": 1,
            "deliveryAddress": f"Load Test #{index}, Bengaluru",
            "deliveryLatitude": 12.9750,
            "deliveryLongitude": 77.6050,
            "items": [{"menuItemId": 1, "quantity": 1}],
        },
    )
    if place_status != 201:
        raise RuntimeError(f"Place order #{index} failed ({place_status}): {place_body}")

    order_id = place_body["orderId"]
    pay_status, pay_body = http_json(
        "POST",
        f"/customers/1/orders/{order_id}/pay",
        {
            "simulate": "SUCCESS",
            "idempotencyKey": f"loadtest-{RUN_TAG}-{order_id}",
        },
    )
    if pay_status != 200:
        raise RuntimeError(f"Pay order #{order_id} failed ({pay_status}): {pay_body}")

    return order_id


def accept_at_barrier(order_id: int, barrier: threading.Barrier):
    barrier.wait()
    start = time.perf_counter()
    status, body = http_json("PUT", f"/restaurants/1/orders/{order_id}/accept")
    elapsed_ms = (time.perf_counter() - start) * 1000
    return order_id, status, body, elapsed_ms


def main():
    print(f"Creating and paying {ORDER_COUNT} orders against {BASE_URL}...")
    order_ids = [create_and_pay_order(i) for i in range(1, ORDER_COUNT + 1)]
    print(f"Created & paid {len(order_ids)} orders (IDs {min(order_ids)}..{max(order_ids)}).")

    barrier = threading.Barrier(len(order_ids))
    print(f"Firing all {len(order_ids)} /accept calls simultaneously...")
    t0 = time.perf_counter()

    results = []
    with ThreadPoolExecutor(max_workers=len(order_ids)) as pool:
        futures = [pool.submit(accept_at_barrier, oid, barrier) for oid in order_ids]
        for fut in as_completed(futures):
            results.append(fut.result())

    total_s = time.perf_counter() - t0
    status_counts = Counter(r[1] for r in results)
    assignment_counts = Counter(
        r[2].get("riderAssignmentStatus", "UNKNOWN") for r in results if r[1] == 200
    )
    failures = [r for r in results if r[1] != 200]
    latencies = sorted(r[3] for r in results)

    print("\n=== RESULTS ===")
    print(f"Total burst time : {total_s:.2f}s")
    print(f"HTTP statuses    : {dict(status_counts)}")
    print(f"Assignment states: {dict(assignment_counts)}")
    print(f"Median latency   : {latencies[len(latencies) // 2]:.0f} ms")
    print(f"Max latency      : {latencies[-1]:.0f} ms")

    if failures:
        print(f"\n=== FAILURES ({len(failures)}) ===")
        for order_id, status, body, elapsed_ms in sorted(failures):
            print(f"  Order {order_id}: HTTP {status} ({elapsed_ms:.0f} ms) -> {body}")
    else:
        print("\nZero failures! All orders accepted cleanly.")

    print(
        f"""
=== MYSQL CHECK (order IDs {min(order_ids)}..{max(order_ids)}) ===
-- 1. Must be 0 rows (no rider with 2+ active orders):
SELECT rider_id, COUNT(*) FROM orders
WHERE rider_id IS NOT NULL AND status IN ('ACCEPTED', 'READY_FOR_PICKUP', 'PICKED_UP')
GROUP BY rider_id HAVING COUNT(*) > 1;

-- 2. Must be 0 rows (no rider with 2+ PENDING offers):
SELECT rider_id, COUNT(*) FROM rider_requests
WHERE status = 'PENDING' GROUP BY rider_id HAVING COUNT(*) > 1;

-- 3. Must be 0 rows (no order with 2+ PENDING offers):
SELECT order_id, COUNT(*) FROM rider_requests
WHERE status = 'PENDING' GROUP BY order_id HAVING COUNT(*) > 1;

-- 4. All {ORDER_COUNT} orders from this run accounted for:
SELECT
  CASE
    WHEN o.rider_id IS NOT NULL THEN 'ASSIGNED'
    WHEN EXISTS (SELECT 1 FROM rider_requests rr WHERE rr.order_id = o.id AND rr.status = 'PENDING') THEN 'OFFERED'
    ELSE 'WAITING_FOR_RIDER'
  END AS state,
  COUNT(*) AS order_count
FROM orders o
WHERE o.id IN ({",".join(map(str, sorted(order_ids)))})
GROUP BY state;
"""
    )


if __name__ == "__main__":
    main()
