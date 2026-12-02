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
- **Fresh-database bootstrap** (package `bootstrap/`, both `ApplicationRunner`s, so they run after Hibernate has created the schema):
  - `ProductSeeder` (`@Order(1)`, `SEED_PRODUCTS_ENABLED`, default true): if `products` is **completely empty** (delisted rows count too), it inserts the 8 default teas from `resources/seed/products.json`, active, keeping the fixed `createdDate`s so the storefront order matches. If any product exists it does nothing, so admin edits are never overwritten.
    - `products.json` mirrors `sql/product.sql`, which uses MySQL-only syntax H2 can't run. `ProductSeederTest` fails if they drift, so **change both**.
    - `Product.onCreate` keeps a preset `createdDate` (null → now) for this.
  - **Initial admin** (`INITIAL_ADMIN_EMAIL` → `app.initial-admin-email`, blank = off; matched case-insensitively). `InitialAdminPolicy.promoteIfEligible` promotes only when the account's **email is verified** and there is **no ADMIN yet**.
    - Requiring verification means nobody can claim the role by registering the address first.
    - Requiring that no admin exists means a later demotion in the back office sticks across restarts.
    - It is checked at startup (`InitialAdminRunner`, `@Order(2)`) and when the email verification completes in `AuthServiceImpl.resetPassword` (not on a plain password reset).
    - Logs contain only the user id.

**Tests** (JUnit 5, `spring-boot-starter-test`, H2 test-scoped). `src/test/resources/application.properties` **replaces** the main properties file on the test classpath, so any new property the app needs at startup must be added there too. It defines H2 (`MODE=MySQL`), a dummy `jwt.secret`, `app.frontend.*`, mail (`mail.provider=smtp` against a dead `localhost:2525`, `mail.test-connection=false`, blank Brevo/sender settings), `app.orders.expiry-job.enabled=false` (no scheduler in tests), `app.seed.products.enabled=false` and a blank `app.initial-admin-email`. Redis is configured but never contacted unless a test exercises captcha logic.
- `SecurityConfigTest`: `@SpringBootTest` + MockMvc with all services `@MockBean`'d. It asserts each route rule and CORS. Unauthenticated requests get **401** (`HttpStatusEntryPoint`); authenticated but under-privileged requests get **403**. Update this test whenever you change `SecurityConfig`.
- `security/AuthFlowTest`: real users in H2 and the real filter chain (only captcha validation is mocked). It covers login status codes and messages, and expired/malformed/orphaned JWTs on protected, public and login endpoints, plus `validate-token`. Protected-endpoint checks use `GET /api/cart`, which creates a cart row, so delete carts before users in cleanup.
- `service/RegistrationRecoveryTest`: resending verification email for unverified accounts (register, forgot-password, cooldown, old link invalidated) and log hygiene via `OutputCaptureExtension`. `EmailService` is `@MockBean`.
- `controller/ProfileControllerTest`: `GET`/`PUT /api/auth/profile` with a real JWT. It checks that `isProfileCompleted` is derived from the name, that a client-sent value is ignored, and that `role` is returned but can't be changed through `PUT`.
- `controller/ResetPasswordControllerTest`: covers the password rule on `POST /reset-password` (an invalid password returns 400 `{message}` and does not consume the token), plus the Chinese token-error messages.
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
- `controller/AdminProductControllerTest`: `/api/admin/products`. It covers 401/403, create (validation, trimming, duplicate id → 409), that update keeps the id and stock, stock changes by delta that never go below 0, and that a delisted product is hidden from the storefront and blocked in the cart (404) and at checkout (409). It also checks that the cart rejects unsupported weights and explains stock shortages.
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
- `controller/ContactUsControllerTest`: DTO validation messages, and that a client-supplied `id` can't overwrite an existing row.
- `bootstrap/ProductSeederTest`: an empty table gets the 8 teas (active, in `product.sql` order via `GET /api/products`); a second run never overwrites edits; any existing product (even delisted) skips the seed; `products.json` matches `product.sql` (id, name, category, image, price, stock).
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
  - Public: **GET** `/api/health`, **GET** `/uploads/**` (uploaded product images), **GET** `/api/stores/**` (convenience-store lookup), and `/api/auth/` `login`, `register`, `validate-token`, `captcha`, `check-email`, `forgot-password`, `reset-password` and `validate-reset-token`, plus `/api/contactUs`, `/error`, and **GET only** on `/api/products/**` and `/api/categories/**`.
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
- **Login errors** (`AuthController.login`): wrong captcha → 401; wrong password or unknown email → 401 with one shared message; unverified email (`DisabledException`) → 403. Bodies are `{message}` in Chinese. Catch Spring's `org.springframework.security.authentication` exceptions here. (A custom `BadCredentialsException` and a duplicate, unused `AuthService.loginUser` once caused every wrong password to be a 500 and hid `isProfileCompleted` from the real login response. Both have been removed. Keep a single login path in `AuthController`.)
- Login requires a captcha. `GET /api/auth/captcha` generates it and stores it in Redis, and login verifies it.
  - The captcha id is sent both as an HttpOnly `captchaId` cookie (path `/api/auth`) and as the `X-Captcha-Id` response header, which `SecurityConfig` CORS exposes.
  - Login reads `LoginRequest.captchaId` first and falls back to the cookie. Cross-origin deployments (Vercel + Render) need the body value, because browsers block the third-party cookie.
  - `AuthFlowTest` covers this header-then-body flow without a cookie.
