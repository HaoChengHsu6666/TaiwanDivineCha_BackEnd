-- V6：自動促銷 (promotions)、優惠碼 (coupons) 與訂單的折扣快照。
--
-- * promotions：購物車層級的自動折扣，條件為件數 (MIN_QUANTITY) 或金額 (MIN_AMOUNT)；variant_type 可限定只計算某種規格
--   (例如 LOOSE_LEAF 散茶)，NULL = 全部商品。同時符合多個時只套用一個：priority 高者優先，同優先序取折扣較大者。
-- * coupons：顧客輸入的優惠碼 (code 一律大寫)。門檻 (min_order_amount) 與百分比折扣都以「扣掉自動促銷後」的金額計算。
--   used_count 只由條件式 UPDATE 增減 (CouponRepository.claim / release)，不會超過 usage_limit (NULL = 不限次數)。
-- * orders：保存下單當時的金額明細 (商品小計、促銷名稱與折扣、優惠碼與折扣、運費)，total_amount = 實付金額。
--   既有訂單沒有折扣：subtotal_amount 回填為 total_amount。
--
-- 預設的示範促銷與優惠碼 (品茗三件組優惠、TEA100) 由 bootstrap/PromotionSeeder 在啟動時寫入 (測試環境關閉)。
-- 只用 MySQL 8 / TiDB / H2 (MODE=MySQL) 都支援的語法。

CREATE TABLE promotions (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    name                VARCHAR(100) NOT NULL,
    description         VARCHAR(255) NULL,
    rule_type           VARCHAR(20)  NOT NULL,
    variant_type        VARCHAR(20)  NULL,
    min_quantity        INT          NULL,
    min_amount          INT          NULL,
    discount_type       VARCHAR(20)  NOT NULL,
    discount_value      INT          NOT NULL,
    max_discount_amount INT          NULL,
    active              BIT(1)       NOT NULL DEFAULT 1,
    start_at            DATETIME(6)  NULL,
    end_at              DATETIME(6)  NULL,
    priority            INT          NOT NULL DEFAULT 0,
    created_date        DATETIME(6)  NOT NULL,
    last_modified_date  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_promotions_value CHECK (discount_value > 0),
    CONSTRAINT ck_promotions_percentage CHECK (discount_type <> 'PERCENTAGE' OR discount_value <= 100)
);
CREATE INDEX idx_promotions_active ON promotions (active, priority);

CREATE TABLE coupons (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    code                VARCHAR(32)  NOT NULL,
    description         VARCHAR(255) NULL,
    discount_type       VARCHAR(20)  NOT NULL,
    discount_value      INT          NOT NULL,
    max_discount_amount INT          NULL,
    min_order_amount    INT          NOT NULL DEFAULT 0,
    usage_limit         INT          NULL,
    used_count          INT          NOT NULL DEFAULT 0,
    active              BIT(1)       NOT NULL DEFAULT 1,
    start_at            DATETIME(6)  NULL,
    end_at              DATETIME(6)  NULL,
    created_date        DATETIME(6)  NOT NULL,
    last_modified_date  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_coupons_code UNIQUE (code),
    CONSTRAINT ck_coupons_value CHECK (discount_value > 0),
    CONSTRAINT ck_coupons_percentage CHECK (discount_type <> 'PERCENTAGE' OR discount_value <= 100),
    CONSTRAINT ck_coupons_used CHECK (used_count >= 0)
);

ALTER TABLE orders ADD COLUMN subtotal_amount INT NULL;
UPDATE orders SET subtotal_amount = total_amount;
ALTER TABLE orders MODIFY COLUMN subtotal_amount INT NOT NULL;
ALTER TABLE orders ADD COLUMN promotion_name VARCHAR(100) NULL;
ALTER TABLE orders ADD COLUMN promotion_discount INT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN coupon_code VARCHAR(32) NULL;
ALTER TABLE orders ADD COLUMN coupon_discount INT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN shipping_fee INT NOT NULL DEFAULT 0;
CREATE INDEX idx_orders_coupon_code ON orders (coupon_code);
