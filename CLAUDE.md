# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Spring Boot 3.2.5 / Java 17 REST backend for the Taiwan Divine Cha tea e-commerce site. The frontend is a separate Angular app whose origin comes from `FRONTEND_URL` (default `http://localhost:4200`; property `app.frontend.url`), used for CORS in `SecurityConfig` and for email links. Code comments are mostly Traditional Chinese.

## Commands

There is no Maven wrapper; use a system `mvn`.

```bash
mvn spring-boot:run          # run the app (port 8080)
mvn clean package            # build the jar
mvn test                     # run all tests
mvn test -Dtest=ClassName#methodName   # run one test
```

**CI:** `.github/workflows/ci.yml` runs `mvn -B test` (JDK 17, Maven cache, a Redis service container) on every push and PR, and uploads the surefire reports when it fails. Tests need no MySQL (H2 + Flyway).

**Configuration / secrets:** `application.properties` holds no secrets, only `${ENV_VAR}` placeholders. It also imports `./.env` (`spring.config.import=optional:file:.env[.properties]`), so for local runs copy `.env.example` → `.env` (git-ignored) in the backend root. Real environment variables override `.env`. Required, with no default: `DB_PASSWORD` and `JWT_SECRET`, plus the mail settings for the chosen provider: `GMAIL_USERNAME` + `GMAIL_APP_PASSWORD` for `MAIL_PROVIDER=smtp` (default), or `BREVO_API_KEY` + `MAIL_FROM_EMAIL` (falls back to `GMAIL_USERNAME`) for `brevo` (see **Email delivery**). `JWT_SECRET` must be **Base64** and at least 256 bits, because `JwtUtil` Base64-decodes it (`openssl rand -base64 64`). The optional ones and their defaults are listed in `.env.example` (including `ORDER_UNPAID_EXPIRY_DAYS`, `ORDER_EXPIRY_JOB_ENABLED` and `ORDER_EXPIRY_CRON` for the unpaid-order job). Never put real values back into `application.properties`.

Runtime dependencies that must be running locally:
- MySQL (`DB_HOST`:`DB_PORT`, default `localhost:3306`), database `taiwan_divine_cha`
- Redis (default `localhost:6379`; stores login captchas under `captcha:<id>` keys)
- Gmail SMTP (default `MAIL_PROVIDER=smtp`): `mail.test-connection` (`MAIL_TEST_CONNECTION`, default true) checks it at startup, so startup fails if SMTP is unreachable or the credentials are wrong. The sender address is `spring.mail.username`. Not needed with `MAIL_PROVIDER=brevo`.

**Deployment (Docker → Render / Railway):**
- `Dockerfile` is multi-stage: `maven:3.9-eclipse-temurin-17` runs `mvn package -DskipTests` (dependencies are cached in their own layer), then the `eclipse-temurin:17-jre-jammy` runtime takes over.
- The runtime installs `fontconfig` + `fonts-dejavu-core`, because the captcha draws text with AWT and slim JREs ship no fonts. Without them the captcha fails.
- It runs as the non-root user `app` with `APP_UPLOAD_DIR=/app/uploads`, `TZ=Asia/Taipei` and `-XX:MaxRAMPercentage=75 -Djava.awt.headless=true`.
- `.dockerignore` keeps `.env`, `target/` and `uploads/` out of the build context.
- **Environment overrides:**
  - `server.port=${PORT:${SERVER_PORT:8080}}`.
  - `DB_URL` (a full JDBC URL) or `DB_HOST`/`DB_PORT`/`DB_NAME`, plus `DB_SSL_MODE` (default `PREFERRED`; set `REQUIRED` for a managed MySQL that enforces TLS).
  - `REDIS_PASSWORD` and `REDIS_SSL` (`true` for Upstash).
  - `MAIL_HOST`/`MAIL_PORT`/`MAIL_TEST_CONNECTION` (SMTP only).
  - **Mail on Render:** the free tier blocks outbound SMTP (25/465/587), so set `MAIL_PROVIDER=brevo` + `BREVO_API_KEY` + `MAIL_FROM_EMAIL` (a sender verified in Brevo); `GMAIL_*` can then stay unset.
  - `CORS_ALLOWED_ORIGINS` (comma separated; `setAllowedOriginPatterns`, so `https://x-*.vercel.app` works; default `FRONTEND_URL`).
- **Uploads:** a container's filesystem is ephemeral. Mount a persistent disk or volume at `/app/uploads`, or uploaded images disappear on every deploy.
- **Health check:** `GET /api/health` → `200 {"status":"UP"}` (`HealthController`, public, no DB query). Set it as the platform's health check path.
- **Fresh-database bootstrap** (package `bootstrap/`, both `ApplicationRunner`s, so they run after Flyway has created the schema):
  - `ProductSeeder` (`@Order(1)`, `SEED_PRODUCTS_ENABLED`, default true): if `products` is **completely empty** (delisted rows count too), it inserts the 8 default teas from `resources/seed/products.json`, active, keeping the fixed `createdDate`s so the storefront order matches. If any product exists it does nothing, so admin edits are never overwritten.
    - Each seed product carries its `variants` (`SeedVariant`: SKU, type, label, grams, price, stock): `<id>-LL150` 「150g (四兩)」, `<id>-LL300` 「300g (半斤)」, `<id>-LL600` 「600g (一斤)」. The seeder writes an `INITIAL` ledger row per variant. `products.json` is the only seed source (the old `sql/` files are gone); `ProductSeederTest` checks the SKUs are unique and valid.
    - `Product.onCreate` keeps a preset `createdDate` (null → now) for this.
  - `PromotionSeeder` (`@Order(3)`, `SEED_PROMOTIONS_ENABLED`, default true): when `promotions` is empty it adds 「品茗三件組優惠」 (MIN_QUANTITY 3 × `LOOSE_LEAF`, −NT$200, priority 10); when coupon `TEA100` doesn't exist it adds it (−NT$100 on orders ≥ NT$1,000, 1000 uses). Existing rows (even deactivated) are never touched.
  - **Initial admin** (`INITIAL_ADMIN_EMAIL` → `app.initial-admin-email`, blank = off; matched case-insensitively). `InitialAdminPolicy.promoteIfEligible` promotes only when the account's **email is verified** and there is **no ADMIN yet**.
    - Requiring verification means nobody can claim the role by registering the address first.
    - Requiring that no admin exists means a later demotion in the back office sticks across restarts.
    - It is checked at startup (`InitialAdminRunner`, `@Order(2)`) and when the email verification completes in `AuthServiceImpl.resetPassword` (not on a plain password reset).
    - Logs contain only the user id.