- **First-login profile:** a successful login returns `AuthenticationResponse {token, isProfileCompleted, role}`. When it is `false`, the frontend sends the user to the personal center to enter a name. The server alone derives `isProfileCompleted` in `PUT /api/auth/profile`: true iff the trimmed name is non-blank, a blank name is stored as `null`, and any client-sent value is ignored.

**Cart pricing by weight:** `Product.price` is the price for one 斤 (600g). Cart items are keyed by `(cart, product, weight)`. `util/WeightPricing` scales price by weight: 300 → ×0.5 (半斤), 150 → ×0.25 (四兩), otherwise ×1. Both `CartServiceImpl` and `OrderServiceImpl` use it, so the checkout total always equals the cart total. Adding to the cart and creating an order both reject weights other than 600/300/150 (`WeightPricing.isSupported`). Keep this in sync if weights change.

**Products:**
- The primary key is a string slug (e.g. `sanxia-biluochun`), not a generated id. It can't change after creation, because cart items reference it by FK and order items copy it.
- `detailImages` and `features` are `List<String>` persisted as JSON text via `converter/StringListConverter`.
- `category` is the `constant/ProductCategory` enum: `GREEN_TEA` 綠茶, `CHIN_TEA` 青茶, `OOLONG_TEA` 烏龍茶, `BLACK_TEA` 紅茶. `ProductCategory.fromValue` accepts the enum name or the Chinese name. The existing MySQL column is still an `ENUM(...)` created before `@JdbcTypeCode(VARCHAR)` was added, so a new category needs a manual `ALTER TABLE`.
- `active` (DB default true) is listed vs delisted. There is no hard delete, because cart items reference products by FK.
- **Public** `GET /api/products[?category=]` and `GET /api/products/{id}` (`ProductService`) return only active products, ordered by `createdDate`. A hidden or unknown product → 404.
- **Back office** `/api/admin/products` (`AdminProductService`):
  - list with `q` / `category` / `active` filters;
  - `POST` create (`AdminProductRequest`, Chinese validation; duplicate id → 409);
  - `PUT /{id}` update, which never changes the id or stock;
  - `POST /{id}/stock {delta}`, an atomic `UPDATE ... stock + delta WHERE stock + delta >= 0` (going below 0 → 409), so it can't overwrite a concurrent order's decrement;
  - `PUT /{id}/active {active}`;
  - `POST /images` (multipart `file`) → `{url: "/uploads/products/<uuid>.<ext>"}`. See **Image uploads** below.
  The frontend mirrors the rules in `core/validators/product-rules.ts`.
- **Delisted products:** adding to the cart → 404; changing the quantity of an existing cart line → 409 (it can only be removed); `CartItemDto.active=false` lets the cart page warn; `POST /api/orders` → 409. Cart stock errors are 409 with a Chinese message stating the remaining stock.
- `resources/sql/product.sql` holds the reference DDL plus the **seed data**: the 8 original products (previously hardcoded in the frontend), loaded with `INSERT IGNORE`, so re-running it never overwrites admin edits. A fresh database no longer needs it: `ProductSeeder` inserts the same products from `resources/seed/products.json` at startup when the table is empty.

