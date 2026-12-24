-- Food Delivery App - Seed Data (safe to re-run)

-- 5 Restaurants
INSERT IGNORE INTO restaurants (id, name, latitude, longitude) VALUES
    (1, 'Spice Garden', 12.9715987, 77.5945627),
    (2, 'Pizza Corner', 12.9783692, 77.6408356),
    (3, 'Noodle House', 12.9352403, 77.6245320),
    (4, 'Burger Barn', 12.9698196, 77.7499721),
    (5, 'South Tiffin Express', 12.9279232, 77.6271078);

-- Menu Items (5 per restaurant = 25 total; 2 unavailable for testing)
INSERT IGNORE INTO menu_items (id, restaurant_id, name, price, is_available) VALUES
    -- 1. Spice Garden
    (1, 1, 'Paneer Butter Masala', 260.00, TRUE),
    (2, 1, 'Chicken Biryani', 320.00, TRUE),
    (3, 1, 'Garlic Naan', 60.00, TRUE),
    (4, 1, 'Dal Makhani', 220.00, TRUE),
    (5, 1, 'Mango Lassi', 110.00, FALSE),

    -- 2. Pizza Corner
    (6, 2, 'Margherita Pizza', 299.00, TRUE),
    (7, 2, 'Farmhouse Pizza', 399.00, TRUE),
    (8, 2, 'Pepperoni Pizza', 449.00, TRUE),
    (9, 2, 'Garlic Breadsticks', 149.00, TRUE),
    (10, 2, 'Chocolate Lava Cake', 129.00, TRUE),

    -- 3. Noodle House
    (11, 3, 'Veg Hakka Noodles', 190.00, TRUE),
    (12, 3, 'Chicken Schezwan Noodles', 240.00, TRUE),
    (13, 3, 'Veg Manchurian', 210.00, TRUE),
    (14, 3, 'Crispy Spring Rolls', 160.00, TRUE),
    (15, 3, 'Hot and Sour Soup', 130.00, FALSE),

    -- 4. Burger Barn
    (16, 4, 'Classic Veg Burger', 170.00, TRUE),
    (17, 4, 'Crispy Chicken Burger', 220.00, TRUE),
    (18, 4, 'Double Cheese Burger', 270.00, TRUE),
    (19, 4, 'Loaded Fries', 150.00, TRUE),
    (20, 4, 'Cold Coffee', 120.00, TRUE),

    -- 5. South Tiffin Express
    (21, 5, 'Masala Dosa', 110.00, TRUE),
    (22, 5, 'Idli Sambar', 75.00, TRUE),
    (23, 5, 'Medu Vada', 80.00, TRUE),
    (24, 5, 'Rava Uttapam', 120.00, TRUE),
    (25, 5, 'Filter Coffee', 50.00, TRUE);

-- 3 Sample Customers
INSERT IGNORE INTO customers (id, name, phone) VALUES
    (1, 'Aarav Sharma', '+919876543210'),
    (2, 'Priya Nair', '+919876543211'),
    (3, 'Rohan Verma', '+919876543212');

-- 20 Riders (mix of online and offline: 12 online, 8 offline)
INSERT IGNORE INTO riders (id, name, phone, is_online) VALUES
    (1, 'Vikram Singh', '+919900001001', FALSE),
    (2, 'Meera Iyer', '+919900001002', FALSE),
    (3, 'Karthik Rao', '+919900001003', FALSE),
    (4, 'Arjun Nair', '+919900001004', TRUE),
    (5, 'Sneha Reddy', '+919900001005', TRUE),
    (6, 'Rahul Joshi', '+919900001006', TRUE),
    (7, 'Ananya Das', '+919900001007', TRUE),
    (8, 'Suresh Kumar', '+919900001008', TRUE),
    (9, 'Divya Menon', '+919900001009', TRUE),
    (10, 'Nikhil Patel', '+919900001010', TRUE),
    (11, 'Pooja Sharma', '+919900001011', TRUE),
    (12, 'Kiran Gowda', '+919900001012', TRUE),
    (13, 'Manoj Verma', '+919900001013', TRUE),
    (14, 'Deepa Hegde', '+919900001014', TRUE),
    (15, 'Siddharth Bhat', '+919900001015', TRUE),
    (16, 'Ritu Kapoor', '+919900001016', FALSE),
    (17, 'Amit Mishra', '+919900001017', FALSE),
    (18, 'Kavya Shetty', '+919900001018', FALSE),
    (19, 'Varun Deshmukh', '+919900001019', FALSE),
    (20, 'Neha Kulkarni', '+919900001020', FALSE);

-- Initial Rider Locations (one row per rider, spread around the 5 restaurants)
INSERT IGNORE INTO rider_locations (rider_id, latitude, longitude) VALUES
    (1, 12.9721000, 77.5952000),
    (2, 12.9765000, 77.6380000),
    (3, 12.9340000, 77.6220000),
    (4, 12.9730000, 77.5960000),
    (5, 12.9702000, 77.5985000),
    (6, 12.9795000, 77.6420000),
    (7, 12.9750000, 77.6350000),
    (8, 12.9365000, 77.6258000),
    (9, 12.9320000, 77.6290000),
    (10, 12.9710000, 77.7460000),
    (11, 12.9682000, 77.7525000),
    (12, 12.9290000, 77.6260000),
    (13, 12.9265000, 77.6305000),
    (14, 12.9650000, 77.6050000),
    (15, 12.9550000, 77.6400000),
    (16, 12.9740000, 77.5910000),
    (17, 12.9810000, 77.6450000),
    (18, 12.9380000, 77.6190000),
    (19, 12.9725000, 77.7550000),
    (20, 12.9240000, 77.6210000);