**Tests** (JUnit 5, `spring-boot-starter-test`, H2 test-scoped). `src/test/resources/application.properties` **replaces** the main properties file on the test classpath, so any new property the app needs at startup must be added there too. Flyway runs the real migrations against H2 (`MODE=MySQL`), so the test schema is the production schema. It defines H2, a dummy `jwt.secret`, `app.frontend.*`, mail (`mail.provider=smtp` against a dead `localhost:2525`, `mail.test-connection=false`, blank Brevo/sender settings), `app.orders.expiry-job.enabled=false` (no scheduler in tests), `app.seed.products.enabled=false`, `app.seed.promotions.enabled=false` (tests create their own promotions/coupons and must delete them), a blank `app.initial-admin-email`, `app.rate-limit.enabled=false` + `store=memory` (no Redis; `RateLimitTest` turns it on), and **mock ECPay enabled** (`app.payment.ecpay.enabled=true`, `mode=mock`, `app.backend.url=http://localhost:8080`). Redis is configured but never contacted unless a test exercises captcha logic.
- MockMvc's `getContentAsString()` decodes as ISO-8859-1 when the response has no charset; use `getContentAsString(StandardCharsets.UTF_8)` before parsing JSON with Chinese text (e.g. a signed checkout form).
- `SecurityConfigTest`: `@SpringBootTest` + MockMvc with all services `@MockBean`'d. It asserts each route rule and CORS. Unauthenticated requests get **401** and under-privileged ones **403**, both as ProblemDetail bodies (`securityRejectionsAreProblemDetails`, `forbiddenIsAProblemDetail`). It also checks that the ECPay callbacks and `GET /api/payments/config` are public while checkout and the logistics simulation are not. Update this test whenever you change `SecurityConfig`.
- `security/AuthFlowTest`: real users in H2 and the real filter chain (only captcha validation is mocked). It covers login status codes and messages, and expired/malformed/orphaned JWTs on protected, public and login endpoints, plus `validate-token`. Protected-endpoint checks use `GET /api/cart`, which creates a cart row, so delete carts before users in cleanup.
- `service/RegistrationRecoveryTest`: resending verification email for unverified accounts (register, forgot-password, cooldown, old link invalidated) and log hygiene via `OutputCaptureExtension`. `EmailService` is `@MockBean`.
- `controller/ProfileControllerTest`: `GET`/`PUT /api/auth/profile` with a real JWT. It checks that `isProfileCompleted` is derived from the name, that a client-sent value is ignored, and that `role` is returned but can't be changed through `PUT`.
- `controller/ResetPasswordControllerTest`: covers the password rule on `POST /reset-password` (an invalid password returns 400 with `message` and does not consume the token), plus the Chinese token-error messages.
- `constant/PasswordPolicyTest`: a plain unit test listing valid and invalid password examples.
- `controller/OrderControllerTest`: the real cart → order flow. It checks server-side pricing (a client `totalAmount` or card fields are ignored), the stock decrement, that the cart is cleared, a full rollback when stock runs out (409), Chinese validation messages, that a double submit creates one order, and that only the owner can GET an order. It deletes orders → carts → users after **each** test, because other test classes `deleteAll()` users and a leftover order would break them on the foreign key. It also covers `GET /api/orders` (own orders only, newest first) and `paymentDeadline`.
- `controller/AdminOrderControllerTest`: `/api/admin/orders` with real ADMIN and USER JWTs. It covers 401/403, the full 宅配 flow (paid → shipped with a tracking number → completed) and the 超商 flow (completing marks it paid), 409 on a disallowed change, timestamps and history rows, a cancel requiring a reason and restoring stock exactly once (including two concurrent cancels), and search filters, sorting and paging.
- `controller/OrderSelfCancelTest`: `POST /api/orders/{n}/cancel` (`EmailService` is `@MockBean`). It checks:
  - a successful self-cancel: stock restored, a `CUSTOMER` history row with the user, the `CANCELLED` email with the reason, `customerCancellable` flipping to false;
  - the default reason when the body is missing or blank;
  - 400 for a reason over 200 characters;
  - 409 for paid, shipped 超商 and already-cancelled orders;
  - 404 for another user's or an unknown order; 401 when anonymous;
  - a customer cancel racing an admin `MARK_PAID`: exactly one wins, and stock stays consistent.
- `controller/AdminUserControllerTest`: `/api/admin/users`. It covers:
  - 401/403 for anonymous and regular users;
  - the list: newest first, no password or token fields, the `self` flag, keyword search on email/name (case-insensitive, `%` escaped), the role filter, paging, and 400 for an invalid role;
  - promote/demote taking effect on the user's next request with the same JWT, and the log containing only ids;
  - self-change → 409;
  - the last-admin guard → 409, tested by a service call with a stale admin principal;
  - two admins demoting each other concurrently → exactly one succeeds and one admin remains;
  - 404, 400 and no-op changes.
- `store/CsvStoreCatalogTest`: a unit test of the bundled catalog (81 sample stores, 27 per chain, 6 cities). It covers filters by chain, city and district; keyword matching on name, address and store id (ignoring spaces, case, and 臺/台); the result cap; `find`; and CSV validation errors with line numbers.
- `controller/StoreControllerTest`: the public `GET /api/stores` and `/api/stores/cities` (no auth), the filters, and 400 for an unknown chain.
- `service/OrderExpiryServiceTest`: backdates `created_date` via `JdbcTemplate`. It checks that only overdue unpaid ATM orders are cancelled (with stock restored and a `SYSTEM` history row), and that running it again changes nothing.
- `util/OrderTransitionsTest`: the status-flow table (allowed actions per delivery method and status).
- `controller/ProductControllerTest`: the public catalog. It returns only active products in creation order, accepts `category` as a Chinese name or an enum name, and returns 404 with a Chinese message for hidden or unknown products.
- `controller/AdminProductControllerTest`: `/api/admin/products` + `/api/admin/variants`. It covers 401/403, create with variants (validation, duplicate id / SKU → 409, duplicate SKU in one request → 400, `INITIAL` ledger rows), adding a variant, the optimistic-lock version on variant edits (stale → 409), stock adjustments by delta (never below 0, ledger `ADMIN_ADJUST` with note, ledger sum == stock), the low-stock list, delisting a product or a variant (hidden from the storefront, 404 in the cart, 409 at checkout), search, and that the cart validates `variantId`.
- `controller/AdminProductImageUploadTest`: `RANDOM_PORT` + MockMvc, with uploads in a temp dir (`@DynamicPropertySource app.upload.dir`). It covers:
  - PNG, JPEG and WebP uploads stored as `<uuid>.<ext>` and served anonymously by `GET /uploads/...`, with a 30-day `Cache-Control` and `nosniff`;
  - a path-traversal filename that ends up stored safely;
  - the extension coming from the content, not the declared name;
  - 400 for text renamed to `.png`, a GIF, a non-image MIME type, a truncated file, an empty file, and a missing part;
  - 400 for oversized dimensions, rejected before decoding;
  - 413 from the service check, and a **real Tomcat** 413 JSON for a 6 MB upload;
  - 401/403, and 404 for an unknown file.
