# Food Delivery Backend

A Spring Boot REST API backend for a food delivery platform featuring server-side order pricing, idempotent payment processing (with simulated success, failure, and late-payment handling), a validated order state machine, restaurant order management, and concurrency-safe nearest-rider assignment using MySQL 8.0+.

> **Note:** This README covers the Spring Boot backend service in `food-delivery-backend/`.

---

## Table of Contents

- [Tech Stack](#tech-stack)
- [Features](#features)
- [Project Structure](#project-structure)
- [Prerequisites](#prerequisites)
- [Configuration & Setup](#configuration--setup)
- [Running the Application](#running-the-application)
- [Running Tests](#running-tests)
- [Order Lifecycle & State Machine](#order-lifecycle--state-machine)
- [Pricing Calculation](#pricing-calculation)
- [Rider Assignment Algorithm](#rider-assignment-algorithm)
- [Error Handling](#error-handling)
- [API Reference](#api-reference)
  - [1. Place Order](#1-place-order)
  - [2. Pay Order](#2-pay-order)
  - [3. Get Order Status (Customer)](#3-get-order-status-customer)
  - [4. Get Placed Orders (Restaurant)](#4-get-placed-orders-restaurant)
  - [5. Accept Order (Restaurant)](#5-accept-order-restaurant)
  - [6. Reject Order (Restaurant)](#6-reject-order-restaurant)
  - [7. Mark Order Ready (Restaurant)](#7-mark-order-ready-restaurant)
  - [8. Update Rider Status](#8-update-rider-status)
  - [9. Get Pending Rider Requests](#9-get-pending-rider-requests)
  - [10. Accept Rider Request](#10-accept-rider-request)
  - [11. Reject Rider Request](#11-reject-rider-request)
  - [12. Mark Order Picked Up (Rider)](#12-mark-order-picked-up-rider)
  - [13. Mark Order Delivered (Rider)](#13-mark-order-delivered-rider)
- [End-to-End Flow Example](#end-to-end-flow-example)
- [Database Schema](#database-schema)
- [Seed Data](#seed-data)
- [Enums Reference](#enums-reference)
- [Current Scope & Not-Yet-Exposed Endpoints](#current-scope--not-yet-exposed-endpoints)

---

## Tech Stack

- **Language:** Java 21
- **Framework:** Spring Boot 4.2.1 (`spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`)
- **Database:** MySQL 8.0+ (`mysql-connector-j`)
- **Build Tool:** Maven (via included `./mvnw` / `mvnw.cmd` wrapper)
- **Utilities:** Lombok
- **Testing:** JUnit / Spring Boot Test (`spring-boot-starter-data-jpa-test`, `spring-boot-starter-webmvc-test`)

---

## Features

- **Server-Side Pricing:** Unit prices are always fetched from the database (never trusted from client input), with configurable delivery fee, platform fee, and tax rate.
- **Idempotent Payments:** Prevents duplicate charges on retries/double-clicks using unique `idempotencyKey` tracking.
- **Payment Simulation Modes:** Supports `SUCCESS`, `FAIL`, and `LATE` (delayed) payment simulations to test edge cases including automatic `REFUND_PENDING` marking when a late payment arrives after an order is no longer `PAYMENT_PENDING`.
- **Strict Order State Machine:** Validates all order status transitions and logs every transition in `order_status_history`.
- **Automatic Refund Flagging:** Rejecting a paid order automatically marks both the order and its latest successful payment as `REFUND_PENDING`.
- **Nearest-Rider Dispatch:** Assigns the closest eligible online rider (using the Haversine formula) with MySQL `FOR UPDATE SKIP LOCKED` locking and generated unique column constraints to prevent double-assignment under concurrency.
- **Offer Accept/Reject & No Re-Offer:** Riders can view, accept, or reject pending offers; rejecting marks the offer `REJECTED`, keeps the `(order_id, rider_id)` row so the same rider is never offered that order again, and immediately offers it to the next nearest eligible online rider.
- **Waiting-Order Retry & Clear State:** When no rider is available, orders stay safely in `WAITING_FOR_RIDER` (visible with clear messages to both customer and restaurant) and are automatically retried oldest-first when any rider goes online, when any rider delivers an order, and every 15 seconds via `@Scheduled`.
- **Automatic Reassignment on Offline:** When a rider with a `PENDING` offer goes offline, that offer is marked `EXPIRED` and the order is immediately offered to the next nearest eligible online rider.
- **Full Delivery Lifecycle:** Supports restaurant `ready`, rider `pickup` (`READY_FOR_PICKUP → PICKED_UP`), and rider `deliver` (`PICKED_UP → DELIVERED`), which automatically frees the rider's `active_rider_id` for the next order.
- **Idempotent DB Initialization:** `schema.sql` and `data.sql` run automatically on startup and are safe to re-run.

---

## Project Structure

```text
food-delivery-backend/
├── README.md
├── pom.xml
├── mvnw / mvnw.cmd
└── src/
    ├── main/
    │   ├── java/org/example/fooddeliverybackend/
    │   │   ├── FoodDeliveryBackendApplication.java
    │   │   ├── controller/
    │   │   │   ├── OrderController.java
    │   │   │   ├── PaymentController.java
    │   │   │   ├── RestaurantOrderController.java
    │   │   │   └── RiderController.java
    │   │   ├── dto/
    │   │   │   ├── OrderActionResponse.java
    │   │   │   ├── OrderItemRequest.java
    │   │   │   ├── PayOrderRequest.java
    │   │   │   ├── PayOrderResponse.java
    │   │   │   ├── PlaceOrderRequest.java
    │   │   │   ├── PlaceOrderResponse.java
    │   │   │   └── RestaurantOrderResponse.java
    │   │   ├── entity/
    │   │   │   ├── Customer.java
    │   │   │   ├── MenuItem.java
    │   │   │   ├── Order.java
    │   │   │   ├── OrderItem.java
    │   │   │   ├── OrderStatus.java
    │   │   │   ├── OrderStatusHistory.java
    │   │   │   ├── Payment.java
    │   │   │   ├── PaymentMode.java
    │   │   │   ├── PaymentStatus.java
    │   │   │   ├── Restaurant.java
    │   │   │   ├── Rider.java
    │   │   │   ├── RiderLocation.java
    │   │   │   ├── RiderRequest.java
    │   │   │   └── RiderRequestStatus.java
    │   │   ├── exception/
    │   │   │   ├── BadRequestException.java
    │   │   │   ├── ConflictException.java
    │   │   │   ├── ForbiddenException.java
    │   │   │   ├── GlobalExceptionHandler.java
    │   │   │   ├── InvalidOrderTransitionException.java
    │   │   │   └── ResourceNotFoundException.java
    │   │   ├── repository/
    │   │   │   ├── CustomerRepository.java
    │   │   │   ├── MenuItemRepository.java
    │   │   │   ├── OrderRepository.java
    │   │   │   ├── OrderStatusHistoryRepository.java
    │   │   │   ├── PaymentRepository.java
    │   │   │   ├── RestaurantRepository.java
    │   │   │   ├── RiderRepository.java
    │   │   │   └── RiderRequestRepository.java
    │   │   └── service/
    │   │       ├── DistanceCalculator.java
    │   │       ├── FakePaymentService.java
    │   │       ├── OrderPricingCalculator.java
    │   │       ├── OrderService.java
    │   │       ├── OrderStateMachine.java
    │   │       ├── PaymentService.java
    │   │       ├── RestaurantOrderService.java
    │   │       ├── RiderAssignmentService.java
    │   │       └── RiderService.java
    │   └── resources/
    │       ├── application.yml
    │       ├── application-dev.yml
    │       ├── application-production.yml
    │       ├── schema.sql
    │       └── data.sql
    └── test/java/org/example/fooddeliverybackend/
        ├── FoodDeliveryBackendApplicationTests.java
        └── service/
            ├── DistanceCalculatorTest.java
            ├── OrderPricingCalculatorTest.java
            ├── OrderStateMachineTest.java
            ├── RiderAssignmentServiceTest.java
            └── RiderServiceTest.java
```

---

## Prerequisites

- **Java 21** (JDK)
- **MySQL 8.0+** (required for `FOR UPDATE SKIP LOCKED`, `CHECK` constraints, and stored generated columns)

---

## Configuration & Setup

1. **Create the MySQL database:**

   ```sql
   CREATE DATABASE food_delivery_db;
   ```

2. **Configure environment variables** (no usernames or passwords are stored in Git):

   Configuration is split across three YAML files in `src/main/resources/`:
   - `application.yml` — shared/common settings (app name, active profile defaulting to `dev`, SQL init, JPA settings)
   - `application-dev.yml` — local development database settings (readable `db.host`, `db.port`, `db.name`, plus `DB_USERNAME` / `DB_PASSWORD`)
   - `application-production.yml` — production database settings (all values from environment variables; disables auto `sql.init`)

   Set these environment variables in your shell or IntelliJ Run Configuration:

   | Variable | Required in `dev` | Required in `production` | Default | Description |
   | --- | --- | --- | --- | --- |
   | `SPRING_PROFILES_ACTIVE` | No | Yes (`production`) | `dev` | Selects which YAML profile file to load |
   | `DB_HOST` | No | Yes | `localhost` (dev only) | MySQL server hostname or IP |
   | `DB_PORT` | No | No | `3306` | MySQL port |
   | `DB_NAME` | No | Yes | `food_delivery_db` (dev only) | MySQL database name |
   | `DB_USERNAME` | Yes | Yes | — | MySQL username |
   | `DB_PASSWORD` | Yes | Yes | — | MySQL password |

   Example in PowerShell (local dev):

   ```powershell
   $env:DB_USERNAME="root"
   $env:DB_PASSWORD="<your-mysql-password>"
   .\mvnw.cmd spring-boot:run
   ```

   Example in macOS / Linux (production):

   ```bash
   SPRING_PROFILES_ACTIVE=production \
   DB_HOST=your-db-host \
   DB_NAME=food_delivery_db \
   DB_USERNAME=your-db-user \
   DB_PASSWORD=your-db-password \
   ./mvnw spring-boot:run
   ```

3. **Optional Application Properties** (defaults shown):

   | Property | Default | Description |
   | --- | --- | --- |
   | `app.pricing.delivery-fee` | `40.00` | Flat delivery fee applied to every order |
   | `app.pricing.platform-fee` | `5.00` | Flat platform fee applied to every order |
   | `app.pricing.tax-rate` | `0.05` | Tax rate multiplied against `itemTotal` (5%) |
   | `app.payment.late-delay-ms` | `5000` | Delay in milliseconds for `LATE` payment simulation |

   Tables and seed data are created automatically on startup (`schema.sql` uses `CREATE TABLE IF NOT EXISTS`, and `data.sql` uses `INSERT IGNORE`).

---

## Running the Application

From this directory (`food-delivery-backend`):

- **Windows (PowerShell / CMD):**

  ```powershell
  .\mvnw.cmd spring-boot:run
  ```

- **macOS / Linux:**

  ```bash
  ./mvnw spring-boot:run
  ```

The server starts on the default Spring Boot port: **`http://localhost:8080`**.

---

## Running Tests

From this directory (`food-delivery-backend`):

- **Windows:**

  ```powershell
  .\mvnw.cmd test
  ```

- **macOS / Linux:**

  ```bash
  ./mvnw test
  ```

Test suites included:

- `DistanceCalculatorTest` — Haversine distance calculations
- `OrderPricingCalculatorTest` — item totals, tax rounding, fees, and grand total
- `OrderStateMachineTest` — valid/invalid state transitions and terminal states
- `RiderAssignmentServiceTest` — nearest-rider selection, eligibility checks, tie-breaking, and locking
- `RiderServiceTest` — going online/offline, active-order guard, offer expiry/reassignment, get/accept/reject requests, pickup/deliver transitions, and waiting-order retry triggers
- `FoodDeliveryBackendApplicationTests` — Spring context load test (requires MySQL running with configured credentials)

---

## Order Lifecycle & State Machine

All transitions are enforced by `OrderStateMachine`. Invalid transitions throw `InvalidOrderTransitionException` and return **`409 Conflict`**.

```mermaid
stateDiagram-v2
    [*] --> PAYMENT_PENDING: Order placed
    PAYMENT_PENDING --> PLACED: Payment SUCCESS
    PAYMENT_PENDING --> FAILED: Payment FAIL
    PAYMENT_PENDING --> CANCELLED: Cancel (schema/SM)
    PLACED --> ACCEPTED: Restaurant accepts
    PLACED --> REJECTED: Restaurant rejects
    PLACED --> CANCELLED: Cancel (schema/SM)
    ACCEPTED --> READY_FOR_PICKUP: Restaurant marks ready
    READY_FOR_PICKUP --> PICKED_UP: Rider picks up
    PICKED_UP --> DELIVERED: Rider delivers
    FAILED --> [*]
    REJECTED --> [*]
    CANCELLED --> [*]
    DELIVERED --> [*]
```

| From Status | Allowed Next Statuses |
| --- | --- |
| `PAYMENT_PENDING` | `PLACED`, `FAILED`, `CANCELLED` |
| `PLACED` | `ACCEPTED`, `REJECTED`, `CANCELLED` |
| `ACCEPTED` | `READY_FOR_PICKUP` |
| `READY_FOR_PICKUP` | `PICKED_UP` |
| `PICKED_UP` | `DELIVERED` |
| `FAILED`, `REJECTED`, `CANCELLED`, `DELIVERED` | *(terminal — no further transitions)* |

---

## Pricing Calculation

Calculated server-side in `OrderPricingCalculator` using `RoundingMode.HALF_UP` to 2 decimal places:

```text
itemTotal   = SUM(db_menu_item.price * quantity)
taxAmount   = round(itemTotal * taxRate, 2)
totalAmount = itemTotal + deliveryFee + platformFee + taxAmount
```

With default configuration (`deliveryFee = 40.00`, `platformFee = 5.00`, `taxRate = 0.05`):

- Example: 2× Chicken Biryani (`320.00`) + 1× Garlic Naan (`60.00`)
  - `itemTotal` = `700.00`
  - `taxAmount` = `35.00`
  - `deliveryFee` = `40.00`
  - `platformFee` = `5.00`
  - `totalAmount` = **`780.00`**

---

## Rider Assignment Algorithm

Triggered automatically when a restaurant accepts an order (`PUT /restaurants/{restaurantId}/orders/{orderId}/accept`), when a rider rejects an offer, or when a rider with a `PENDING` offer goes offline:

1. Skips assignment if the order is not `ACCEPTED` or `READY_FOR_PICKUP`, already has a `rider_id`, or already has a `PENDING` offer in `rider_requests`.
2. Finds all eligible riders from `riders` joined with `rider_locations` where:
   - `is_online = TRUE`
   - Rider has no active order (`status IN ('ACCEPTED', 'READY_FOR_PICKUP', 'PICKED_UP')`)
   - Rider has no existing `PENDING` request
   - Rider has not already been sent a request for this `orderId`
3. Sorts candidates by Haversine distance (`DistanceCalculator`) from the restaurant ascending, breaking ties by `riderId` ascending.
4. Iterates candidates and acquires a row lock via `SELECT * FROM riders WHERE id = :riderId AND is_online = TRUE FOR UPDATE SKIP LOCKED`.
5. Re-checks eligibility inside the lock, then inserts a `PENDING` row into `rider_requests`.
6. If no eligible rider is available, the order stays safely unassigned (`WAITING_FOR_RIDER`) without throwing an error.

### Waiting-Order Retry (`assignWaitingOrders`)

So no accepted/ready order waits forever when all riders are busy:
- Queries all orders with `status IN ('ACCEPTED', 'READY_FOR_PICKUP')`, `rider_id IS NULL`, and no `PENDING` offer in `rider_requests`, ordered oldest-first (`placed_at ASC, id ASC`).
- Calls `assignRiderForOrder(order)` on each (continuing to later orders even if an earlier order has no eligible rider left).
- Runs automatically in 3 places:
  1. When a rider **goes online** (`PUT /riders/{riderId}/status` with `online: true`)
  2. When a rider **delivers** an order (`PUT /riders/{riderId}/orders/{orderId}/deliver`)
  3. Every **15 seconds** via `@Scheduled(fixedDelay = 15000)` (`@EnableScheduling`)

### Derived Rider Assignment Status

Computed live from the database in `RiderAssignmentService.getAssignmentInfo(order, forRestaurant)` so it never drifts out of sync:
- `NOT_STARTED` — order is not yet `ACCEPTED` / `READY_FOR_PICKUP`
- `WAITING_FOR_RIDER` — `ACCEPTED` or `READY_FOR_PICKUP`, `rider_id IS NULL`, no `PENDING` offer
- `OFFERED` — `PENDING` offer exists in `rider_requests`
- `ASSIGNED` — `order.rider_id` is set

---

## Error Handling

All domain exceptions are handled by `GlobalExceptionHandler` and return a consistent JSON structure:

```json
{
  "status": 409,
  "error": "Conflict",
  "message": "Menu item 'Mango Lassi' is currently unavailable"
}
```

| HTTP Status | Exception | When Returned |
| --- | --- | --- |
| `400 Bad Request` | `BadRequestException` | Missing/blank required fields, invalid coordinates, quantity `<= 0`, duplicate items |
| `403 Forbidden` | `ForbiddenException` | Accessing/modifying an order belonging to a different customer or restaurant |
| `404 Not Found` | `ResourceNotFoundException` | Customer, restaurant, menu item, order, or rider not found |
| `409 Conflict` | `ConflictException`, `InvalidOrderTransitionException` | Unavailable item, cross-restaurant item, duplicate idempotency key across orders, paying non-pending order, invalid state transition, accepting unpaid order, rider going offline with active order |

*(Note: `POST /customers/{customerId}/orders/{orderId}/pay` returns `402 Payment Required` with a `PayOrderResponse` body when payment fails.)*

---

## API Reference

**Base URL:** `http://localhost:8080`
**Content-Type:** `application/json`
**Authentication:** None currently configured (actor IDs are supplied via path variables).

### Endpoint Summary

| Group | Method | Endpoint | Success Status | Description |
| --- | --- | --- | --- | --- |
| Customer | `POST` | `/customers/{customerId}/orders` | `201 Created` | Place a new order |
| Customer | `POST` | `/customers/{customerId}/orders/{orderId}/pay` | `200 OK` / `402 Payment Required` | Pay for an order (idempotent, simulated) |
| Customer | `GET` | `/customers/{customerId}/orders/{orderId}` | `200 OK` | Check order status & rider assignment message |
| Restaurant | `GET` | `/restaurants/{restaurantId}/orders` | `200 OK` | List paid `PLACED` orders for a restaurant |
| Restaurant | `PUT` | `/restaurants/{restaurantId}/orders/{orderId}/accept` | `200 OK` | Accept a paid order & trigger rider dispatch |
| Restaurant | `PUT` | `/restaurants/{restaurantId}/orders/{orderId}/reject` | `200 OK` | Reject a placed order & flag refund if paid |
| Restaurant | `PUT` | `/restaurants/{restaurantId}/orders/{orderId}/ready` | `200 OK` | Mark an accepted order as `READY_FOR_PICKUP` |
| Rider | `PUT` | `/riders/{riderId}/status` | `200 OK` | Toggle rider online/offline status |
| Rider | `GET` | `/riders/{riderId}/requests` | `200 OK` | List the rider's current `PENDING` offer |
| Rider | `PUT` | `/riders/{riderId}/requests/{requestId}/accept` | `200 OK` | Accept a pending offer & assign order |
| Rider | `PUT` | `/riders/{riderId}/requests/{requestId}/reject` | `200 OK` | Reject a pending offer & offer next rider |
| Rider | `PUT` | `/riders/{riderId}/orders/{orderId}/pickup` | `200 OK` | Mark a ready order as `PICKED_UP` |
| Rider | `PUT` | `/riders/{riderId}/orders/{orderId}/deliver` | `200 OK` | Mark a picked-up order as `DELIVERED` & retry waiting orders |

---

### 1. Place Order

Creates a new order in `PAYMENT_PENDING` status with `paymentStatus = PENDING`. Prices are always computed server-side from `menu_items`.

- **Endpoint:** `POST /customers/{customerId}/orders`
- **Path Parameters:**
  - `customerId` (`Long`, required) — ID of the customer placing the order
- **Request Body (`PlaceOrderRequest`):**

  | Field | Type | Required | Validation / Notes |
  | --- | --- | --- | --- |
  | `restaurantId` | `Long` | Yes | Must exist in `restaurants` |
  | `deliveryAddress` | `String` | Yes | Must be non-blank (trimmed before saving) |
  | `deliveryLatitude` | `BigDecimal` | Yes | Must be between `-90` and `90` |
  | `deliveryLongitude` | `BigDecimal` | Yes | Must be between `-180` and `180` |
  | `items` | `Array<OrderItemRequest>` | Yes | Must contain at least 1 item; no duplicate `menuItemId` |
  | `items[].menuItemId` | `Long` | Yes | Must exist, belong to `restaurantId`, and have `is_available = true` |
  | `items[].quantity` | `Integer` | Yes | Must be `> 0` |

- **Example Request:**

  ```json
  {
    "restaurantId": 1,
    "deliveryAddress": "123 MG Road, Bengaluru",
    "deliveryLatitude": 12.9756000,
    "deliveryLongitude": 77.6066000,
    "items": [
      { "menuItemId": 2, "quantity": 2 },
      { "menuItemId": 3, "quantity": 1 }
    ]
  }
  ```

- **Success Response:** `201 Created` (`PlaceOrderResponse`)

  ```json
  {
    "orderId": 1,
    "status": "PAYMENT_PENDING",
    "totalAmount": 780.00
  }
  ```

- **Possible Errors:**
  - `400 Bad Request` — null body, missing required fields, coordinates out of bounds, empty items, `quantity <= 0`, or duplicate `menuItemId`
  - `404 Not Found` — customer, restaurant, or menu item not found
  - `409 Conflict` — menu item does not belong to the specified restaurant, or menu item is unavailable (e.g., `menuItemId: 5` Mango Lassi or `menuItemId: 15` Hot and Sour Soup)

---

### 2. Pay Order

Processes a simulated payment for an order using an idempotency key.

- **Endpoint:** `POST /customers/{customerId}/orders/{orderId}/pay`
- **Path Parameters:**
  - `customerId` (`Long`, required) — must match the order's owner
  - `orderId` (`Long`, required) — ID of the order to pay
- **Request Body (`PayOrderRequest`):**

  | Field | Type | Required | Description |
  | --- | --- | --- | --- |
  | `simulate` | `PaymentMode` | Yes | `SUCCESS`, `FAIL`, or `LATE` |
  | `idempotencyKey` | `String` | Yes | Non-blank unique key (max 100 chars) to prevent duplicate charges |

- **Behavior by `simulate` Mode:**
  - **`SUCCESS`:** Records payment as `SUCCESS` with a generated `providerReference` (`PAY-XXXXXXXX`), updates order to `status = PLACED`, `paymentStatus = SUCCESS`, sets `placed_at`. Returns `200 OK`.
  - **`FAIL`:** Records payment as `FAILED` (`failureReason = "Simulated payment failure"`), updates order to `status = FAILED`, `paymentStatus = FAILED`. Returns **`402 Payment Required`**.
  - **`LATE`:** Sleeps for `app.payment.late-delay-ms` (default `5000` ms), reloads the order, and:
    - If still `PAYMENT_PENDING`: marks payment `SUCCESS` and order `PLACED`. Returns `200 OK`.
    - If no longer `PAYMENT_PENDING` (e.g., cancelled/failed while waiting): marks payment and order `paymentStatus` as `REFUND_PENDING`. Returns `200 OK`.
- **Idempotency:**
  - Re-sending the same `idempotencyKey` for the **same** `orderId` returns the existing payment record with `"message": "Payment already processed"` (`200 OK`, or `402 Payment Required` if that saved payment was `FAILED`).
  - Re-sending the same `idempotencyKey` for a **different** `orderId` returns `409 Conflict`.

- **Example Request:**

  ```json
  {
    "simulate": "SUCCESS",
    "idempotencyKey": "pay-order-1-attempt-1"
  }
  ```

- **Success Response:** `200 OK` (`PayOrderResponse`)

  ```json
  {
    "orderId": 1,
    "paymentId": 1,
    "status": "PLACED",
    "paymentStatus": "SUCCESS",
    "providerReference": "PAY-A1B2C3D4",
    "message": "Payment succeeded, order placed"
  }
  ```

- **Failure Response:** `402 Payment Required` (`PayOrderResponse`)

  ```json
  {
    "orderId": 1,
    "paymentId": 1,
    "status": "FAILED",
    "paymentStatus": "FAILED",
    "providerReference": null,
    "message": "Payment failed"
  }
  ```

- **Late Payment (Order No Longer Pending):** `200 OK` (`PayOrderResponse`)

  ```json
  {
    "orderId": 1,
    "paymentId": 1,
    "status": "CANCELLED",
    "paymentStatus": "REFUND_PENDING",
    "providerReference": "PAY-E5F6G7H8",
    "message": "Payment arrived late; marked for refund"
  }
  ```

- **Possible Errors:**
  - `400 Bad Request` — missing `simulate` or missing/blank `idempotencyKey`
  - `403 Forbidden` — order does not belong to `customerId`
  - `404 Not Found` — order not found
  - `409 Conflict` — `idempotencyKey` already used for another order, or order is not in `PAYMENT_PENDING` status

---

### 3. Get Order Status (Customer)

Returns the current order status, assigned rider (if any), `riderAssignmentStatus`, and a customer-facing message (including clear waiting messaging when no rider is available).

- **Endpoint:** `GET /customers/{customerId}/orders/{orderId}`
- **Path Parameters:**
  - `customerId` (`Long`, required) — must own the order
  - `orderId` (`Long`, required) — ID of the order

- **Success Response:** `200 OK` (`CustomerOrderResponse`)

  ```json
  {
    "orderId": 1,
    "status": "ACCEPTED",
    "paymentStatus": "SUCCESS",
    "riderId": null,
    "riderAssignmentStatus": "WAITING_FOR_RIDER",
    "message": "All nearby riders are currently busy. Your order is safe and we are searching for the next available rider."
  }
  ```

- **Possible Errors:**
  - `403 Forbidden` — order does not belong to `customerId`
  - `404 Not Found` — customer or order not found

---

### 4. Get Placed Orders (Restaurant)

Lists all orders for a restaurant that are currently `PLACED` with `paymentStatus = SUCCESS`, ordered oldest-first (`placed_at ASC`).

- **Endpoint:** `GET /restaurants/{restaurantId}/orders`
- **Path Parameters:**
  - `restaurantId` (`Long`, required) — ID of the restaurant

- **Success Response:** `200 OK` (`Array<RestaurantOrderResponse>`)

  ```json
  [
    {
      "orderId": 1,
      "status": "PLACED",
      "items": [
        {
          "menuItemId": 2,
          "name": "Chicken Biryani",
          "quantity": 2,
          "unitPrice": 320.00
        },
        {
          "menuItemId": 3,
          "name": "Garlic Naan",
          "quantity": 1,
          "unitPrice": 60.00
        }
      ]
    }
  ]
  ```

- **Possible Errors:**
  - `404 Not Found` — restaurant not found

---

### 5. Accept Order (Restaurant)

Transitions a paid order from `PLACED` to `ACCEPTED`, records history, and immediately triggers `RiderAssignmentService` to offer the order (`PENDING` row in `rider_requests`) to the nearest eligible online rider.

- **Endpoint:** `PUT /restaurants/{restaurantId}/orders/{orderId}/accept`
- **Path Parameters:**
  - `restaurantId` (`Long`, required) — must match the order's restaurant
  - `orderId` (`Long`, required) — ID of the order
- **Request Body:** None

- **Success Response:** `200 OK` (`OrderActionResponse`)

  ```json
  {
    "orderId": 1,
    "status": "ACCEPTED",
    "paymentStatus": "SUCCESS",
    "riderAssignmentStatus": "OFFERED",
    "message": "Offer sent to a nearby rider — waiting for confirmation."
  }
  ```

  *(If no rider is currently free, `riderAssignmentStatus` is `"WAITING_FOR_RIDER"` with message `"Waiting for a rider — keep preparing. We will auto-assign the next free rider."`.)*

- **Possible Errors:**
  - `403 Forbidden` — order does not belong to `restaurantId`
  - `404 Not Found` — restaurant or order not found
  - `409 Conflict` — order payment is not `SUCCESS`, or invalid order state transition

---

### 6. Reject Order (Restaurant)

Transitions an order from `PLACED` to `REJECTED` and records history. If the order was already paid (`paymentStatus = SUCCESS`), both the order and its latest successful payment record are automatically updated to `REFUND_PENDING`.

- **Endpoint:** `PUT /restaurants/{restaurantId}/orders/{orderId}/reject`
- **Path Parameters:**
  - `restaurantId` (`Long`, required) — must match the order's restaurant
  - `orderId` (`Long`, required) — ID of the order
- **Request Body:** None

- **Success Response:** `200 OK` (`OrderActionResponse`)

  ```json
  {
    "orderId": 1,
    "status": "REJECTED",
    "paymentStatus": "REFUND_PENDING",
    "riderAssignmentStatus": null,
    "message": null
  }
  ```

- **Possible Errors:**
  - `403 Forbidden` — order does not belong to `restaurantId`
  - `404 Not Found` — restaurant or order not found
  - `409 Conflict` — invalid order state transition

---

### 7. Mark Order Ready (Restaurant)

Transitions an order from `ACCEPTED` to `READY_FOR_PICKUP` and records history. Returns the current `riderAssignmentStatus` and message.

- **Endpoint:** `PUT /restaurants/{restaurantId}/orders/{orderId}/ready`
- **Path Parameters:**
  - `restaurantId` (`Long`, required) — must match the order's restaurant
  - `orderId` (`Long`, required) — ID of the order
- **Request Body:** None

- **Success Response:** `200 OK` (`OrderActionResponse`)

  ```json
  {
    "orderId": 1,
    "status": "READY_FOR_PICKUP",
    "paymentStatus": "SUCCESS",
    "riderAssignmentStatus": "ASSIGNED",
    "message": "Rider assigned to pick up this order."
  }
  ```

- **Possible Errors:**
  - `403 Forbidden` — order does not belong to `restaurantId`
  - `404 Not Found` — restaurant or order not found
  - `409 Conflict` — invalid order state transition

---

### 8. Update Rider Status

Sets a rider's availability (`online`). Locks the rider row with `SELECT ... FOR UPDATE`.

- If setting `online: true`, flushes the update and immediately runs `assignWaitingOrders()` to rescue any waiting orders.
- If setting `online: false` and the rider has an active order (`ACCEPTED`, `READY_FOR_PICKUP`, or `PICKED_UP`), returns `409 Conflict`.
- If setting `online: false` and the rider has a `PENDING` offer in `rider_requests`, marks that offer `EXPIRED` and immediately attempts to reassign the order to the next nearest eligible online rider.

- **Endpoint:** `PUT /riders/{riderId}/status`
- **Path Parameters:**
  - `riderId` (`Long`, required) — ID of the rider
- **Request Body (`UpdateRiderStatusRequest`):**

  | Field | Type | Required | Description |
  | --- | --- | --- | --- |
  | `online` | `Boolean` | Yes | `true` to go online, `false` to go offline |

- **Example Request:**

  ```json
  {
    "online": false
  }
  ```

- **Success Response:** `200 OK` (`RiderStatusResponse`)

  ```json
  {
    "riderId": 4,
    "name": "Arjun Nair",
    "online": false
  }
  ```

- **Possible Errors:**
  - `400 Bad Request` — request body or `online` field is missing
  - `404 Not Found` — rider not found
  - `409 Conflict` — rider cannot go offline while having an active order

---

### 9. Get Pending Rider Requests

Returns the rider's current `PENDING` delivery offer (0 or 1 item).

- **Endpoint:** `GET /riders/{riderId}/requests`
- **Path Parameters:**
  - `riderId` (`Long`, required) — ID of the rider

- **Success Response:** `200 OK` (`Array<RiderRequestResponse>`)

  ```json
  [
    {
      "requestId": 1,
      "orderId": 1,
      "restaurantName": "Spice Garden",
      "deliveryAddress": "123 MG Road, Bengaluru",
      "totalAmount": 780.00,
      "status": "PENDING",
      "requestedAt": "2026-12-25T10:15:00"
    }
  ]
  ```

- **Possible Errors:**
  - `404 Not Found` — rider not found

---

### 10. Accept Rider Request

Accepts a `PENDING` offer for the rider and assigns `orders.rider_id`. Allowed while the order is `ACCEPTED` or `READY_FOR_PICKUP`.

- **Endpoint:** `PUT /riders/{riderId}/requests/{requestId}/accept`
- **Path Parameters:**
  - `riderId` (`Long`, required) — must own the request
  - `requestId` (`Long`, required) — ID of the `rider_requests` row

- **Success Response:** `200 OK` (`RiderRequestActionResponse`)

  ```json
  {
    "requestId": 1,
    "orderId": 1,
    "riderId": 4,
    "requestStatus": "ACCEPTED",
    "orderStatus": "ACCEPTED",
    "nextOfferedRiderId": null
  }
  ```

- **Possible Errors:**
  - `403 Forbidden` — request belongs to another rider
  - `404 Not Found` — rider or request not found
  - `409 Conflict` — request is not `PENDING`, rider is offline, rider already has an active order, order is already assigned, or order status is not `ACCEPTED`/`READY_FOR_PICKUP`

---

### 11. Reject Rider Request

Marks a `PENDING` offer as `REJECTED`, flushes it (keeping `(order_id, rider_id)` so this rider is never offered the same order again), and immediately offers the order to the next nearest eligible online rider.

- **Endpoint:** `PUT /riders/{riderId}/requests/{requestId}/reject`
- **Path Parameters:**
  - `riderId` (`Long`, required) — must own the request
  - `requestId` (`Long`, required) — ID of the `rider_requests` row

- **Success Response:** `200 OK` (`RiderRequestActionResponse`)

  ```json
  {
    "requestId": 1,
    "orderId": 1,
    "riderId": 4,
    "requestStatus": "REJECTED",
    "orderStatus": "ACCEPTED",
    "nextOfferedRiderId": 5
  }
  ```

  *(`nextOfferedRiderId` is `null` if no other eligible rider is currently available; the order then waits in `WAITING_FOR_RIDER` and is retried automatically.)*

- **Possible Errors:**
  - `403 Forbidden` — request belongs to another rider
  - `404 Not Found` — rider or request not found
  - `409 Conflict` — request is not `PENDING`

---

### 12. Mark Order Picked Up (Rider)

Transitions an assigned order from `READY_FOR_PICKUP` to `PICKED_UP` and records history.

- **Endpoint:** `PUT /riders/{riderId}/orders/{orderId}/pickup`
- **Path Parameters:**
  - `riderId` (`Long`, required) — must be assigned to the order
  - `orderId` (`Long`, required) — ID of the order

- **Success Response:** `200 OK` (`RiderOrderResponse`)

  ```json
  {
    "orderId": 1,
    "riderId": 4,
    "status": "PICKED_UP"
  }
  ```

- **Possible Errors:**
  - `403 Forbidden` — order is not assigned to `riderId`
  - `404 Not Found` — rider or order not found
  - `409 Conflict` — invalid order state transition (e.g., order is not `READY_FOR_PICKUP`)

---

### 13. Mark Order Delivered (Rider)

Transitions an assigned order from `PICKED_UP` to `DELIVERED`, records history, flushes (freeing `active_rider_id` in MySQL), and immediately runs `assignWaitingOrders()` so the freed rider can take the next waiting order.

- **Endpoint:** `PUT /riders/{riderId}/orders/{orderId}/deliver`
- **Path Parameters:**
  - `riderId` (`Long`, required) — must be assigned to the order
  - `orderId` (`Long`, required) — ID of the order

- **Success Response:** `200 OK` (`RiderOrderResponse`)

  ```json
  {
    "orderId": 1,
    "riderId": 4,
    "status": "DELIVERED"
  }
  ```

- **Possible Errors:**
  - `403 Forbidden` — order is not assigned to `riderId`
  - `404 Not Found` — rider or order not found
  - `409 Conflict` — invalid order state transition (e.g., order is not `PICKED_UP`)

---

## End-to-End Flow Example

Using the seeded customer (`id=1`), restaurant (`id=1` — Spice Garden), and menu items (`2` Chicken Biryani, `3` Garlic Naan):

```bash
# 1. Place order (returns orderId, e.g. 1)
curl -X POST http://localhost:8080/customers/1/orders \
  -H "Content-Type: application/json" \
  -d '{
    "restaurantId": 1,
    "deliveryAddress": "123 MG Road, Bengaluru",
    "deliveryLatitude": 12.9756,
    "deliveryLongitude": 77.6066,
    "items": [
      { "menuItemId": 2, "quantity": 2 },
      { "menuItemId": 3, "quantity": 1 }
    ]
  }'

# 2. Pay for the order
curl -X POST http://localhost:8080/customers/1/orders/1/pay \
  -H "Content-Type: application/json" \
  -d '{
    "simulate": "SUCCESS",
    "idempotencyKey": "ord-1-pay-1"
  }'

# 3. View placed orders for restaurant 1
curl http://localhost:8080/restaurants/1/orders

# 4. Accept order (also creates a PENDING rider_requests row for the nearest online rider)
curl -X PUT http://localhost:8080/restaurants/1/orders/1/accept

# 5. Customer checks order status (shows OFFERED / WAITING_FOR_RIDER / ASSIGNED + message)
curl http://localhost:8080/customers/1/orders/1

# 6. Rider checks pending offer (copy requestId)
curl http://localhost:8080/riders/4/requests

# 7. Rider accepts offer (or /reject to pass to the next nearest rider)
curl -X PUT http://localhost:8080/riders/4/requests/1/accept

# 8. Restaurant marks order ready for pickup
curl -X PUT http://localhost:8080/restaurants/1/orders/1/ready

# 9. Rider picks up order
curl -X PUT http://localhost:8080/riders/4/orders/1/pickup

# 10. Rider delivers order (frees active_rider_id and retries waiting orders)
curl -X PUT http://localhost:8080/riders/4/orders/1/deliver
```

---

## Database Schema

Defined in `src/main/resources/schema.sql` (MySQL 8.0+, `InnoDB`, `utf8mb4`):

| Table | Purpose | Notable Constraints & Indexes |
| --- | --- | --- |
| `customers` | Customer profiles | Unique `phone` |
| `restaurants` | Restaurant details & coordinates | `CHECK` lat/lng bounds |
| `menu_items` | Restaurant menu & pricing | Unique `(restaurant_id, name)`, composite unique `(id, restaurant_id)`, `price > 0` |
| `riders` | Rider profiles & online flag | Unique `phone`, index on `is_online` |
| `rider_locations` | Latest GPS coordinates per rider | PK/FK `rider_id`, `CHECK` lat/lng bounds |
| `orders` | Core order record & pricing snapshot | Optimistic lock `version`; stored generated `active_rider_id` with unique key ensuring a rider has at most 1 active order; composite unique `(id, restaurant_id)` |
| `order_items` | Line items per order | Composite FKs to `(orders.id, restaurant_id)` and `(menu_items.id, restaurant_id)` guaranteeing all items belong to the order's restaurant; unique `(order_id, menu_item_id)` |
| `payments` | Payment attempts & outcomes | Unique `idempotency_key`, unique `provider_reference` |
| `order_status_history` | Append-only audit trail of status changes | Indexed by `(order_id, changed_at)` |
| `rider_requests` | Rider delivery offers | Unique `(order_id, rider_id)`; stored generated `pending_order_id` and `pending_rider_id` with unique keys ensuring at most 1 `PENDING` offer per order and per rider |

---

## Seed Data

Loaded automatically from `src/main/resources/data.sql` (`INSERT IGNORE`):

- **3 Customers:**
  - `1` — Aarav Sharma (`+919876543210`)
  - `2` — Priya Nair (`+919876543211`)
  - `3` — Rohan Verma (`+919876543212`)
- **5 Restaurants** (Bengaluru coordinates):
  - `1` — Spice Garden
  - `2` — Pizza Corner
  - `3` — Noodle House
  - `4` — Burger Barn
  - `5` — South Tiffin Express
- **25 Menu Items** (5 per restaurant; 2 intentionally marked unavailable for testing):
  - `5` — Mango Lassi (Spice Garden) — `is_available = FALSE`
  - `15` — Hot and Sour Soup (Noodle House) — `is_available = FALSE`
- **20 Riders** (with initial rows in `rider_locations`):
  - **Online (`is_online = TRUE`):** IDs `4`–`15` (12 riders)
  - **Offline (`is_online = FALSE`):** IDs `1`–`3` and `16`–`20` (8 riders)

---

## Enums Reference

- **`OrderStatus`:** `PAYMENT_PENDING`, `PLACED`, `ACCEPTED`, `REJECTED`, `CANCELLED`, `FAILED`, `READY_FOR_PICKUP`, `PICKED_UP`, `DELIVERED`
- **`PaymentStatus`:** `PENDING`, `SUCCESS`, `FAILED`, `REFUND_PENDING`, `REFUNDED`
- **`PaymentMode`:** `SUCCESS`, `FAIL`, `LATE`
- **`RiderRequestStatus`:** `PENDING`, `ACCEPTED`, `REJECTED`, `EXPIRED`
- **`AssignmentStatus`:** `NOT_STARTED`, `WAITING_FOR_RIDER`, `OFFERED`, `ASSIGNED`

---

## Current Scope & Not-Yet-Exposed Endpoints

The REST API now covers order placement, payment, customer status tracking, restaurant intake/readiness, and the full rider dispatch-to-delivery lifecycle (online/offline, requests, accept/reject, pickup, deliver, and waiting-order auto-retry). The following operations are **not yet exposed as REST endpoints**:

- Listing restaurants and menu items
- Customer order cancellation (`CANCELLED` state)
- Updating rider GPS location
- Assignment attempt audit log (`assignment_attempts`)
- Processing refunds (`REFUND_PENDING` -> `REFUNDED`)
