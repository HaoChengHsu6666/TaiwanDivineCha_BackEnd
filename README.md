# 好神茶廠 TaiwanDivineCha — 台灣精品茶葉電商平台後端 API

[![Backend CI](https://github.com/HaoChengHsu6666/TaiwanDivineCha_BackEnd/actions/workflows/ci.yml/badge.svg)](https://github.com/HaoChengHsu6666/TaiwanDivineCha_BackEnd/actions/workflows/ci.yml)

以台灣茶 (高山茶、烏龍、東方美人、日月潭紅茶) 為主題的電商後端：商品規格 (SKU) 與庫存帳、促銷與優惠碼計價引擎、
訂單狀態機、綠界金流 / 超商物流回呼、後台管理，以及茶品屬性 (焙火、發酵、香氣、沖泡參數) 的領域模型。
前端 (Angular 17) 在另一個 repo：[TaiwanDivineCha_FrontEnd](https://github.com/HaoChengHsu6666/TaiwanDivineCha_FrontEnd)。

| | |
|---|---|
| **Live demo (前台)** | <https://taiwan-divine-cha.vercel.app> |
| **健康檢查** | <https://taiwandivinecha-backend.onrender.com/actuator/health> (`{"status":"UP"}`，會實際檢查 DB 與 Redis) |
| **部署版本** | <https://taiwandivinecha-backend.onrender.com/actuator/info> |

> **作品集展示站，不是正式營運的商店。**
> - 信用卡付款走**模擬的綠界 (mock ECPay)**：流程、簽章與回呼都是真的實作，但不會扣款，也不接受真實卡號 (卡號只會在綠界頁面輸入)。
> - 超商門市是**範例資料** (縣市、行政區、路名真實，店名與店號為產生的)；ATM 匯款帳號是遮罩的預留值。
> - 商品照片是暫用素材，版權屬原權利人，正式營運前會換成自有照片。

## 功能

- **商品與庫存**：價格與庫存在規格 (散茶 150g / 300g / 600g、茶包、禮盒) 上；每次庫存變動寫入庫存帳 (`inventory_movements`)，不變式 `stock == SUM(delta)`。
- **茶品領域模型**：焙火、發酵程度、咖啡因、香氣標籤，以及熱泡 (水溫、茶水比、三泡秒數) / 冷泡 (茶水比、時數) 參數；前台的風味輪、找茶測驗與沖泡計時器都以此為資料來源。
- **計價引擎**：一個自動促銷 (依優先序) → 優惠碼 (門檻以促銷後金額計算) → 運費；購物車預覽與下單共用同一套規則，結帳金額永遠等於預覽。
- **購物車**：訪客購物車 (公開的計價 API) 與登入後合併 (以庫存為上限，回傳中文通知)。
- **訂單**：伺服器端建立 (價格從不來自前端)、狀態機 (`OrderTransitions`)、顧客自行取消、未付款逾期自動取消並還原庫存、交易提交後非同步寄送通知信。
- **金流與物流**：綠界 AIO 信用卡 (CheckMacValue 簽章、冪等回呼、取消已付款訂單自動退款)、超商取貨到店 / 取貨 / 退回回呼。
- **後台** (`/api/admin/**`，ADMIN)：訂單、商品 / 規格 / 庫存調整、促銷活動、優惠碼、會員角色 (不能降級最後一位管理員)。
- **安全**：JWT + 圖形驗證碼登入、Email 驗證、Bucket4j 限流、RFC 9457 ProblemDetail 錯誤、Actuator 只公開 health / info、log 不記錄 email 與 token。

## 技術棧

| 類別 | 使用 |
|---|---|
| Runtime | Java 17、Spring Boot 3.2 (Web, Security, Data JPA, Validation, Cache, Actuator) |
| 資料 | TiDB Cloud (MySQL 相容，正式環境) / MySQL 8 (本機) / H2 `MODE=MySQL` (測試)、Flyway、Hibernate 6 (`ddl-auto=validate`) |
| 快取 / 限流 | Caffeine、Redis (Lettuce)、Bucket4j 8.10 |
| 驗證 | Spring Security、JJWT 0.11、BCrypt、Redis 圖形驗證碼 |
| 外部服務 | Brevo HTTPS Email API (或 Gmail SMTP)、綠界 ECPay (mock / stage / production 模式) |
| 部署 / CI | Docker (multi-stage, non-root)、Render、GitHub Actions (`mvn -B test` + Redis service container) |

## 系統架構

```
                        +-------------------------------+
  Browser  ------------>|  Vercel CDN                   |
  (LINE / FB previews   |  Angular 17 SPA               |
   via OG tags)         |  standalone lazy routes       |
                        +---------------+---------------+
                                        |
                                        |  HTTPS /api/**  (JWT Bearer, CORS allow-list)
                                        |
                                        v
                        +-------------------------------+
  UptimeRobot --------->|  Render (Docker, 512 MB)      | --- signed AIO form --->  ECPay
  GET /actuator/health  |  Spring Boot 3.2 / Java 17    | <-- notify (CheckMacValue)  (mock)
                        |   - Spring Security + JWT     |
                        |   - Bucket4j rate limiting    |
                        |   - Caffeine caches           |
                        |   - Flyway V1..V8             |
                        +------+----------+---------+---+
                               |          |         |
                               | JDBC/TLS | TLS     | HTTPS
                               v          v         v
                       +------------+ +---------+ +--------+
                       | TiDB Cloud | | Upstash | | Brevo  |
                       | MySQL 8    | | Redis   | | e-mail |
                       | compatible | |         | | API    |
                       +------------+ +---------+ +--------+
```

| 元件 | 角色 |
|---|---|
| Vercel | 前端 SPA 與靜態資源 (CDN)，所有路徑 rewrite 到 `index.html` |
| Render | 後端 Docker 容器；Render 的 liveness 檢查用 `/api/health` (不查 DB，相依服務短暫異常時不會被重啟) |
| TiDB Cloud | 主要資料庫 (MySQL 相容、TLS)；schema 完全由 Flyway 管理 |
| Upstash Redis | 登入驗證碼、限流計數 (多實例共用)；故障時限流 fail-open |
| Brevo | 交易 Email (註冊驗證、忘記密碼、訂單通知)；Render 免費方案封鎖 SMTP，所以走 HTTPS API |
| ECPay | 信用卡付款 (目前 mock)：後端產生簽章表單，瀏覽器整頁送到綠界，綠界回呼後端 |
| UptimeRobot | 監控 `/actuator/health` (DB、Redis、磁碟)，只回 `UP` / `DOWN`，細節只給 ADMIN |

## 架構決策紀錄 (ADR) 與取捨

### ADR-1：庫存一致性 — 原子條件式 UPDATE + 依規格排序上鎖 + 庫存帳

- **背景**：同一個規格的最後幾件可能被同時購買；後台調整庫存、顧客取消與下單可能同時發生。
- **決策**：
  - 所有庫存變動只經過 `InventoryService` (`@Transactional(propagation = MANDATORY)`，一定加入呼叫端的交易)：
    `UPDATE product_variants SET stock = stock + :delta WHERE id = :id AND stock + :delta >= 0`，影響 0 列 → 409 並告知剩餘數量；同一交易寫入一筆庫存帳。
  - 下單先 `SELECT … FOR UPDATE` 鎖住購物車列 (重複送出會看到空購物車 → 只成立一筆)，再依 **variantId 遞增**扣庫存；取消以相同順序還原 → 兩張購物車以相反順序含相同商品也不會死結。
  - `ProductVariant.stock` 對 JPA 是 `updatable = false`：後台存檔不可能把讀取當下的舊庫存寫回去 (lost update)；規格編輯另有 `@Version` 樂觀鎖 (409)。
  - 鎖等待逾時 → 409 `retryable` + `Retry-After: 1`，而不是 500。
- **取捨**：選擇資料庫層的原子更新，而不是 Redis 分散式鎖：單一資料庫的正確性最容易證明，也沒有鎖過期與雙寫問題；代價是熱門商品的單列寫入競爭 (見下方擴展路線圖)。

### ADR-2：Schema 演進 — Flyway versioned migrations，Hibernate 只驗證

- **背景**：早期用 Hibernate `ddl-auto=update`，正式環境的 schema 與程式碼逐漸漂移 (見 War story #1)。
- **決策**：
  - V1 baseline (既有資料庫標記為 V1 不重跑，全新資料庫照常執行)，之後每個變更一個新 migration，`ddl-auto=validate`。
  - SQL 只用 MySQL 8 / TiDB / H2 (`MODE=MySQL`) 都支援的語法，**測試跑同一套 migration**，測試 schema 就是正式 schema。
  - 需要先檢查 schema 的變更寫成 **Java migration** (V4：以 JDBC metadata 判斷欄位與索引是否存在，冪等)。
  - 資料修正寫成 **guarded data migration** (V7：只改仍是原始種子值的欄位，後台修改過的內容保留)。
  - 已套用的 migration 永不修改 (Flyway checksum)；示範資料由 `ProductSeeder` / `PromotionSeeder` 在空資料表時寫入，測試會驗證種子檔與「跑完所有 migration 的結果」一致。
- **取捨**：H2 相容模式不等於 MySQL，所以關鍵 migration 另外在 MySQL 8 實機驗證 (V2 用舊資料庫副本、V4 + callback、V7)。

| 版本 | 內容 |
|---|---|
| V1 | Baseline |
| V2 | 規格 (SKU) 與庫存帳；舊的 price / stock / weight 轉成三個散茶規格，購物車與訂單明細改指向規格 |
| V3 | 金流交易與物流事件 (唯一鍵保證回呼冪等) |
| V4 | Java migration：清除被舊版 build 加回的舊欄位與索引 (冪等，相容三種資料庫) |
| V5 | 茶品屬性與沖泡建議 |
| V6 | 促銷、優惠碼與訂單折扣快照 |
| V7 | 修正預設茶品「梨山高山青」的名稱、分類與茶品屬性 (guarded data migration) |
| V8 | 聯絡表單備註欄放寬為 2000 字 (與 DTO 上限一致；原本超過 255 字會寫入失敗) |

### ADR-3：交易安全的快取 — after-commit 清除 + generation guard

- **背景**：UptimeRobot 每 5 分鐘打 `/api/products`；主機只有 512 MB；商品目錄與促銷是讀多寫少。
- **決策**：Caffeine 只有兩個有上限的快取 (`products` 16 entries / 10 分鐘、`activePromotions` 4 / 5 分鐘)，不用 `@Cacheable`，全部經過 `TransactionalCaches`：
  1. **提交後才清除**：清除登記為 `TransactionSynchronization`，rollback 不清；
  2. **generation counter**：快取被清除過的載入結果只回傳、不放進快取，避免經典的「提交前讀到舊值、清除後才放進快取」競爭；
  3. **有未提交修改的交易繞過快取**，未提交的資料永遠不會被快取。
  JPA entity listener 與 `InventoryService` 涵蓋所有寫入路徑；快取的值是 immutable (`List.copyOf`)，可安全地跨請求共用。
- **結果**：命中時不開交易、不取 DB 連線，本機 ~340 ms → ~20 ms。
- **取捨**：
  - `/api/products` 從記憶體回應後不再代表 DB 健康，所以監控改用 `/actuator/health`，Redis timeout 從預設 60 秒調為 2 秒 (實測停掉 Redis 約 2 秒回 `DOWN`)。
  - 本機快取在多實例時只能靠 TTL 收斂；優惠碼的 `used_count` 必須即時，不快取。

### ADR-4：限流 — Bucket4j + Redis，fail-open

- **背景**：登入、驗證碼、註冊、忘記密碼、聯絡表單，以及公開的計價 API (防止優惠碼被暴力猜測)。
- **決策**：Bucket4j token bucket，狀態存 Redis (多實例共用)；以 client IP 計算 (`forward-headers-strategy` 信任平台 proxy)；
  比對容器**解碼後**的路徑，`/api/auth/%6cogin` 繞不過；超過 → 429 + `Retry-After` + ProblemDetail。
- **取捨：fail-open**。Redis 故障或卡住時放行請求 (每分鐘一則 WARN)：限流是防濫用的保護層，不是唯一的安全邊界 (驗證碼、BCrypt、Email 驗證仍在)，
  選擇可用性優先。Lettuce 1 秒 timeout、斷線時直接拒絕命令、失敗後 10 秒內略過 Redis，故障只增加毫秒級延遲；已實測 Redis 停止與卡住 (blackhole socket) 兩種情況。

### ADR-5：金流 — 伺服器端計價、卡號不落地、回呼冪等

- 金額只由 `PricingService` 計算，前端送來的總額一律忽略；送給綠界的 `TotalAmount` 就是訂單應付金額。
- 卡號只在綠界頁面輸入，後端與前端都不經手；後端只產生簽章表單。
- 回呼：驗證 CheckMacValue 與 MerchantID → 比對金額 → **先鎖訂單、再鎖交易** (與取消 / 逾期相同順序) → 已處理過的交易直接回 `1|OK` (冪等)，唯一鍵是最後防線；取消後才到的付款自動退款。
- `mock` 模式在正式環境是安全風險 (任何人都能「付款」)：啟動時 WARN，`production` 模式拒絕使用公開的測試金鑰。

### 擴展路線圖：流量放大 100 倍時

| 瓶頸 / 風險 | 目前 | 下一步 |
|---|---|---|
| 熱門規格的單列寫入競爭 | 條件式 UPDATE (列鎖) | 有效期的**庫存保留** (reservation)，付款逾期自動釋放；必要時分段庫存 |
| ATM 訂單佔住庫存 | 下單即扣，最多 3 天後逾期取消 | 縮短保留時間、虛擬帳號自動對帳 |
| 本機快取在多實例間不一致 | Caffeine + after-commit 清除，多實例靠 TTL | Redis pub/sub 廣播失效，或集中式快取 + 本機 L1 |
| 排程在多實例重複執行 | 單實例 `@Scheduled` | ShedLock 或外部排程 |
| 通知信在重啟時遺失 | `AFTER_COMMIT` + `@Async` (at-most-once) | **Transactional Outbox** + 訊息佇列 (at-least-once + 冪等消費) |
| 重複下單 | 鎖購物車列，重送只成立一筆 | 另加 `Idempotency-Key` header (跨裝置、可重放回應) |
| 上傳的商品圖片 | 容器本機磁碟 (重新部署即消失) | 物件儲存 (S3 / R2) + CDN |
| 可觀測性 | health / info | Micrometer metrics、OpenTelemetry tracing、結構化 log、錯誤追蹤 |
| 驗證 | 24 小時 JWT (前端存 `localStorage`) | 短效 access token + refresh rotation (HttpOnly cookie)、管理員 2FA |

## Engineering war stories (STAR)

### 1. 正式環境 schema drift：加入購物車一律 500

- **S**：正式站 (TiDB) 每次加入購物車都 500：`Field 'weight' doesn't have a default value` (MySQL 1364)。
- **T**：找出根因並修好正式資料庫，同時不能破壞已遷移的資料，且要能在 MySQL / TiDB / H2 上執行。
- **A**：先排除假設：如果 V2 的 `DROP COLUMN` 失敗，Flyway 會讓應用程式無法啟動，所以 V2 一定成功了，欄位是**之後被加回去的**；
  最可能是舊版 build 以 `ddl-auto=update` 連上同一個資料庫。寫了冪等的 Java migration V4：以 JDBC metadata 檢查欄位、先刪除包含它的索引；
  外鍵仍需要的索引先建替代索引，避免 MySQL 把舊的唯一鍵縮成 `(cart_id, product_id)`，讓同一款茶的兩種規格無法同時放進購物車；
  另加 Flyway callback 處理 V2 之前就存在的舊索引。
- **R**：從兩種舊 schema 起點啟動整個應用程式並完成結帳的回歸測試，並在 MySQL 8 實機驗證；正式站恢復。
  教訓：正式環境一律 `ddl-auto=validate`，**絕不讓舊 build 連到已遷移的資料庫**。

### 2. 併發一致性：防超賣、lost update 與讀到舊實體

- **S / T**：庫存、優惠碼次數與訂單狀態都是多人同時操作的共享狀態，必須在競爭下仍然正確。
- **A**：見 ADR-1；並以測試重現了兩個隱藏問題後修正：
  - 後台儲存規格時，會把讀取當下的庫存寫回去，抵銷同時發生的扣庫存 (lost update) → `stock` 不可經由實體更新，只能走條件式 UPDATE。
  - 已取消的訂單可能被付款回呼改成已付款：open-in-view 讓同一請求先前讀到的訂單留在 persistence context，鎖定查詢回傳的是那個舊實體 → 上鎖後 `refresh(PESSIMISTIC_WRITE)`，訂單編號改用純量查詢取得。
- **R**：20 人搶最後一件 → 剛好 1 筆成功、19 筆 409；6 人同時使用限用 2 次的優惠碼 → 剛好 2 筆；顧客取消與管理員標記付款同時發生 → 只有一方成功；兩位管理員互相降級 → 至少保留一位管理員。

### 3. 交易安全的快取：避免 cache-aside 的競爭條件

- **S**：監控每 5 分鐘打一次商品 API，每次都是 ~340 ms 的冷查詢；主機只有 512 MB。
- **T**：加快取，但不能把舊資料或未提交的資料放進快取。
- **A**：見 ADR-3 (after-commit 清除、generation guard、髒交易繞過)。實作中又發現 Hibernate 的 auto-flush 會在 loader 執行**途中**登記清除，
  所以 loader 結束後再檢查一次是否有待清除的項目。
- **R**：~20 ms；每一種寫入路徑 (商品欄位、規格價格、庫存差額、茶品屬性、上下架、下單與取消、促銷) 都有「下一個請求就看到新值」的測試。
  也誠實處理了副作用：商品 API 不再代表 DB 健康，監控改用 `/actuator/health`。

### 4. iOS WebKit：首頁第二列以下全部消失

- **S**：iPhone 上首頁的茶卡被切在第二列，下方一片空白，只剩一個「了解更多」按鈕；桌機與 Android 正常。
- **T**：手邊沒有實機，要找出只在 WebKit 發生的版面問題。
- **A**：以量測取代猜測：`<body>` 高度只有一個視窗 (840 px)，內容卻有 3,414 px；截斷線剛好落在第二列。
  定位到 `html, body { height: 100%; overflow-x: clip }`：WebKit 會把 body 釘在一個視窗高，連垂直方向一起裁切。
- **R**：移除 `height: 100%`，需要滿版的區塊自己用 `min-height` (`svh` + `vh` fallback)，hero 改用 `isolation: isolate`；
  在 375 / 390 px 驗證，並把規則寫進專案規範避免再犯。

### 5. 綠界與 CORS 的整合陷阱

- **S / T**：金流整合要能被綠界驗證，也要在前後端分離 (Vercel ↔ Render) 的正式環境運作。
- **A / R**：
  - CheckMacValue 必須用 .NET 風格的 URL encode (空白轉 `+`、還原 `-_.!*()`)，以**綠界官方公布的範例**寫成測試，確保簽章與官方一致。
  - 只設 `ECPAY_ENABLED` 卻漏設 `BACKEND_URL` 時，付款表單的回呼網址會指向 localhost → 加上**啟動時 fail-fast 檢查**。
  - 後台新增的 `PATCH …/active` 在本機正常，但 CORS 允許的方法缺少 `PATCH`：正式環境 (跨網域) 的啟用 / 停用會全部被瀏覽器的 preflight 擋下 → 補上並寫 preflight 測試。

## 測試

`mvn test` 共 **290** 個測試 (JUnit 5、MockMvc、H2 + 同一套 Flyway migration；併發測試使用真實的執行緒與資料庫鎖)。不需要 MySQL；CI 另外提供 Redis service container。

| 範圍 | 測試數 | 代表性案例 |
|---|---:|---|
| 身分驗證、權限、限流 | 95 | 過期 / 竄改 / 孤兒 JWT；401 與 403 都是 ProblemDetail；兩位管理員互相降級的競爭；Redis 停止或卡住時限流 fail-open；log 不含 email 與 token |
| 訂單、庫存、狀態機 | 45 | 20 人搶最後一件；反向上鎖不死結；顧客取消 vs 管理員標記付款；重複送出只成立一筆；逾期未付自動取消並還原庫存 |
| Email 通知 | 38 | 交易提交後才寄 (rollback 不寄)；寄送失敗不影響訂單；Brevo / SMTP 錯誤訊息遮罩收件人與 API key |
| 商品、規格、後台、門市 | 37 | 樂觀鎖 version 衝突 409；庫存只能以差額調整並寫入庫存帳；圖片上傳以內容判斷格式、擋 decompression bomb |
| 計價、促銷、優惠碼 | 20 | 促銷 → 優惠碼的計價順序；6 人同時使用限 2 次的優惠碼；取消歸還使用次數；後台修改促銷下一個請求就生效 |
| 金流與物流 (綠界) | 18 | 官方 CheckMacValue 範例；回呼冪等；偽造簽章 / 金額不符被拒；取消後才到的付款自動退款；啟用信用卡時檢查公開網址 |
| 快取與監控 | 14 | after-commit 清除、generation guard、未提交資料不進快取；Actuator 只公開 health / info |
| 錯誤處理與其他 | 13 | 鎖競爭 → 409 retryable (不是 500)；DB / Redis 斷線 → 503；聯絡表單驗證 (公司名稱選填、備註 2000 字) |
| Schema 遷移 | 10 | V2 資料轉換；V4 清理 (含 V2 之前的舊索引、冪等)；種子檔與 V5 + V7 結果一致；V7 不覆蓋後台修改；從兩種舊 schema 啟動並結帳 |

前端另有 `CartStore` 的單元測試 (Karma + headless Chrome，見前端 README)。

## 本機開發

需求：JDK 17、Maven 3.9、Docker (或自備 MySQL 8 + Redis)。

```bash
cp .env.example .env     # 必填：DB_PASSWORD、JWT_SECRET (openssl rand -base64 64)、Email 設定 (見下方)
docker compose up -d     # MySQL 8 + Redis 7 (讀取同一個 .env：DB_PASSWORD 即 MySQL root 密碼)
mvn spring-boot:run      # http://localhost:8080；Flyway 建立 schema，空資料庫自動寫入 8 款茶與示範促銷
mvn test                 # 290 個測試，不需要 MySQL / Redis
```

- **Email**：預設 Gmail SMTP (`GMAIL_USERNAME` + 應用程式密碼，啟動時會測試連線，可設 `MAIL_TEST_CONNECTION=false` 略過)；
  或 `MAIL_PROVIDER=brevo` + `BREVO_API_KEY` + `MAIL_FROM_EMAIL`。
- **第一位管理員**：設定 `INITIAL_ADMIN_EMAIL`，該帳號完成 Email 驗證且系統中尚無管理員時自動升級。
- **信用卡 (模擬)**：`ECPAY_ENABLED=true` (預設 `ECPAY_MODE=mock`)。本機前後端都是 localhost 時 `BACKEND_URL` 用預設值即可；
  正式環境的前端是公開網址時必須設定 `BACKEND_URL`，否則應用程式會拒絕啟動 (避免付款表單指向 localhost)。
- 所有設定與預設值見 `.env.example`；`application.properties` 不含任何秘密。

## 部署

- `Dockerfile`：multi-stage (Maven 建置 → `eclipse-temurin:17-jre`)、non-root 使用者、`TZ=Asia/Taipei`、`-XX:MaxRAMPercentage=75`；安裝字型 (驗證碼以 AWT 繪製)。
- Render：health check path `/api/health`；必要的環境變數 `DB_URL` (或 `DB_HOST` 等，TiDB 需 `DB_SSL_MODE=REQUIRED`)、`DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`、
  `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` / `REDIS_SSL=true`、`MAIL_PROVIDER=brevo` + `BREVO_API_KEY` + `MAIL_FROM_EMAIL`、`FRONTEND_URL` (+ `CORS_ALLOWED_ORIGINS`)、`BACKEND_URL`。

## 專案結構

```
src/main/java/com/chrishsu/taiwanDivineCha/
  controller/ service/ (impl/) repository/ model/ dto/   分層架構
  pricing/        PricingService：促銷、優惠碼、運費
  cache/          TransactionalCaches、CacheInvalidatingEntityListener
  ratelimit/      Bucket4j filter、Redis / in-memory limiter
  payment/  logistics/   綠界簽章、回呼、mock 付款頁、退款
  notification/  mail/   訂單通知 (AFTER_COMMIT + @Async)、Brevo / SMTP transport
  security/  config/     JWT filter、SecurityConfig (唯一的 CORS 設定)
  web/            GlobalExceptionHandler、ProblemDetail
  bootstrap/      ProductSeeder、PromotionSeeder、初始管理員
src/main/java/db/migration/          V4 Java migration、Flyway callback
src/main/resources/db/migration/     V1–V3、V5–V7 SQL migrations
src/main/resources/seed/products.json  8 款預設茶 × 3 個散茶規格
```

## 已知限制與下一步

- 金流與物流是 mock：正式上線需要綠界正式商店、退款 API (目前正式模式退款為人工)、超商電子地圖與物流單；ATM 建議改用虛擬帳號自動對帳。
- 尚未串接**電子發票** (載具、捐贈碼、統編)，也還沒有退換貨流程與隱私權政策頁。
- 上傳的商品圖片存在容器磁碟，Render 重新部署會消失 → 物件儲存 + CDN。
- 沒有 OpenAPI 文件 (下一步：springdoc-openapi)；可觀測性只有 health / info。
- open-in-view 仍開啟 (已以上鎖後 `refresh` 處理其副作用)；關閉需要先整理 lazy loading 的讀取路徑。