- `support/OrderFixtures`: shared helper for order tests (users with a role, products, cart + `POST /api/orders`, and cleanup in FK order).
- `notification/OrderEmailComposerTest`: a plain unit test of the order email content (items, totals, ATM account and deadline, pickup wording, tracking number, cancel reason and refund wording, HTML escaping).
- `notification/OrderNotificationTest`: `EmailService` is `@MockBean`. It checks that an email goes to the **member account email** on create, paid, shipped and cancel (including the system expiry cancel); that complete sends none; that a rolled-back order sends none; and that a failing email keeps the order and status and never logs the address. Emails are async, so the test polls.
- `controller/ContactUsControllerTest`: DTO validation messages (ProblemDetail with `detail`, `message` and `errors.<field>`), and that a client-supplied `id` can't overwrite an existing row.
- `bootstrap/ProductSeederTest`: an empty table gets the 8 teas with 3 SKUs each (active, in seed order via `GET /api/products`, `minPrice`/`totalStock`, `INITIAL` ledger rows); a second run never overwrites edits; any existing product (even delisted) skips the seed; the seed file's SKUs are unique and valid.
- `db/FlywayMigrationTest`: a standalone H2 migrated to V1, legacy rows inserted (products with price/stock/weight, cart rows by weight, old order items), then migrated to the latest version. It asserts the three variants per product (600g keeps price and stock, 300g/150g priced ×0.5/×0.25 with stock 0), the ledger, the cart mapping (unsupported weights dropped), the order-item backfill and the constraints.
- `service/InventoryConcurrencyTest`: 20 buyers racing for the last unit → exactly one 201 and 19 × 409, stock 0, ledger consistent; cancel writes `CANCEL`; two carts locking variants in opposite order don't deadlock; variants of one product keep separate stock.
- `ratelimit/RateLimitTest` (`@TestPropertySource` enables the in-memory limiter, login 3/h, contact 2/h): 429 + `Retry-After` + ProblemDetail after the limit, separate buckets per rule, unlisted endpoints and CORS preflight unaffected, and the Redis limiter **failing open** both when Redis refuses connections and when it hangs (a blackhole socket: first call allowed in < 5 s, the next one skips Redis in < 100 ms).
- `web/GlobalExceptionHandlerTest` (standalone MockMvc + a throwing controller): lock contention → 409 `lock-conflict` + `Retry-After: 1` + `retryable` (never 500); optimistic lock → 409 `concurrent-update`; data-integrity → 409 without the SQL text; Redis/DB outage → 503 + `Retry-After`; `ResponseStatusException` reason → `detail`/`message`; unexpected errors → generic 500 with no internals; missing/mistyped parameters and 405 translated.
- `payment/CheckMacValueTest`: ECPay's published SHA256 example (stage HashKey/IV from developers.ecpay.com.tw/?p=2902), tamper detection, the MD5 variant.
- `payment/EcpayPaymentFlowTest` (mock ECPay): card order → signed checkout form → notify → `PAID` with a `SYSTEM` history row; re-sent notifies return `1|OK` without reprocessing; forged MAC / wrong amount / unknown trade rejected; a failed payment then a retry (`T2`); cancelling a paid card order → `REFUNDED` with the transaction refunded and stock restored; a payment arriving after cancellation → refunded, order stays cancelled; checkout rules (ATM order 409, other user 404, anonymous 401, admin `MARK_PAID` on a card order 409); the mock payment page (renders, rejects a tampered form, completes and redirects 303 to `/order-complete/<n>`).
- `logistics/EcpayLogisticsCallbackTest`: arrived → `storeArrivedAt`; picked up → `COMPLETED` once (re-sent callback ignored); returned → `CANCELLED` with stock restored; forged MAC / unknown order rejected; the admin simulation endpoint (mock only, 403 for users).
- `bootstrap/InitialAdminTest` (`app.initial-admin-email=  Boss@Example.COM `): verification promotes the configured email (case-insensitive) and logs only the id; other emails, an existing admin, or a plain password reset don't promote; startup promotes a verified account, waits for an unverified one, doesn't re-promote after a demotion, and a blank setting is off.
- `mail/BrevoMailTransportTest` (no Spring; `MockRestServiceServer` bound to a `RestClient.Builder`): the exact JSON payload, `api-key`/`Content-Type`/`Accept` headers and URL; the verification template sent through Brevo; a blank sender name omitted; 400 (addresses in Brevo's message redacted), 401 (an echoed API key redacted), 502 with an HTML body (status only), and a timeout all become a `MailDeliveryException` with no cause. Logs never contain an address or the key, even with RestClient DEBUG logging on (request records redact their `toString()`).
- `mail/SmtpMailTransportTest` (mock `JavaMailSender`): EmailServiceImpl still hands a `MimeMessage` to `JavaMailSender` (from, to, UTF-8 subject, HTML unchanged); SMTP errors containing an address become `SMTP delivery failed (<exception types>)`.
- `mail/MailConfigTest` (`ApplicationContextRunner`, only `MailConfig`, an unreachable `JavaMailSenderImpl`): smtp is the default; smtp with `mail.test-connection=true` fails startup; brevo with blank Gmail credentials and the check on still starts (never connects); the sender falls back to `spring.mail.username` and the default name; a missing API key, a missing sender or an unknown provider fails fast.
- `mail/BrevoProviderStartupTest`: the whole app boots with `mail.provider=brevo`, blank Gmail credentials and `mail.test-connection=true` against the dead test SMTP port.
- `notification/OrderNotificationListenerTest`: the failure log shows a `MailDeliveryException`'s (sanitized) message, and only the type for anything else.
- `UserTest`: role → authority mapping. `TaiwanDivineChaApplicationTests`: context load.

## Architecture

Base package `com.chrishsu.taiwanDivineCha`. It uses a standard layered layout: `controller` → `service` (interfaces) → `service/impl` → `repository` (Spring Data JPA) → `model` (JPA entities). DTOs in `dto/`, with Lombok used throughout.

**Auth flow (stateless JWT):**
- `config/ApplicationConfig` defines the `UserDetailsService` (looks up by **email**), BCrypt encoder, and `DaoAuthenticationProvider`.
- `model/User` implements `UserDetails` directly. `getUsername()` returns the email, and `isEnabled()` returns `isEmailVerified`, so unverified users can't authenticate. `getAuthorities()` returns `ROLE_<role>` from the `role` column (`constant/Role`: `USER` default, `ADMIN`). Admins manage roles in the back office (`/api/admin/users`, see **Members & roles** below). The very first admin comes from `INITIAL_ADMIN_EMAIL` (see **Fresh-database bootstrap**), or manually: `UPDATE users SET role='ADMIN' WHERE email=...`. Roles are read from the DB on every request (the filter reloads the user), not from the JWT. The login response and `GET /api/auth/profile` also return `role`, but only so the frontend can show the admin link; `PUT /profile` ignores it.
- `security/JwtAuthenticationFilter` reads `Authorization: Bearer <token>`, validates it via `security/JwtUtil` (secret/expiry from `jwt.secret`, `jwt.expiration.ms`), and sets the SecurityContext. An expired, malformed or badly signed token, or one for a deleted or unverified user, is **ignored** rather than thrown: the request continues unauthenticated, so public endpoints still work and protected ones return 401.
- Controllers get the current user via `@AuthenticationPrincipal User user`.
- `config/SecurityConfig` holds the route rules and the **only** CORS config. Don't add `@CrossOrigin` to controllers.
  - Public: **GET** `/api/health`, **GET** `/uploads/**` (uploaded product images), **GET** `/api/stores/**` (convenience-store lookup), **POST** `/api/cart/preview` (guest cart pricing), and `/api/auth/` `login`, `register`, `validate-token`, `captcha`, `check-email`, `forgot-password`, `reset-password` and `validate-reset-token`, plus `/api/contactUs`, `/error`, and **GET only** on `/api/products/**` and `/api/categories/**`.
  - Non-GET `/api/products/**` and `/api/categories/**` require `ROLE_ADMIN` as a safety net (the public `ProductController` is read-only; product management lives under `/api/admin/products`).
  - `/api/admin/**` (back office) requires `ROLE_ADMIN`.
  - **Everything else requires a JWT**, so a new public endpoint must be added to this list.
- **Registration / email verification:** there is no `verify-email` endpoint, by design.
  - `POST /register` creates an unverified user with no password and stores an `emailVerificationToken` (24h). An already **verified** email → 409.
  - **Resend:** for an existing **unverified** email, both `POST /register` and `POST /forgot-password` issue a fresh verification token (the old link stops working) and resend the verification email (`AuthServiceImpl.issueEmailVerification`). A 60s cooldown (`EMAIL_RESEND_COOLDOWN`) applies to **both** verification and password-reset emails: within it the call still reports success but sends nothing and keeps the existing token. This lets an account whose link expired recover; the frontend register tab blocks existing emails, so users reach it through 忘記密碼.
  - It emails a link to `${app.frontend.resetPasswordUrl}<token>`, the same frontend `reset-password/:token` page used for forgot-password.
  - `POST /reset-password` accepts **either** token type. With a verification token it sets the password and marks the email verified. With a reset token (10 min) it only changes the password.
  - `GET /validate-reset-token` only recognizes reset tokens.
  - **Password rule:** `constant/PasswordPolicy` is the single backend source: 8–64 characters, with upper and lower case, a digit, and one of `@$!%*?&`, and no other characters. The 64 cap keeps passwords under BCrypt's 72-byte limit. `ResetPasswordRequest` applies it through `@Pattern(regexp = PasswordPolicy.REGEX)`, and `resetPassword()` checks it again **before** touching the token. Login does not check it. It is mirrored in frontend `core/validators/password-policy.ts`, so **change both**.
- `POST /validate-token` is public and returns `{isValid: <principal != null>}`, so it reflects whether the request's JWT is valid.
- **Login errors** (`AuthController.login`): wrong captcha → 401; wrong password or unknown email → 401 with one shared message; unverified email (`DisabledException`) → 403. Errors are thrown as `ResponseStatusException` and rendered as ProblemDetail (Chinese `detail`/`message`) by `GlobalExceptionHandler`. Login is rate-limited (`login` rule). Catch Spring's `org.springframework.security.authentication` exceptions here. (A custom `BadCredentialsException` and a duplicate, unused `AuthService.loginUser` once caused every wrong password to be a 500 and hid `isProfileCompleted` from the real login response. Both have been removed. Keep a single login path in `AuthController`.)
- Login requires a captcha. `GET /api/auth/captcha` generates it and stores it in Redis, and login verifies it.
  - The captcha id is sent both as an HttpOnly `captchaId` cookie (path `/api/auth`) and as the `X-Captcha-Id` response header, which `SecurityConfig` CORS exposes.
  - Login reads `LoginRequest.captchaId` first and falls back to the cookie. Cross-origin deployments (Vercel + Render) need the body value, because browsers block the third-party cookie.
  - `AuthFlowTest` covers this header-then-body flow without a cookie.
- **First-login profile:** a successful login returns `AuthenticationResponse {token, isProfileCompleted, role}`. When it is `false`, the frontend sends the user to the personal center to enter a name. The server alone derives `isProfileCompleted` in `PUT /api/auth/profile`: true iff the trimmed name is non-blank, a blank name is stored as `null`, and any client-sent value is ignored.

**Schema & migrations (Flyway):** `spring.jpa.hibernate.ddl-auto=validate`, so Hibernate never changes the schema; it only checks the entities against it at startup. Every schema change is a new `src/main/resources/db/migration/V<n>__<name>.sql` (never edit an applied one), or a Java migration in `src/main/java/db/migration/` when the change must first inspect the schema. The SQL must run on MySQL 8, TiDB (production) and H2 `MODE=MySQL`, because the tests use the same migrations.
- `V1__baseline.sql`: the schema as it was when Flyway was introduced. `baseline-on-migrate=true` + `baseline-version=1` mark an **existing** database as V1 without running it; a fresh database runs it.
- `V2__product_variants.sql`: `product_variants` + `inventory_movements`; converts each product into three loose-leaf variants (600g keeps the old price and stock; 300g/150g at ×0.5/×0.25, stock 0), moves `cart_item` to `variant_id` (rows with unsupported weights are dropped), backfills `order_items.variant_id/sku/variant_label`, and drops `products.price/stock/weight`.
- `V3__payments_and_logistics.sql`: `payment_transactions` (unique `(provider, merchant_trade_no)` and `(provider, trade_no)`), `logistics_events` (unique `(provider, logistics_id, rtn_code)`), both `ON DELETE CASCADE` to `orders`; `orders.refunded_at`, `orders.store_arrived_at`.
- `V4__cleanup_legacy_columns` is a **Java migration** (`src/main/java/db/migration/`), because MySQL 8 has no `DROP COLUMN IF EXISTS` and H2 has no `PREPARE`/`EXECUTE`. It uses JDBC metadata (`LegacySchemaCleanup`) to drop `cart_item.weight` and `products.price/stock/weight` if they still exist, after dropping any index containing them, and makes `order_items.weight` nullable. It is idempotent and a no-op on a fresh V1→V4 database. Cause: production (TiDB) had `cart_item.weight INT NOT NULL` again after V2, so every add-to-cart failed with 1364 "Field 'weight' doesn't have a default value" → 500. V2 itself can't have failed (the app wouldn't start), so the column was most likely re-added by an older build running `ddl-auto=update` against the same database. **Never point an older build at a migrated database.**
  - If an index can't be dropped because a foreign key needs it (MySQL/TiDB), a plain replacement index on the remaining columns (`idx_v4_<table>_<cols>`) is created first. Simply dropping the column would make MySQL shrink a legacy unique key to `(cart_id, product_id)`, blocking two sizes of one tea in a cart.
  - `LegacyIndexesBeforeV2Callback` (Flyway `BEFORE_EACH_MIGRATE` for V2, registered as a bean in `config/FlywayConfig`; standalone `Flyway` instances in tests must add it too) drops legacy indexes containing those columns, so V2's `DROP COLUMN` doesn't fail on H2/TiDB when an old composite index like `(cart_id, product_id, weight)` exists. Callbacks don't change migration checksums.
