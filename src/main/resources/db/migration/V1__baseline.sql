-- V1：導入 Flyway 前的資料庫結構 (與舊版 Hibernate ddl-auto=update 在 MySQL 8 建出的結構相同)。
--
-- * 全新資料庫：從這裡開始依序執行。
-- * 既有資料庫 (之前由 ddl-auto 建立)：spring.flyway.baseline-on-migrate=true 會把它標記為版本 1，
--   這個檔案不會執行，直接從 V2 開始。所以 V2 之後的 migration 不可依賴這裡的約束 / 索引名稱
--   (舊資料庫裡是 Hibernate 自動產生的名稱)。
--
-- 只用 MySQL 與 H2 (MODE=MySQL，測試用) 都支援的語法；字元集沿用資料庫預設 (MySQL 8 為 utf8mb4)。
-- 已套用的 migration 不可再修改 (Flyway 會比對 checksum)，結構變更一律新增 V<n>__xxx.sql。

CREATE TABLE users (
    user_id                         INT          NOT NULL AUTO_INCREMENT,
    birth                           DATE         NULL,
    create_date                     DATETIME(6)  NOT NULL,
    email                           VARCHAR(255) NOT NULL,
    email_verification_token        VARCHAR(255) NULL,
    email_verification_token_expiry DATETIME(6)  NULL,
    is_email_verified               BIT(1)       NOT NULL,
    is_profile_completed            BOOLEAN      NOT NULL DEFAULT FALSE,
    last_modified_date              DATETIME(6)  NOT NULL,
    mobile                          VARCHAR(255) NULL,
    name                            VARCHAR(255) NULL,
    password                        VARCHAR(255) NULL,
    reset_password_expires          DATETIME(6)  NULL,
    reset_password_token            VARCHAR(255) NULL,
    role                            VARCHAR(20)  NOT NULL DEFAULT 'USER',
    PRIMARY KEY (user_id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT uk_users_reset_password_token UNIQUE (reset_password_token)
);

CREATE TABLE products (
    id                 VARCHAR(255) NOT NULL,
    active             BIT(1)       NOT NULL DEFAULT 1,
    category           VARCHAR(255) NOT NULL,
    created_date       DATETIME(6)  NOT NULL,
    description        TEXT         NULL,
    detail_images      TEXT         NULL,
    features           TEXT         NULL,
    image_url          VARCHAR(255) NOT NULL,
    last_modified_date DATETIME(6)  NOT NULL,
    name               VARCHAR(255) NOT NULL,
    origin             VARCHAR(255) NULL,
    price              INT          NOT NULL,
    stock              INT          NOT NULL,
    weight             VARCHAR(255) NULL,
    PRIMARY KEY (id)
);

CREATE TABLE cart (
    cart_id            INT         NOT NULL AUTO_INCREMENT,
    created_date       DATETIME(6) NOT NULL,
    last_modified_date DATETIME(6) NOT NULL,
    user_id            INT         NOT NULL,
    PRIMARY KEY (cart_id),
    CONSTRAINT uk_cart_user UNIQUE (user_id),
    CONSTRAINT fk_cart_user FOREIGN KEY (user_id) REFERENCES users (user_id)
);

CREATE TABLE cart_item (
    cart_item_id       INT          NOT NULL AUTO_INCREMENT,
    created_date       DATETIME(6)  NOT NULL,
    last_modified_date DATETIME(6)  NOT NULL,
    quantity           INT          NOT NULL,
    weight             INT          NOT NULL,
    cart_id            INT          NOT NULL,
    product_id         VARCHAR(255) NOT NULL,
    PRIMARY KEY (cart_item_id),
    CONSTRAINT fk_cart_item_cart FOREIGN KEY (cart_id) REFERENCES cart (cart_id),
    CONSTRAINT fk_cart_item_product FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE orders (
    order_id             INT          NOT NULL AUTO_INCREMENT,
    atm_account_last5    VARCHAR(5)   NULL,
    cancel_reason        VARCHAR(200) NULL,
    cancelled_at         DATETIME(6)  NULL,
    completed_at         DATETIME(6)  NULL,
    created_date         DATETIME(6)  NOT NULL,
    delivery_address     VARCHAR(200) NULL,
    delivery_method      VARCHAR(30)  NOT NULL,
    last_modified_date   DATETIME(6)  NOT NULL,
    notes                VARCHAR(500) NULL,
    order_number         VARCHAR(20)  NOT NULL,
    paid_at              DATETIME(6)  NULL,
    payment_method       VARCHAR(30)  NOT NULL,
    pickup_store_address VARCHAR(200) NULL,
    pickup_store_chain   VARCHAR(20)  NULL,
    pickup_store_id      VARCHAR(20)  NULL,
    pickup_store_name    VARCHAR(100) NULL,
    recipient_email      VARCHAR(100) NOT NULL,
    recipient_name       VARCHAR(50)  NOT NULL,
    recipient_phone      VARCHAR(20)  NOT NULL,
    shipped_at           DATETIME(6)  NULL,
    status               VARCHAR(30)  NOT NULL,
    total_amount         INT          NOT NULL,
    tracking_number      VARCHAR(50)  NULL,
    user_id              INT          NOT NULL,
    PRIMARY KEY (order_id),
    CONSTRAINT uk_orders_order_number UNIQUE (order_number),
    CONSTRAINT fk_orders_user FOREIGN KEY (user_id) REFERENCES users (user_id)
);
CREATE INDEX idx_orders_user ON orders (user_id);

CREATE TABLE order_items (
    order_item_id INT          NOT NULL AUTO_INCREMENT,
    image_url     VARCHAR(255) NULL,
    product_id    VARCHAR(255) NOT NULL,
    product_name  VARCHAR(255) NOT NULL,
    quantity      INT          NOT NULL,
    subtotal      INT          NOT NULL,
    unit_price    INT          NOT NULL,
    weight        INT          NOT NULL,
    order_id      INT          NOT NULL,
    PRIMARY KEY (order_item_id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (order_id)
);

CREATE TABLE order_status_history (
    history_id    INT          NOT NULL AUTO_INCREMENT,
    actor_type    VARCHAR(20)  NOT NULL,
    created_date  DATETIME(6)  NOT NULL,
    from_status   VARCHAR(30)  NULL,
    note          VARCHAR(500) NULL,
    to_status     VARCHAR(30)  NOT NULL,
    actor_user_id INT          NULL,
    order_id      INT          NOT NULL,
    PRIMARY KEY (history_id),
    CONSTRAINT fk_order_status_history_order FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE CASCADE,
    CONSTRAINT fk_order_status_history_actor FOREIGN KEY (actor_user_id) REFERENCES users (user_id)
);
CREATE INDEX idx_order_status_history_order ON order_status_history (order_id);

CREATE TABLE contact_us (
    id                 INT          NOT NULL AUTO_INCREMENT,
    budget_per_unit    VARCHAR(255) NULL,
    company_name       VARCHAR(255) NULL,
    contact_person     VARCHAR(255) NULL,
    contact_phone      VARCHAR(255) NULL,
    delivery_date      DATETIME(6)  NULL,
    email              VARCHAR(255) NULL,
    estimated_quantity INT          NULL,
    inquiry_item       VARCHAR(255) NULL,
    remarks            VARCHAR(255) NULL,
    PRIMARY KEY (id)
);
