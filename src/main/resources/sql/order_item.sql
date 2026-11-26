-- 參考用 DDL (不會自動執行；實際結構由 JPA 實體 model/OrderItem.java 透過 ddl-auto=update 建立)。
-- 商品名稱、圖片與單價在下單時複製一份 (快照)，因此不對 products 建外鍵：商品改價或下架不影響歷史訂單。

CREATE TABLE `order_items` (
  `order_item_id` INT NOT NULL AUTO_INCREMENT,
  `order_id` INT NOT NULL,
  `product_id` VARCHAR(255) NOT NULL,
  `product_name` VARCHAR(255) NOT NULL,
  `image_url` VARCHAR(255) NULL,
  `weight` INT NOT NULL,                           -- 公克：600 / 300 / 150
  `unit_price` INT NOT NULL,                       -- 該重量的單價
  `quantity` INT NOT NULL,
  `subtotal` INT NOT NULL,
  PRIMARY KEY (`order_item_id`),
  CONSTRAINT `fk_order_items_order` FOREIGN KEY (`order_id`) REFERENCES `orders` (`order_id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