**Orders** (`OrderController` → `OrderServiceImpl`, entities `Order` → table `orders`, `OrderItem` → `order_items`; reference DDL in `resources/sql/order*.sql`):
- `POST /api/orders` builds the order from the user's **server-side cart**. The request (`CreateOrderRequest`) carries only recipient, shipping and payment info; prices and totals never come from the client. In one transaction it locks the cart row (`CartRepository.findByUserForUpdate`, so a double submit sees an empty cart → 400), decrements stock with a conditional `UPDATE ... WHERE stock >= :qty` (`ProductRepository.decreaseStock`; 0 rows → 409, and the whole order rolls back), snapshots name, image and unit price into `order_items` (no FK to `products`), and clears the cart. It returns 201 with `OrderDto`.
- `GET /api/orders/{orderNumber}` returns only the caller's own order; any other order → 404. `GET /api/orders` lists the caller's orders, newest first, with items (`@EntityGraph`).
- **Customer self-cancel:** `POST /api/orders/{orderNumber}/cancel` with an optional `{reason}` (`CancelOrderRequest`, max 200; control characters are stripped; blank → 「顧客自行取消訂單」).
  - `OrderServiceImpl.cancelMyOrder` calls `OrderStatusService.apply(…, CANCEL, …, OrderActor.customer(user))`, so it gets the same lock, stock restore, history row (`CUSTOMER`) and `CANCELLED` email as an admin cancel.
  - Inside the lock, `apply()` enforces two customer rules: the order must be the actor's own (otherwise 404, the same response as `getOrder`), and `OrderTransitions.customerCanCancel(status)` must hold. That rule is **only** `PENDING_PAYMENT`, which is stricter than admins: paid orders need a refund and a shipped 超商 parcel needs a return, so both stay admin-only. Any other status → 409.
  - Checking inside the lock means a customer cancel racing an admin `MARK_PAID` or the expiry job has exactly one winner.
  - `OrderDto.customerCancellable` exposes the rule so the frontend doesn't duplicate it.
- **Offline payment only.** `HOME_DELIVERY` requires `ATM_TRANSFER`, a delivery address and `atmAccountLast5`. `STORE_PICKUP` requires `PAY_AT_PICKUP` plus `pickupStoreChain` and a 6-digit `pickupStoreId`. The store is looked up in the `StoreCatalog`: an unknown or mismatched (chain, id) → 400 「找不到此取貨門市，請重新選擇門市。」. The order snapshots the **catalog's** chain, id, name and address; client-sent names or addresses are ignored. Fields for the other method are dropped. The server must **never** accept card numbers or full bank account numbers. Credit card must come later through a payment gateway's hosted page (e.g. ECPay).
- Order numbers are `yyyyMMdd` (Taipei time) + 6 random digits, unique. New orders start at `PENDING_PAYMENT` with a `CUSTOMER` history row.
- **Status flow:** `util/OrderTransitions` is the only rule source.
  - 宅配 + ATM: `PENDING_PAYMENT → PAID → SHIPPED → COMPLETED`.
  - 超商取貨: `PENDING_PAYMENT → SHIPPED → COMPLETED`; completing sets `paidAt`.
  - Cancel is allowed while pending or paid, and for 超商 also after shipping (an unclaimed parcel is returned). A shipped 宅配 order can't be cancelled.
- **Every status change goes through `OrderStatusService.apply()`:** the admin API, the expiry job, and later the gateway callback (which should call `MARK_PAID`). It:
  - locks the order row (`findByOrderNumberForUpdate`);
  - returns 409 on a disallowed action, 400 when SHIP has no tracking number, and 400 when CANCEL has no reason (the reason is shown to the customer as `cancelReason`);
  - sets `paidAt`/`shippedAt`/`completedAt`/`cancelledAt`;
  - restores stock on cancel (`ProductRepository.increaseStock`);
  - writes an `order_status_history` row (actor `CUSTOMER`/`ADMIN`/`SYSTEM`, with an FK `ON DELETE CASCADE` to `orders`);
  - for a `CUSTOMER` actor, also requires ownership (404) and allows only `CANCEL` from `PENDING_PAYMENT` (409).
  Never change `Order.status` anywhere else.
- **Unpaid expiry:** `job/OrderExpiryJob` (cron `app.orders.expiry-job.cron`, default hourly, Taipei time) calls `OrderExpiryService`. It cancels `PENDING_PAYMENT` + `ATM_TRANSFER` orders older than `app.orders.unpaid-expiry-days` (default 3), one transaction per order. 超商 orders never expire. `config/OrderPolicy` holds the day count; `OrderDto.paymentDeadline` uses the same value, so the customer sees the real deadline.
- **Back office API** (`AdminOrderController` → `AdminOrderServiceImpl`):
  - `GET /api/admin/orders` filters by `status`, `deliveryMethod`, `q` (order number, recipient name or phone; `%`/`_` are escaped), `from`/`to` (ISO dates), and pages with `page` (0-based) / `size` (max 100). It returns `PageResponse` sorted newest first.
  - `GET /api/admin/orders/{n}` returns `AdminOrderDetailDto`: the order, member, history and `allowedActions`.
  - `POST /api/admin/orders/{n}/actions` takes `{action, trackingNumber?, note?}`.
- Enum columns use `@JdbcTypeCode(SqlTypes.VARCHAR)`. Without it, Hibernate 6 creates MySQL `ENUM(...)` columns, and `ddl-auto=update` won't widen them when a new enum value is added.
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
  - `spring.servlet.multipart.resolve-lazily=true`. Without it, multipart parsing happens before the handler is known and the controller-scoped `ApiExceptionHandler` can't map `MaxUploadSizeExceededException` to 413.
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

