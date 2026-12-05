-- V2：商品規格 (SKU) 與庫存異動帳。
--
-- 之前每個商品只有一個 price (一斤價) 與一個 stock (不分重量的件數)，150g 與 600g 各扣 1 件，
-- 半斤 / 四兩的價格由程式寫死的倍率 (WeightPricing) 換算。改為：
--   * product_variants：每個規格有自己的 SKU、明確售價、庫存 (CHECK stock >= 0) 與低庫存門檻；
--     type 支援散茶 LOOSE_LEAF、茶包 TEA_BAG、禮盒 GIFT_BOX。
--   * inventory_movements：每一筆庫存增減 (下單、取消、逾期取消、後台調整、期初) 都留紀錄。
--   * cart_item 改以 variant_id 參照規格；order_items 另存 variant_id / sku / variant_label 快照
--     (舊訂單依原本的 weight 回填，歷史資料不變)。
--
-- 既有資料轉換：每個商品建立三個散茶規格。600g 沿用原價與原庫存；300g / 150g 依舊倍率
-- (×0.5 / ×0.25，四捨五入) 訂價、庫存 0，後台會以低庫存提醒補貨。
--
-- 只用 MySQL 8 與 H2 (MODE=MySQL) 都支援的語法。不引用 V1 的約束名稱
-- (既有資料庫是 baseline，約束名稱是 Hibernate 自動產生的)。

-- 1. 規格表 -------------------------------------------------------------------
CREATE TABLE product_variants (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    product_id          VARCHAR(255) NOT NULL,
    sku                 VARCHAR(150) NOT NULL,
    type                VARCHAR(20)  NOT NULL,
    label               VARCHAR(50)  NOT NULL,
    net_weight_grams    INT          NULL,
    price               INT          NOT NULL,
    stock               INT          NOT NULL DEFAULT 0,
    low_stock_threshold INT          NOT NULL DEFAULT 5,
    active              BIT(1)       NOT NULL DEFAULT 1,
    sort_order          INT          NOT NULL DEFAULT 0,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_date        DATETIME(6)  NOT NULL,
    last_modified_date  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_product_variants_sku UNIQUE (sku),
    CONSTRAINT fk_product_variants_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_product_variants_stock CHECK (stock >= 0),
    CONSTRAINT ck_product_variants_price CHECK (price > 0),
    CONSTRAINT ck_product_variants_threshold CHECK (low_stock_threshold >= 0)
);
CREATE INDEX idx_product_variants_product ON product_variants (product_id, sort_order);

-- 2. 既有商品轉成三個散茶規格 (排列順序同前台原本的選單：四兩、半斤、一斤) ----------------
INSERT INTO product_variants
    (product_id, sku, type, label, net_weight_grams, price, stock, low_stock_threshold, active, sort_order, version, created_date, last_modified_date)
SELECT id, CONCAT(id, '-LL150'), 'LOOSE_LEAF', '150g (四兩)', 150, ROUND(price * 0.25), 0, 5, 1, 1, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM products;

INSERT INTO product_variants
    (product_id, sku, type, label, net_weight_grams, price, stock, low_stock_threshold, active, sort_order, version, created_date, last_modified_date)
SELECT id, CONCAT(id, '-LL300'), 'LOOSE_LEAF', '300g (半斤)', 300, ROUND(price * 0.5), 0, 5, 1, 2, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM products;

INSERT INTO product_variants
    (product_id, sku, type, label, net_weight_grams, price, stock, low_stock_threshold, active, sort_order, version, created_date, last_modified_date)
SELECT id, CONCAT(id, '-LL600'), 'LOOSE_LEAF', '600g (一斤)', 600, price, stock, 5, 1, 3, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM products;

