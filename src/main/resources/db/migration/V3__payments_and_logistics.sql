-- =====================================================================
-- V3：金流 (綠界信用卡，目前為模擬) 與超商物流回呼
--  * payment_transactions：每次「前往付款」一筆 (同一訂單可重試多次)。
--      (provider, merchant_trade_no) 唯一：我方送給金流的交易編號；
--      (provider, trade_no) 唯一：金流回傳的交易序號 → 同一筆付款通知重送也不會重複入帳。
--  * logistics_events：物流狀態通知 (到店 / 取貨 / 退回)，(provider, logistics_id, rtn_code) 唯一 → 重送只處理一次。
--  * orders：refunded_at (已付款訂單取消後退款)、store_arrived_at (超商到店時間)。
-- 不存任何卡號：綠界的付款通知本來就不含卡號。
-- =====================================================================

CREATE TABLE payment_transactions (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    order_id           INT          NOT NULL,
    provider           VARCHAR(20)  NOT NULL,
    merchant_trade_no  VARCHAR(20)  NOT NULL,
    trade_no           VARCHAR(30)  NULL,
    amount             INT          NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    payment_type       VARCHAR(40)  NULL,
    rtn_code           VARCHAR(20)  NULL,
    rtn_msg            VARCHAR(200) NULL,
    simulated          BIT(1)       NOT NULL DEFAULT 0,
    paid_at            DATETIME(6)  NULL,
    refunded_at        DATETIME(6)  NULL,
    created_date       DATETIME(6)  NOT NULL,
    last_modified_date DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_tx_merchant_trade_no UNIQUE (provider, merchant_trade_no),
    CONSTRAINT uk_payment_tx_trade_no UNIQUE (provider, trade_no),
    CONSTRAINT ck_payment_tx_amount CHECK (amount > 0),
    CONSTRAINT fk_payment_tx_order FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE CASCADE
);
CREATE INDEX idx_payment_tx_order ON payment_transactions (order_id);

CREATE TABLE logistics_events (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    order_id     INT          NOT NULL,
    provider     VARCHAR(20)  NOT NULL,
    logistics_id VARCHAR(30)  NOT NULL,
    rtn_code     VARCHAR(20)  NOT NULL,
    event_type   VARCHAR(20)  NOT NULL,
    rtn_msg      VARCHAR(200) NULL,
    received_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_logistics_event UNIQUE (provider, logistics_id, rtn_code),
    CONSTRAINT fk_logistics_event_order FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE CASCADE
);
CREATE INDEX idx_logistics_event_order ON logistics_events (order_id);

ALTER TABLE orders ADD COLUMN refunded_at DATETIME(6) NULL;
ALTER TABLE orders ADD COLUMN store_arrived_at DATETIME(6) NULL;