- `V5__tea_profiles.sql`: nullable tea columns on `products` (`roast_level`, `oxidation_level`, `caffeine_level`, `flavor_tags` (comma-separated enum names), `hot_water_temp_c`, `hot_tea_grams`, `hot_water_ml`, `hot_steep1..3_seconds`, `cold_tea_grams`, `cold_water_ml`, `cold_steep_hours`) and UPDATEs that fill the 8 default teas by id. A fresh database has no products yet at that point, so `ProductSeeder` writes the same values from `seed/products.json`; `FlywayMigrationTest.v5FillsTheDefaultTeasExactlyLikeTheSeedFile` keeps the two identical, so **change both**.
- `V6__promotions_and_coupons.sql`: `promotions` (rule `MIN_QUANTITY`/`MIN_AMOUNT`, optional `variant_type` scope, `FIXED_AMOUNT`/`PERCENTAGE` + `max_discount_amount`, `active`, `start_at`/`end_at`, `priority`), `coupons` (unique uppercase `code`, discount, `min_order_amount`, `usage_limit` (NULL = unlimited), `used_count` CHECK ≥ 0, `active`, dates) and order snapshot columns `subtotal_amount` (backfilled = `total_amount`), `promotion_name`, `promotion_discount`, `coupon_code`, `coupon_discount`, `shipping_fee`. The demo rows come from `PromotionSeeder`, not SQL, so tests stay discount-free.
- `db/FlywayMigrationTest` checks the V2 data conversion, the V4 cleanup (columns re-added after V2, a pre-V2 weight unique key, idempotence); V2 was also verified against a copy of a legacy MySQL database, and V4 + the callback on MySQL 8 (including the FK-needed index path). `db/LegacySchemaCartCheckoutTest` boots the whole app on both legacy starting points and adds the migrated 600g SKU to the cart and checks out.
- Timestamps are set via `@PrePersist`/`@PreUpdate` (JPA auditing is not enabled), and the timezone is Asia/Taipei (GMT+8).

**Variants (SKUs) & inventory:**
- `model/ProductVariant` (table `product_variants`): unique `sku`, `type` (`constant/VariantType`: `LOOSE_LEAF` 散茶, `TEA_BAG` 茶包, `GIFT_BOX` 禮盒), `label` (e.g. 「150g (四兩)」), optional `netWeightGrams`, an explicit `price`, `stock` (DB `CHECK stock >= 0`), `lowStockThreshold`, `sortOrder`, `active`, and a JPA `@Version`. **Price and stock live only on variants**; `ProductDto` exposes `variants`, `minPrice` and `totalStock` (active variants only). There is no weight multiplier anywhere (`WeightPricing` was removed).
- **Cart:** `POST /api/cart/items {variantId, quantity}`, `PUT /api/cart/items {variantId, quantity}`, `DELETE /api/cart/items/{variantId}`, `GET /api/cart`, plus:
  - `POST /api/cart/preview {items?, couponCode?}` (**public**, rate rule `cart-preview` 120/5 min): with `items` it prices a guest cart (duplicates summed, unknown variant ids omitted from `lines`, delisted lines listed with `active=false` but not priced); without `items` it prices the caller's server cart (anonymous → 400). Returns `CartPreviewDto` (`lines` as `CartItemDto`, `totalQuantity`, `itemsSubtotal`, `promotion`, `promotionDiscount`, `promotionHint`, `coupon`, `couponDiscount`, `couponError`, `shippingFee`, `finalTotal`).
  - `POST /api/cart/merge {items}` (auth): adds the guest lines to the member cart under the cart row lock; quantities are summed and capped at stock (and 999); delisted, sold-out and unknown variants are skipped. Returns `{cart, mergedCount, notices[]}` with Chinese notices. Cart items are keyed by `(cart, variant)`. A delisted product **or** variant → 404 on add, 409 on quantity change.