**Schema:** `spring.jpa.hibernate.ddl-auto=update`, so Hibernate evolves the schema from the entities. The SQL files in `src/main/resources/sql/` (and the older `src/main/java/.../sql/`) are reference DDL and are not executed automatically. Timestamps are set via `@PrePersist`/`@PreUpdate` (JPA auditing is not enabled), and the timezone is Asia/Taipei (GMT+8).

**Email delivery** (package `mail/`):
- `EmailService` / `EmailServiceImpl` own the content (subjects and HTML templates) and keep their signatures. `EmailServiceImpl` hands an `OutgoingEmail` to the one `MailTransport` bean, which only delivers it, synchronously. Async behaviour belongs to the callers: order notifications are `@Async`; verification/reset emails are sent inside the request, and a failure is a 500 that rolls back the token.
- `MailConfig` picks the transport from `mail.provider` (`MAIL_PROVIDER`, case-insensitive, default `smtp`; any other value fails startup):
  - `smtp` → `SmtpMailTransport`: the original `JavaMailSender` behaviour (Gmail, from = `spring.mail.username`). The startup connection check is done here when `mail.test-connection` (`MAIL_TEST_CONNECTION`) is true. It is deliberately **not** `spring.mail.test-connection`, because Spring Boot's validator would also connect in brevo mode. A blank `GMAIL_USERNAME` fails startup.
  - `brevo` → `BrevoMailTransport`: `POST https://api.brevo.com/v3/smtp/email` through `RestClient` (Boot's builder, JDK HttpClient, 5 s connect / 10 s read timeout), with headers `api-key` (`BREVO_API_KEY`), `Content-Type`/`Accept: application/json` and body `{sender:{name,email}, to:[{email}], subject, htmlContent}`. The sender is `mail.from.email` (`MAIL_FROM_EMAIL`; blank → `spring.mail.username`) and must be a sender or domain verified in Brevo. The name is `mail.from.name` (`MAIL_FROM_NAME`; blank → `MailConfig.DEFAULT_FROM_NAME` 「好神茶廠 TaiwanDivineCha」). It never touches SMTP, so `GMAIL_*` may be blank and `MAIL_TEST_CONNECTION=true` is ignored. A missing API key or sender fails startup.
  - `.env` is read as ISO-8859-1, so a Chinese `MAIL_FROM_NAME` must be a real environment variable.
- **Privacy:** every transport failure becomes a `MailDeliveryException` whose message holds only the provider, the HTTP status or exception type chain, and Brevo's `code`/`message`. In those, the recipient, the sender, the API key and anything email-shaped are replaced, control characters are stripped, and the text is capped at 200 characters. It has **no cause**, because SMTP/HTTP exceptions carry addresses or raw response bodies and Spring prints causes. `OutgoingEmail` and the Brevo request records redact addresses in `toString()`, because RestClient logs request bodies at DEBUG. `EmailServiceImpl` logs auth-email failures as `Failed to send <kind> email via <provider>: <sanitized message>`.

**Contact form:** `POST /api/contactUs` binds `dto/ContactUsRequest` (validated, with Chinese messages; lengths follow `sql/contact_us.sql`), never the `ContactUs` entity, so clients can't set `id` and overwrite rows. Responses are `ApiResponse {success, message}`, including the 400 validation errors.

**Error handling:** there is no global `@ControllerAdvice`. `AuthController` and `ContactUsController` each have local `@ExceptionHandler`s for validation errors. `controller/ApiExceptionHandler` is a `@RestControllerAdvice` scoped to `ProductController`, `AdminProductController`, `CartController`, `OrderController` and `AdminOrderController`. It maps validation errors, `ResponseStatusException` (its reason), unreadable JSON or an unknown enum, bad query-parameter types, oversized uploads (413), and a missing or broken multipart part to `{message}`. Throw `ResponseStatusException` with a Chinese reason from services behind those controllers. `AuthController` returns 400 `{message: <first error>, errors: {field: message}}`, and the frontend shows `message`. Keep user-facing messages in Chinese. Custom exceptions live in `exception/`.

**Logging:** use Lombok `@Slf4j`, never `System.out`/`System.err`. Never log tokens (JWT, verification, reset), captcha text, passwords, email addresses, or whole request DTOs (orders contain recipient personal data); log the user id instead. `RegistrationRecoveryTest` asserts some of this. SQL and Spring Security debug logging are off by default; turn them on with `SHOW_SQL=true` / `SECURITY_LOG_LEVEL=DEBUG` in `.env`.