-- 3. 庫存異動帳 (variant 的 stock 永遠等於其所有 delta 的總和；期初庫存記為 INITIAL) ----------
CREATE TABLE inventory_movements (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    variant_id    BIGINT       NOT NULL,
    delta         INT          NOT NULL,
    stock_after   INT          NOT NULL,
    reason        VARCHAR(20)  NOT NULL,
    order_number  VARCHAR(20)  NULL,
    actor_user_id INT          NULL,
    note          VARCHAR(200) NULL,
    created_date  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_inventory_movements_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id)
);
-- actor_user_id 刻意不設外鍵：帳要比會員帳號活得久 (不阻擋刪除使用者)
CREATE INDEX idx_inventory_movements_variant ON inventory_movements (variant_id, created_date);
CREATE INDEX idx_inventory_movements_order ON inventory_movements (order_number);

INSERT INTO inventory_movements (variant_id, delta, stock_after, reason, note, created_date)
SELECT id, stock, stock, 'INITIAL', '導入商品規格時的期初庫存', CURRENT_TIMESTAMP
FROM product_variants
WHERE stock > 0;

-- 4. 購物車改以規格為單位 -----------------------------------------------------------------
ALTER TABLE cart_item ADD COLUMN variant_id BIGINT NULL;

UPDATE cart_item
SET variant_id = (
    SELECT v.id FROM product_variants v
    WHERE v.product_id = cart_item.product_id
      AND v.type = 'LOOSE_LEAF'
      AND v.net_weight_grams = cart_item.weight);

-- 不支援的重量 (理論上不存在) 無法對應規格，直接移除
DELETE FROM cart_item WHERE variant_id IS NULL;

-- 同一購物車同一規格只留一列 (舊程式會合併數量，重複列只可能來自同時送出的請求)
DELETE FROM cart_item
WHERE cart_item_id NOT IN (
    SELECT keep_id FROM (
        SELECT MIN(cart_item_id) AS keep_id FROM cart_item GROUP BY cart_id, variant_id
    ) AS keepers);

ALTER TABLE cart_item MODIFY COLUMN variant_id BIGINT NOT NULL;
ALTER TABLE cart_item ADD CONSTRAINT fk_cart_item_variant FOREIGN KEY (variant_id) REFERENCES product_variants (id);
ALTER TABLE cart_item ADD CONSTRAINT uk_cart_item_cart_variant UNIQUE (cart_id, variant_id);
-- product_id 保留 (= 規格所屬商品，維持原本的外鍵)；weight 改由規格決定
ALTER TABLE cart_item DROP COLUMN weight;

-- 5. 訂單明細加上規格快照 (舊訂單依 weight 回填；新訂單的 weight 可為 NULL，例如禮盒) ----------
ALTER TABLE order_items ADD COLUMN variant_id BIGINT NULL;
ALTER TABLE order_items ADD COLUMN sku VARCHAR(150) NULL;
ALTER TABLE order_items ADD COLUMN variant_label VARCHAR(50) NULL;
ALTER TABLE order_items MODIFY COLUMN weight INT NULL;

UPDATE order_items
SET variant_id = (
        SELECT v.id FROM product_variants v
        WHERE v.product_id = order_items.product_id
          AND v.type = 'LOOSE_LEAF'
          AND v.net_weight_grams = order_items.weight),
    sku = (
        SELECT v.sku FROM product_variants v
        WHERE v.product_id = order_items.product_id
          AND v.type = 'LOOSE_LEAF'
          AND v.net_weight_grams = order_items.weight),
    variant_label = CASE weight
        WHEN 150 THEN '150g (四兩)'
        WHEN 300 THEN '300g (半斤)'
        WHEN 600 THEN '600g (一斤)'
        ELSE CONCAT(weight, 'g')
    END;

-- 6. 商品本身不再有價格 / 庫存 (改由規格提供)；category 統一為 VARCHAR -------------------------
-- (很早期的資料庫 category 是 MySQL ENUM，新增分類時 ddl-auto 不會加寬)
ALTER TABLE products MODIFY COLUMN category VARCHAR(255) NOT NULL;
ALTER TABLE products DROP COLUMN price;
ALTER TABLE products DROP COLUMN stock;
ALTER TABLE products DROP COLUMN weight;
