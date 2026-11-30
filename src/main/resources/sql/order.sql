-- 參考用 DDL (不會自動執行；實際結構由 JPA 實體 model/Order.java 透過 ddl-auto=update 建立)。
-- 表名用 orders：order 是 SQL 保留字。

CREATE TABLE `orders` (
  `order_id` INT NOT NULL AUTO_INCREMENT,
  `order_number` VARCHAR(20) NOT NULL,             -- 對外訂單編號：yyyyMMdd + 6 位亂數
  `user_id` INT NOT NULL,
  `status` VARCHAR(30) NOT NULL,                   -- OrderStatus：PENDING_PAYMENT / PAID / SHIPPED / COMPLETED / CANCELLED
  `delivery_method` VARCHAR(30) NOT NULL,          -- DeliveryMethod：HOME_DELIVERY / STORE_PICKUP
  `payment_method` VARCHAR(30) NOT NULL,           -- PaymentMethod：ATM_TRANSFER / PAY_AT_PICKUP
  `recipient_name` VARCHAR(50) NOT NULL,
  `recipient_email` VARCHAR(100) NOT NULL,
  `recipient_phone` VARCHAR(20) NOT NULL,
  `delivery_address` VARCHAR(200) NULL,            -- 宅配到府
  `pickup_store_chain` VARCHAR(20) NULL,           -- 超商取貨：SEVEN_ELEVEN / FAMILY_MART / HI_LIFE
  `pickup_store_id` VARCHAR(20) NULL,              -- 6 位數店號 (名稱與地址取自門市目錄的快照)
  `pickup_store_name` VARCHAR(100) NULL,
  `pickup_store_address` VARCHAR(200) NULL,
  `notes` VARCHAR(500) NULL,
  `atm_account_last5` VARCHAR(5) NULL,             -- ATM 轉出帳號後五碼 (不存完整帳號或卡號)
  `total_amount` INT NOT NULL,
  `created_date` DATETIME(6) NOT NULL,
  `last_modified_date` DATETIME(6) NOT NULL,
  PRIMARY KEY (`order_id`),
  UNIQUE KEY `uk_orders_order_number` (`order_number`),
  KEY `idx_orders_user` (`user_id`),
  CONSTRAINT `fk_orders_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
