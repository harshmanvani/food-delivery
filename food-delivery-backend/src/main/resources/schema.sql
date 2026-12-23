-- Food Delivery App - MySQL 8.0+ Schema

CREATE TABLE IF NOT EXISTS customers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_customers_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS restaurants (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(150) NOT NULL,
    latitude DECIMAL(10, 7) NOT NULL,
    longitude DECIMAL(10, 7) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    CONSTRAINT chk_restaurants_lat CHECK (latitude BETWEEN -90.0000000 AND 90.0000000),
    CONSTRAINT chk_restaurants_lng CHECK (longitude BETWEEN -180.0000000 AND 180.0000000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS menu_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    restaurant_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    price DECIMAL(10, 2) NOT NULL,
    is_available BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_menu_items_restaurant_name (restaurant_id, name),
    UNIQUE KEY uq_menu_items_id_restaurant (id, restaurant_id),
    CONSTRAINT fk_menu_items_restaurant
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT chk_menu_items_price CHECK (price > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS riders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    is_online BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_riders_phone (phone),
    KEY idx_riders_is_online (is_online)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS rider_locations (
    rider_id BIGINT NOT NULL,
    latitude DECIMAL(10, 7) NOT NULL,
    longitude DECIMAL(10, 7) NOT NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (rider_id),
    CONSTRAINT fk_rider_locations_rider
        FOREIGN KEY (rider_id) REFERENCES riders (id),
    CONSTRAINT chk_rider_locations_lat CHECK (latitude BETWEEN -90.0000000 AND 90.0000000),
    CONSTRAINT chk_rider_locations_lng CHECK (longitude BETWEEN -180.0000000 AND 180.0000000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    restaurant_id BIGINT NOT NULL,
    rider_id BIGINT NULL,
    status VARCHAR(30) NOT NULL,
    payment_status VARCHAR(30) NOT NULL,
    delivery_fee DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    platform_fee DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    tax_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    total_amount DECIMAL(10, 2) NOT NULL,
    delivery_address VARCHAR(500) NOT NULL,
    delivery_latitude DECIMAL(10, 7) NOT NULL,
    delivery_longitude DECIMAL(10, 7) NOT NULL,
    placed_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    version BIGINT NOT NULL DEFAULT 0,
    active_rider_id BIGINT GENERATED ALWAYS AS (
        CASE
            WHEN rider_id IS NOT NULL AND status IN ('ACCEPTED', 'READY_FOR_PICKUP', 'PICKED_UP')
                THEN rider_id
            ELSE NULL
        END
    ) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uq_orders_id_restaurant (id, restaurant_id),
    UNIQUE KEY uq_orders_active_rider (active_rider_id),
    KEY idx_orders_customer_id (customer_id),
    KEY idx_orders_restaurant_status (restaurant_id, status),
    KEY idx_orders_status_placed_at (status, placed_at),
    KEY idx_orders_rider_id (rider_id),
    CONSTRAINT fk_orders_customer
        FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_orders_restaurant
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT fk_orders_rider
        FOREIGN KEY (rider_id) REFERENCES riders (id),
    CONSTRAINT chk_orders_status CHECK (
        status IN (
            'PAYMENT_PENDING',
            'PLACED',
            'ACCEPTED',
            'REJECTED',
            'CANCELLED',
            'FAILED',
            'READY_FOR_PICKUP',
            'PICKED_UP',
            'DELIVERED'
        )
    ),
    CONSTRAINT chk_orders_payment_status CHECK (
        payment_status IN (
            'PENDING',
            'SUCCESS',
            'FAILED',
            'REFUND_PENDING',
            'REFUNDED'
        )
    ),
    CONSTRAINT chk_orders_delivery_fee CHECK (delivery_fee >= 0),
    CONSTRAINT chk_orders_platform_fee CHECK (platform_fee >= 0),
    CONSTRAINT chk_orders_tax_amount CHECK (tax_amount >= 0),
    CONSTRAINT chk_orders_total_amount CHECK (total_amount >= 0),
    CONSTRAINT chk_orders_delivery_lat CHECK (delivery_latitude BETWEEN -90.0000000 AND 90.0000000),
    CONSTRAINT chk_orders_delivery_lng CHECK (delivery_longitude BETWEEN -180.0000000 AND 180.0000000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS order_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    restaurant_id BIGINT NOT NULL,
    menu_item_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(10, 2) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_order_items_order_menu_item (order_id, menu_item_id),
    KEY idx_order_items_order_restaurant (order_id, restaurant_id),
    KEY idx_order_items_menu_item_restaurant (menu_item_id, restaurant_id),
    CONSTRAINT fk_order_items_order_restaurant
        FOREIGN KEY (order_id, restaurant_id) REFERENCES orders (id, restaurant_id),
    CONSTRAINT fk_order_items_menu_item_restaurant
        FOREIGN KEY (menu_item_id, restaurant_id) REFERENCES menu_items (id, restaurant_id),
    CONSTRAINT chk_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT chk_order_items_unit_price CHECK (unit_price > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS payments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    amount DECIMAL(10, 2) NOT NULL,
    status VARCHAR(30) NOT NULL,
    provider_reference VARCHAR(120) NULL,
    failure_reason VARCHAR(255) NULL,
    requested_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at DATETIME(3) NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_payments_idempotency_key (idempotency_key),
    UNIQUE KEY uq_payments_provider_reference (provider_reference),
    KEY idx_payments_order_id (order_id),
    KEY idx_payments_status (status),
    CONSTRAINT fk_payments_order
        FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT chk_payments_amount CHECK (amount >= 0),
    CONSTRAINT chk_payments_status CHECK (
        status IN (
            'PENDING',
            'SUCCESS',
            'FAILED',
            'REFUND_PENDING',
            'REFUNDED'
        )
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS order_status_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    changed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_order_status_history_order_changed_at (order_id, changed_at),
    CONSTRAINT fk_order_status_history_order
        FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT chk_order_status_history_status CHECK (
        status IN (
            'PAYMENT_PENDING',
            'PLACED',
            'ACCEPTED',
            'REJECTED',
            'CANCELLED',
            'FAILED',
            'READY_FOR_PICKUP',
            'PICKED_UP',
            'DELIVERED'
        )
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS rider_requests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    rider_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    requested_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    pending_order_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN status = 'PENDING' THEN order_id ELSE NULL END
    ) STORED,
    pending_rider_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN status = 'PENDING' THEN rider_id ELSE NULL END
    ) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uq_rider_requests_order_rider (order_id, rider_id),
    UNIQUE KEY uq_rider_requests_pending_order (pending_order_id),
    UNIQUE KEY uq_rider_requests_pending_rider (pending_rider_id),
    KEY idx_rider_requests_rider_status (rider_id, status),
    KEY idx_rider_requests_status_requested_at (status, requested_at),
    CONSTRAINT fk_rider_requests_order
        FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_rider_requests_rider
        FOREIGN KEY (rider_id) REFERENCES riders (id),
    CONSTRAINT chk_rider_requests_status CHECK (
        status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'EXPIRED')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