- **Every stock change goes through `service/impl/InventoryService`** (`@Transactional(propagation = MANDATORY)`, so it always joins the caller's transaction): `deductForOrder`, `restoreForOrder`, `adjust` (admin delta) and `recordInitial`. Each runs a conditional `UPDATE … SET stock = stock + :delta WHERE id = :id AND stock + :delta >= 0` (0 rows → 409 with the remaining stock) and appends an `inventory_movements` row (`delta`, `stockAfter`, `reason` = `INITIAL`/`ORDER`/`CANCEL`/`EXPIRY`/`ADMIN_ADJUST`, order number, actor id, note). **Invariant: `stock == SUM(delta)` per variant.**
  - `ProductVariant.stock` is mapped `updatable = false`: entity writes (the admin variant edit merges a detached copy, list/delist uses dirty checking) can never write back a stock value read earlier, which would undo concurrent order deductions. The initial stock is still written by the INSERT. After such a save, `entityManager.refresh` the entity to return the real stock. Tests that need to fake stock must use SQL (`JdbcTemplate`), not `setStock` + `save`.
- Orders lock and decrement variants **in ascending `variantId` order** (cancel restores in the same order), so two carts with the same variants in different orders can't deadlock.
- Admin edits of a variant send the `version` they read; a mismatch → 409 「此規格已被其他人修改，請重新整理後再試。」 (`AdminProductServiceImpl.updateVariant` detaches the entity and sets the form's version so Hibernate's flush check also catches races).

**Products:**
- The primary key is a string slug (e.g. `sanxia-biluochun`), not a generated id. It can't change after creation, because variants reference it by FK and order items copy it.
- `detailImages` and `features` are `List<String>` persisted as JSON text via `converter/StringListConverter`.
- `category` is the `constant/ProductCategory` enum: `GREEN_TEA` 綠茶, `CHIN_TEA` 青茶, `OOLONG_TEA` 烏龍茶, `BLACK_TEA` 紅茶. `ProductCategory.fromValue` accepts the enum name or the Chinese name. The existing MySQL column is still an `ENUM(...)` created before `@JdbcTypeCode(VARCHAR)` was added, so a new category needs a manual `ALTER TABLE`.
- **Tea attributes (V5):** `Product` embeds `TeaProfile` (`constant/RoastLevel` NONE/LIGHT/MEDIUM/HEAVY, `OxidationLevel` UNFERMENTED/LIGHT/MEDIUM/HEAVY/FULL/POST_FERMENTED, `CaffeineLevel` CAFFEINE_FREE/LOW/MEDIUM/HIGH, `List<FlavorTag>` via `converter/FlavorTagListConverter`: FLORAL, FRUITY, HONEY, CREAMY, ROASTED, WOODSY, FRESH_GRASS, NUTTY, SPICED), `HotBrewGuide` and `ColdBrewGuide`; each is `null` when its columns are empty (e.g. a gift box). `ProductDto` exposes `teaProfile` (`dto/TeaProfileDto`) and `brewGuide` (`dto/BrewGuideDto` with `hot {waterTempC, teaGrams, waterMl, infusionSeconds[3]}` and `cold {teaGrams, waterMl, steepHours}`). The same DTOs carry the validation (Chinese messages; flavors 1–5, hot 60–100 °C / 1–30 g / 50–1000 ml / 5–600 s, cold 1–50 g / 100–3000 ml / 1–24 h), mirrored in frontend `product-rules.ts`. `ProductMapper.applyTeaProfile` (whole replace, `null` clears, duplicate tags merged) is shared by create, the tea-profile endpoint and the seeder. Enum names and labels must match frontend `core/models/tea-profile.model.ts`.
- `active` (DB default true) is listed vs delisted. There is no hard delete (products or variants), because carts, the ledger and orders reference them.
- **Public** `GET /api/products[?category=]` and `GET /api/products/{id}` (`ProductService`) return only active products, ordered by `createdDate`. A hidden or unknown product → 404.
- **Back office** `/api/admin/products` (`AdminProductService`):
  - list with `q` / `category` / `active` filters;
  - `POST` create (`AdminProductRequest` with `variants` (1–20, `AdminVariantRequest`), Chinese validation; duplicate id or SKU → 409);
  - `PUT /{id}` update of the product fields only (never the id, variants or stock);
  - `PUT /{id}/active {active}`;
  - `PUT /{id}/tea-profile {teaProfile, brewGuide}` (`TeaProfileRequest`): replaces both, `null` clears. `POST` create also accepts them; `PUT /{id}` never touches them, so an older admin page saving a product can't wipe a profile;
  - `POST /{id}/variants` → 201 (`Location: /api/admin/variants/{id}`);
  - `POST /images` (multipart `file`) → `{url: "/uploads/products/<uuid>.<ext>"}`. See **Image uploads** below.
  - **`/api/admin/variants`** (`AdminVariantController`): `GET /low-stock` (active variants of active products with `stock <= lowStockThreshold`), `PUT /{id}` (needs `version`), `PUT /{id}/active`, `POST /{id}/stock {delta, note?}` (ledger `ADMIN_ADJUST`), `GET /{id}/movements?page&size` (newest first, max 100).
  The frontend mirrors the rules in `core/validators/product-rules.ts`.
- **Delisted products:** adding to the cart → 404; changing the quantity of an existing cart line → 409 (it can only be removed); `CartItemDto.active=false` lets the cart page warn; `POST /api/orders` → 409. Cart stock errors are 409 with a Chinese message stating the remaining stock.

**Pricing, promotions & coupons** (package `pricing/`, entities `Promotion`/`Coupon`):
- `PricingService.price(lines, couponCode)` is the **only** pricing rule, shared by the cart preview and `createOrder`, so the checkout total always equals the preview:
  1. items subtotal = purchasable variants' current price × quantity;
  2. **one** automatic promotion: the active, in-period one with the highest `priority`, ties → larger discount; conditions and percentage discounts use only the in-scope lines (`variant_type`); when none applies, `promotionHint` says what is missing (「再買 1 件散茶即可享「…」」);
  3. coupon: threshold and percentage are based on the amount **after** the promotion; ineligible → `couponError` (not found / 目前無法使用 / 尚未開始 / 已過期 / 已被使用完畢 / 需訂單金額滿 NT$x（目前 NT$y）);
  4. shipping: `SHIPPING_FEE = 0` (free) for now; orders snapshot it.
- Coupon codes are normalized by `CouponCodes.normalize` (trim + uppercase). `Coupon.usedCount` is `updatable = false`; it changes only through `CouponRepository.claim` (conditional `UPDATE … WHERE used_count < usage_limit`) at checkout and `release` when an order is cancelled.
- `PricingServiceTest` (discount maths, eligibility boundaries) and `pricing/CartPricingFlowTest` (bundle scope, priority/ties/caps, inactive and out-of-period promotions, coupon messages, guest and member previews, order snapshot + `GET` + cancel releasing the use, an ineligible coupon blocking the order with no side effects, ECPay `TotalAmount` = discounted total, 6 concurrent checkouts on a 2-use coupon → exactly 2, merge notices) cover it; `PromotionSeederTest` covers the seed.

**Orders** (`OrderController` → `OrderServiceImpl`, entities `Order` → table `orders`, `OrderItem` → `order_items`):
- `POST /api/orders` builds the order from the user's **server-side cart**. The request (`CreateOrderRequest`) carries only recipient, shipping and payment info; prices and totals never come from the client. In one transaction it locks the cart row (`CartRepository.findByUserForUpdate`, so a double submit sees an empty cart → 400), decrements each variant's stock through `InventoryService.deductForOrder` in ascending variant id (0 rows → 409 「「名稱（規格）」庫存不足」, and the whole order rolls back), snapshots name, image, unit price, `variant_id`, `sku` and `variant_label` into `order_items` (no FK to products or variants), and clears the cart. It returns 201 with `OrderDto`.
  - **Pricing:** before touching stock it rejects delisted items (409) and prices the cart with `PricingService`; a `couponCode` that can't be used → **400 with the reason** (never silently dropped); a total ≤ 0 → 400. After the stock deductions it claims the coupon (`CouponRepository.claim`, 0 rows → 409 「此優惠碼已被使用完畢…」); lock order cart → variants → coupon, the same as cancel (order → variants → coupon). The order stores `subtotalAmount`, `promotionName`/`promotionDiscount`, `couponCode`/`couponDiscount`, `shippingFee`, and `totalAmount` = the payable total (ECPay charges this). Order items keep their undiscounted prices. Cancelling an order with a coupon releases the use. Order emails list the breakdown when there is a discount.
- `GET /api/orders/{orderNumber}` returns only the caller's own order; any other order → 404. `GET /api/orders` lists the caller's orders, newest first, with items (`@EntityGraph`).
- **Customer self-cancel:** `POST /api/orders/{orderNumber}/cancel` with an optional `{reason}` (`CancelOrderRequest`, max 200; control characters are stripped; blank → 「顧客自行取消訂單」).
  - `OrderServiceImpl.cancelMyOrder` calls `OrderStatusService.apply(…, CANCEL, …, OrderActor.customer(user))`, so it gets the same lock, stock restore, history row (`CUSTOMER`) and `CANCELLED` email as an admin cancel.
  - Inside the lock, `apply()` enforces two customer rules: the order must be the actor's own (otherwise 404, the same response as `getOrder`), and `OrderTransitions.customerCanCancel(status)` must hold. That rule is **only** `PENDING_PAYMENT`, which is stricter than admins: paid orders need a refund and a shipped 超商 parcel needs a return, so both stay admin-only. Any other status → 409.
  - Checking inside the lock means a customer cancel racing an admin `MARK_PAID` or the expiry job has exactly one winner.
  - `OrderDto.customerCancellable` exposes the rule so the frontend doesn't duplicate it.
- **Payment methods.** `HOME_DELIVERY` requires a delivery address plus either `ATM_TRANSFER` (with `atmAccountLast5`) or `CREDIT_CARD` (only while ECPay is enabled, otherwise 400; `atmAccountLast5` is dropped). `STORE_PICKUP` requires `PAY_AT_PICKUP` plus `pickupStoreChain` and a 6-digit `pickupStoreId`. The store is looked up in the `StoreCatalog`: an unknown or mismatched (chain, id) → 400 「找不到此取貨門市，請重新選擇門市。」. The order snapshots the **catalog's** chain, id, name and address; client-sent names or addresses are ignored. Fields for the other method are dropped. The server must **never** accept card numbers or full bank account numbers: card data is entered only on ECPay's hosted page (see **Payments & logistics**).
- Order numbers are `yyyyMMdd` (Taipei time) + 6 random digits, unique. New orders start at `PENDING_PAYMENT` with a `CUSTOMER` history row.
- **Status flow:** `util/OrderTransitions` is the only rule source.
  - 宅配 + ATM / card: `PENDING_PAYMENT → PAID → SHIPPED → COMPLETED`. Card orders become `PAID` only through the gateway notify (`OrderTransitions.adminMayApply`: an admin `MARK_PAID` on a card order → 409, and it isn't in `allowedActions`).
  - 超商取貨: `PENDING_PAYMENT → SHIPPED → COMPLETED`; completing sets `paidAt`.
  - Cancel is allowed while pending or paid, and for 超商 also after shipping (an unclaimed parcel is returned). A shipped 宅配 order can't be cancelled.
  - Cancelling a **paid** order ends in `REFUNDED` (`OrderTransitions.cancelledStatus`), sets `refundedAt` and calls `PaymentRefundService.refundOrder` (card transactions refunded; ATM money is returned by the shop). `COMPLETED`, `CANCELLED` and `REFUNDED` are terminal.
- **Every status change goes through `OrderStatusService.apply()`:** the admin API, customer self-cancel, the expiry job, the ECPay payment notify (`MARK_PAID`, `SYSTEM`) and the logistics callbacks (`COMPLETE`/`CANCEL`, `SYSTEM`). It:
  - locks the order row (`findByOrderNumberForUpdate`) and then calls `entityManager.refresh(order, PESSIMISTIC_WRITE)`. Open-in-view is on, so an earlier read in the same request may already have put the order in the persistence context, and a locking query returns that stale instance without updating it. The ECPay payment/logistics handlers do the same for the order and the payment transaction, and resolve the order number with a scalar query (`PaymentTransactionRepository.findOrderNumber`) so nothing loads the order before the lock;
  - returns 409 on a disallowed action, 400 when SHIP has no tracking number, and 400 when CANCEL has no reason (the reason is shown to the customer as `cancelReason`);
  - sets `paidAt`/`shippedAt`/`completedAt`/`cancelledAt`;
  - restores stock on cancel (`InventoryService.restoreForOrder`, ledger `CANCEL`, or `EXPIRY` for the system expiry) and refunds a paid order;
  - writes an `order_status_history` row (actor `CUSTOMER`/`ADMIN`/`SYSTEM`, with an FK `ON DELETE CASCADE` to `orders`);
  - for a `CUSTOMER` actor, also requires ownership (404) and allows only `CANCEL` from `PENDING_PAYMENT` (409).
  Never change `Order.status` anywhere else.
- **Unpaid expiry:** `job/OrderExpiryJob` (cron `app.orders.expiry-job.cron`, default hourly, Taipei time) calls `OrderExpiryService`. It cancels `PENDING_PAYMENT` orders paid by `ATM_TRANSFER` or `CREDIT_CARD` (`OrderPolicy.EXPIRING_METHODS`) older than `app.orders.unpaid-expiry-days` (default 3), one transaction per order. 超商 orders never expire. `config/OrderPolicy` holds the day count; `OrderDto.paymentDeadline` uses the same value, so the customer sees the real deadline.
- **Back office API** (`AdminOrderController` → `AdminOrderServiceImpl`):
  - `GET /api/admin/orders` filters by `status`, `deliveryMethod`, `q` (order number, recipient name or phone; `%`/`_` are escaped), `from`/`to` (ISO dates), and pages with `page` (0-based) / `size` (max 100). It returns `PageResponse` sorted newest first.
  - `GET /api/admin/orders/{n}` returns `AdminOrderDetailDto`: the order, member, history, `allowedActions`, `payments` (card transactions) and `logisticsEvents`.
  - `POST /api/admin/orders/{n}/actions` takes `{action, trackingNumber?, note?}`.
- Enum columns use `@JdbcTypeCode(SqlTypes.VARCHAR)`. Without it, Hibernate 6 maps them to MySQL `ENUM(...)`, which would need a migration for every new value.
- The rules are mirrored in frontend `core/validators/order-rules.ts` (mobile `^09\d{8}$`, last-5 `^\d{5}$`, lengths), so change both.

**Image uploads** (`storage/ProductImageStorage`, `config/WebMvcConfig`):
- **Validation, in order:**
  1. The file isn't empty.
  2. The size is within `spring.servlet.multipart.max-file-size` (5 MB), otherwise 413.
  3. The declared MIME type is JPEG, PNG or WebP.
  4. The **actual format is detected from the bytes** with ImageIO readers, so a renamed text file or GIF → 400.
  5. The dimensions are read **before** decoding (≤ 10000 px per side, ≤ 36 MP) to block decompression bombs.
  6. The whole image is decoded once with subsampling to prove it's readable.
- **WebP** needs `com.twelvemonkeys.imageio:imageio-webp`, because the JDK can't read it. The constructor calls `ImageIO.scanForPlugins()`.
- **Storage:** files go to `<app.upload.dir>/products/<UUID>.<ext>`.
  - `APP_UPLOAD_DIR` defaults to `./uploads` relative to the working directory, and is git-ignored.
  - The extension comes from the detected format. The original filename is never used. The resolved path is checked to stay inside the dir.
  - Metadata (EXIF) is **not** stripped: the original bytes are stored.
- **Serving:** `WebMvcConfig` serves `/uploads/**` from that dir with a 30-day public cache (UUID names never change). Security permits anonymous GET. A production reverse proxy must forward `/uploads/**` as well as `/api/**`.
- **The 413 path needs two settings:**
  - `spring.servlet.multipart.resolve-lazily=true`. Without it, multipart parsing happens before the handler is known, and `MaxUploadSizeExceededException` escapes the MVC exception handling instead of becoming a 413 ProblemDetail.
  - `server.tomcat.max-swallow-size=20MB`, so Tomcat reads the rest of an oversized body instead of dropping the connection.
  Both are in the main and test properties.

**Members & roles (back office)** (`AdminUserController` → `AdminUserServiceImpl`):
- `GET /api/admin/users?q=&role=&page=&size=` returns `PageResponse<AdminUserDto>`, newest first.
  - `q` matches email or name, case-insensitive, with `%`/`_` escaped.
  - `AdminUserDto` never contains the password or tokens.
  - `self` marks the calling admin's own row.
- `PUT /api/admin/users/{userId}/role {role}` (`UpdateRoleRequest`):
  - Changing your own role → 409.
  - It then locks **all ADMIN rows** (`UserRepository.findByRoleForUpdate`, `SELECT … FOR UPDATE` ordered by id) before checking, so concurrent role changes run one after another on fresh data.
  - Unknown user → 404. The same role → no change (200).
  - Demoting when no other admin would remain → 409. A real race lands here: two admins demoting each other at the same moment.
  - If the actor is no longer an admin after the lock → 403.
  - The log line is `Admin <id> changed user <id> role X -> Y` (ids only, no email).
- Roles are reloaded from the DB on every request, so a change takes effect on that user's next call.

**Convenience stores (超商取貨)** (package `store/`, `StoreController`):
- `StoreCatalog` is a read-only, in-memory directory. `CsvStoreCatalog` loads it at startup from `app.stores.catalog` (`STORE_CATALOG`, default `classpath:stores/convenience-stores.csv`).
  - The CSV columns are `chain,storeId,name,city,district,address`; `#` lines are comments.
  - It must have 6-digit ids, unique per chain, and a known `StoreChain` (`SEVEN_ELEVEN`, `FAMILY_MART`, `HI_LIFE`). Otherwise **startup fails** with the line number.
- **The bundled CSV is SAMPLE data.** The cities, districts and road names are real, but the branch names, house numbers and store codes are generated and **not** verified real stores. A WARN is logged at startup while it is in use. Before launch, point `STORE_CATALOG` at an official store list, or switch to the ECPay logistics map.
  - The ECPay map callback (signature-verified) returns chain, store id, name and address. It plugs into the same order columns, so only the source used to validate the store changes.
- `GET /api/stores/cities[?chain=]` returns `[{city, districts}]` in catalog order.
- `GET /api/stores?chain=&city=&district=&q=&limit=` returns at most `limit` results (default 100, max 200). `q` matches name, address or store id, case-insensitive, ignoring spaces, with 臺 treated as 台.
- `Order.pickupStoreChain` is a VARCHAR column, also in `OrderDto` with `pickupStoreId`. Emails show 「名稱（店號 xxxxxx）」. Older orders made with the earlier mock picker have no chain.

**Order notification emails** (package `notification/`):
- `OrderServiceImpl.createOrder` and `OrderStatusServiceImpl.apply` call `OrderNotificationPublisher.publish(type, order)` **inside** their transaction. It snapshots the data the email needs (`OrderMailSnapshot`, built while lazy fields are still loadable) and publishes an `OrderNotificationEvent`.
- `OrderNotificationListener` is `@Async` + `@TransactionalEventListener(AFTER_COMMIT)`. It only sends after a successful commit, so a rolled-back order (out of stock, etc.) never emails. It runs on Spring Boot's task executor (`config/AsyncConfig` enables `@Async`), so SMTP latency or failure never delays the response or rolls anything back.
- Failures are caught and logged as `Order <n> <TYPE> email failed (<detail>)`. The detail is the message of a `MailDeliveryException` in the cause chain (already sanitized: provider, HTTP status, Brevo error code), otherwise only the exception class, because other exception messages (SMTP errors) often contain the recipient address. `EmailService.sendHtmlEmail` itself doesn't log.
- **Events:**
  - `CREATED`: items, total, and ATM account plus `paymentDeadline`, or the pickup-store instructions.
  - `PAID` (`MARK_PAID`).
  - `SHIPPED` (`SHIP`, with the tracking number).
  - `CANCELLED` (`CANCEL` by the customer, an admin or the expiry job, with the reason and refund wording if it was paid).
  - `COMPLETE` sends nothing. The mapping is `OrderNotificationType.forAction`.
- **Recipient:** always the member's **account email**, which is verified, never the checkout's unverified recipient email. That prevents using the shop's Gmail to mail arbitrary addresses.
- **Content:** `OrderEmailComposer` builds Traditional Chinese HTML. All customer-entered text is escaped with `HtmlUtils.htmlEscape`. Links point to `${app.frontend.url}/my-orders`.
- The ATM account and pickup days come from `config/ShopPaymentInfo` (`SHOP_ATM_*`, `SHOP_PICKUP_PAYMENT_DAYS` env vars; the defaults are the masked placeholder). Keep it in sync with frontend `core/constants/shop-payment.ts`.

**Payments & logistics (ECPay, currently mock)** (packages `payment/`, `logistics/`):
- **Config** (`payment/ecpay/EcpayProperties`, `app.payment.ecpay.*`): `ECPAY_ENABLED` (default **false** → no card option, callbacks answer `0|Disabled`), `ECPAY_MODE` = `mock` (default) / `stage` / `production`, `ECPAY_MERCHANT_ID`/`ECPAY_HASH_KEY`/`ECPAY_HASH_IV` (defaults = ECPay's **public** stage credentials, not secrets). `production` refuses to start with the stage credentials. `mock` logs a WARN at startup: anyone can complete a simulated payment, so **never enable mock in production**. `BACKEND_URL` (`app.backend.url`) is the public backend origin used for `ReturnURL` and the mock page.
- **`CheckMacValue`**: params sorted case-insensitively, `HashKey=…&…&HashIV=…`, .NET-style URL-encode (space → `+`, `-_.!*()` restored), lowercased, SHA256 (payments) or MD5 (logistics), uppercased; compared in constant time. Verified against ECPay's published example.
- **Checkout:** `POST /api/payments/ecpay/checkout/{orderNumber}` (owner only, card + `PENDING_PAYMENT`, else 404/409) creates a `PaymentTransaction` (`PENDING`, `merchant_trade_no = <orderNumber>T<attempt>`, max 99 attempts) and returns `CheckoutForm {action, params}`: the signed AIO form (`ChoosePayment=Credit`, `ReturnURL=<backend>/api/payments/ecpay/notify`, `ClientBackURL=<frontend>/order-complete/<n>`). The frontend posts it as a full-page form.
- **Payment notify** `POST /api/payments/ecpay/notify` (public, form-urlencoded, plain-text reply), `EcpayPaymentService.handleNotify`:
  - verifies the MAC and `MerchantID` (`0|CheckMacValueError` etc., so ECPay retries); unknown trade → `0|UnknownTrade`; `TradeAmt` ≠ the transaction amount → `0|AmountMismatch` (not marked paid);
  - **locks the order row, then the transaction row** (the same order as cancel/expiry, so no deadlock);
  - **idempotent:** a transaction that is already `PAID`/`REFUNDED`/`REFUND_PENDING` → `1|OK` with no changes; the unique `(provider, trade_no)` is the last line of defence;
  - `RtnCode=1` → transaction `PAID` + `OrderStatusService.apply(MARK_PAID, SYSTEM)`; if the order was already cancelled (e.g. expired) or paid by another transaction, the payment is refunded instead; `RtnCode≠1` → `FAILED` (the customer can retry); `SimulatePaid=1` is ignored in production;
  - any exception → `0|Error` (logged with the trade number only, never the parameters).
- **Refunds** (`PaymentRefundService`, `MANDATORY` transaction): in mock mode the transaction becomes `REFUNDED`; in stage/production it becomes `REFUND_PENDING` with a WARN (refund in the ECPay merchant console; the DoAction refund API isn't integrated yet).
- **Mock payment page** (only when `mode=mock`, otherwise 404): `GET|POST /api/payments/ecpay/mock/aio` verifies the posted form's MAC and renders a page with 「模擬付款成功／失敗」; `POST /api/payments/ecpay/mock/complete` builds a signed notify, runs it through `handleNotify`, then redirects 303 to `ClientBackURL`.
- `GET /api/payments/config` (public) → `{creditCardEnabled, mode}` for the storefront.
- **Logistics notify** `POST /api/logistics/ecpay/notify` (public, MD5 MAC, `MerchantTradeNo` = order number, `AllPayLogisticsID`, `RtnCode`), `EcpayLogisticsService`: locks the order, records a `logistics_events` row once per `(provider, logistics_id, rtn_code)` (re-sends → `1|OK`), then for a **shipped 超商 order**: `ARRIVED` → `storeArrivedAt`; `PICKED_UP` → `COMPLETE`; `RETURNED` → `CANCEL` 「逾期未至門市取貨，商品已退回」. Other states only record the event. The RtnCode table in `LogisticsEventType` is a mock subset: **check it against ECPay's logistics status codes before going live.**
- **Admin simulation:** `POST /api/admin/orders/{n}/logistics-simulations {event: ARRIVED|PICKED_UP|RETURNED}` (ADMIN, mock only) signs a callback and runs it through the same handler (409 unless the order is a shipped 超商 order).
- Emails: the created email explains card payment and its deadline; the cancel email of a paid card order says the money goes back to the card.

**Rate limiting** (package `ratelimit/`, Bucket4j 8.10): `RateLimitFilter` sits in the security chain right after `CorsFilter` and limits per client IP (`request.getRemoteAddr()`; `server.forward-headers-strategy=${FORWARD_HEADERS_STRATEGY:native}` trusts the platform proxy's `X-Forwarded-For`). Rules match the container-decoded path (`getServletPath()` + `getPathInfo()`), never the raw `getRequestURI()`, so `/api/auth/%6cogin` cannot bypass the limit.
- Rules (`RateLimitRule`, defaults in `RateLimitProperties`, override `app.rate-limit.limits.<rule>.capacity/period`): `login` POST `/api/auth/login` 10/5m, `captcha` GET `/api/auth/captcha` 30/5m, `register` 5/1h, `forgot-password` 5/1h, `contact` POST `/api/contactUs` 5/1h, `cart-preview` POST `/api/cart/preview` 120/5m (public, so coupon codes can't be brute-forced quickly). Other paths and `OPTIONS` are never limited.
- Over the limit → 429 + `Retry-After` + ProblemDetail (`too-many-requests`, 「操作太頻繁，請於 N 秒/分鐘後再試。」, `retryAfterSeconds`).
- `RATE_LIMIT_STORE=redis` (default; `RedisRateLimiter`, keys `rate:<rule>:<ip>`, shared by all instances, expiring once refilled) or `memory` (single instance only, WARN at startup). `RATE_LIMIT_ENABLED=false` turns it off.
- **Fails open:** when Redis is down or hangs, requests are allowed (one WARN per minute, no IP logged). The Lettuce client uses 1 s connect/command timeouts, rejects commands while disconnected, doesn't auto-reconnect, and skips Redis for 10 s after a failure, so an outage costs milliseconds, not a hung request. Verified live (limit, outage, recovery).

**Email delivery** (package `mail/`):
- `EmailService` / `EmailServiceImpl` own the content (subjects and HTML templates) and keep their signatures. `EmailServiceImpl` hands an `OutgoingEmail` to the one `MailTransport` bean, which only delivers it, synchronously. Async behaviour belongs to the callers: order notifications are `@Async`; verification/reset emails are sent inside the request, and a failure is a 500 that rolls back the token.
- `MailConfig` picks the transport from `mail.provider` (`MAIL_PROVIDER`, case-insensitive, default `smtp`; any other value fails startup):
  - `smtp` → `SmtpMailTransport`: the original `JavaMailSender` behaviour (Gmail, from = `spring.mail.username`). The startup connection check is done here when `mail.test-connection` (`MAIL_TEST_CONNECTION`) is true. It is deliberately **not** `spring.mail.test-connection`, because Spring Boot's validator would also connect in brevo mode. A blank `GMAIL_USERNAME` fails startup.
  - `brevo` → `BrevoMailTransport`: `POST https://api.brevo.com/v3/smtp/email` through `RestClient` (Boot's builder, JDK HttpClient, 5 s connect / 10 s read timeout), with headers `api-key` (`BREVO_API_KEY`), `Content-Type`/`Accept: application/json` and body `{sender:{name,email}, to:[{email}], subject, htmlContent}`. The sender is `mail.from.email` (`MAIL_FROM_EMAIL`; blank → `spring.mail.username`) and must be a sender or domain verified in Brevo. The name is `mail.from.name` (`MAIL_FROM_NAME`; blank → `MailConfig.DEFAULT_FROM_NAME` 「好神茶廠 TaiwanDivineCha」). It never touches SMTP, so `GMAIL_*` may be blank and `MAIL_TEST_CONNECTION=true` is ignored. A missing API key or sender fails startup.
  - `.env` is read as ISO-8859-1, so a Chinese `MAIL_FROM_NAME` must be a real environment variable.
- **Privacy:** every transport failure becomes a `MailDeliveryException` whose message holds only the provider, the HTTP status or exception type chain, and Brevo's `code`/`message`. In those, the recipient, the sender, the API key and anything email-shaped are replaced, control characters are stripped, and the text is capped at 200 characters. It has **no cause**, because SMTP/HTTP exceptions carry addresses or raw response bodies and Spring prints causes. `OutgoingEmail` and the Brevo request records redact addresses in `toString()`, because RestClient logs request bodies at DEBUG. `EmailServiceImpl` logs auth-email failures as `Failed to send <kind> email via <provider>: <sanitized message>`.

**Contact form:** `POST /api/contactUs` binds `dto/ContactUsRequest` (validated, with Chinese messages), never the `ContactUs` entity, so clients can't set `id` and overwrite rows. Success is `ApiResponse {success: true, message}`; errors are ProblemDetail like everywhere else. Rate-limited (`contact`).

**Error handling (RFC 9457 ProblemDetail everywhere):** one global `web/GlobalExceptionHandler` (`@RestControllerAdvice extends ResponseEntityExceptionHandler`); controllers have **no** local `@ExceptionHandler`s and don't build error bodies.
- Every error is `application/problem+json`: `type`, Chinese `title`, `status`, Chinese `detail`, `instance`, plus **`message`** (= `detail`, which the frontend reads) and, for validation, `errors: {field: message}`. `web/Problems` holds the type URIs (`…/problems/validation`, `concurrent-update`, `lock-conflict`, `service-unavailable`, `too-many-requests`, `unauthorized`, `forbidden`), the titles, and `write(…)` for filters (the security entry point / access-denied handler and the rate limiter use it).
- Mapping: `ResponseStatusException` → its status and reason (throw these with a Chinese reason from services); validation → 400 with the first message; unreadable JSON / unknown enum → 400 「資料格式不正確，請重新整理頁面後再試。」; bad or missing parameters → 400; oversized upload → 413; missing multipart part → 400; `ObjectOptimisticLockingFailureException` → 409 `concurrent-update`; **lock contention** (`PessimisticLockingFailure`/`CannotAcquireLock`, `LockTimeoutException`, `PessimisticLockException`, `QueryTimeoutException`) → 409 `lock-conflict` 「目前購買的人較多，系統忙碌中，請稍後再試一次。」 + `retryable: true` + `Retry-After: 1` (**never a 500**); `DataIntegrityViolationException` → 409 (no SQL text); DB/Redis unavailable → 503 + `Retry-After: 5`; `UserAlreadyExistsException` → 409; `InvalidTokenException`/`IllegalArgumentException` → 400 with their message; `ResourceNotFoundException` → 404; anything else → 500 「系統發生錯誤，請稍後再試。」 (stack trace logged, nothing internal in the body).
- `AuthController.login` throws `ResponseStatusException`: wrong captcha 401, unverified 403, bad credentials 401 (one shared message).
- Keep user-facing messages in Chinese. Custom exceptions live in `exception/`.

**Logging:** use Lombok `@Slf4j`, never `System.out`/`System.err`. Never log tokens (JWT, verification, reset), captcha text, passwords, email addresses, or whole request DTOs (orders contain recipient personal data); log the user id instead. `RegistrationRecoveryTest` asserts some of this. SQL and Spring Security debug logging are off by default; turn them on with `SHOW_SQL=true` / `SECURITY_LOG_LEVEL=DEBUG` in `.env`.
