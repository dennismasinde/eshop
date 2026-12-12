# Eshop: Vaadin electronics store with Google One Tap and Pesapal

Spring Boot 4 + Vaadin 25 (Java 25). Browse electronics, add to cart, sign in with Google,
check out (delivery address, phone, delivery fee) and pay through Pesapal (M-Pesa / card).

## The customer journey

1. **Browse**: `/` (search, category tabs, sort) and `/product/{id}`. No sign-in needed.
2. **Cart**: `/cart`. Kept for the browser session; quantities capped by stock (max 10 per line).
3. **Sign in**: Google One Tap pops up for anonymous visitors; `/login` has the button. Sign-in is only
   required at checkout, and you land back on the page you were on.
4. **Checkout**: `/checkout`. Name, contact phone (Kenyan format), county, town, address, notes.
   Total = subtotal + delivery fee (Nairobi vs rest of Kenya), updating live when the county changes.
5. **Pay**: an order is created (`PENDING_PAYMENT`) and the browser is sent to Pesapal's hosted page.
6. **Confirm**: Pesapal returns the shopper to `/order/{orderNumber}`. The server verifies the payment
   with Pesapal and the page polls for ~2 minutes while it's in flight. Failed/abandoned payments get a
   **Pay now** retry. Past orders: `/orders`.

## Setup

### 1. Google Sign-In
Google Cloud Console → APIs & Services → Credentials → *OAuth client ID* → **Web application**.
Add **Authorized JavaScript origins**: `http://localhost:8080` (and your production https origin).
Copy the client id into `GOOGLE_CLIENT_ID`.

### 2. Pesapal
Get sandbox keys from Pesapal's developer portal and set `PESAPAL_CONSUMER_KEY` / `PESAPAL_CONSUMER_SECRET`.

* `PESAPAL_CALLBACK_URL`: where the shopper's browser returns, `https://<host>/api/pesapal/callback`.
* `PESAPAL_IPN_URL`: server-to-server notification, `https://<host>/api/pesapal/ipn`. **Must be publicly
  reachable**, so for local testing tunnel with ngrok/cloudflared and use the tunnel URL for both
  (and add the tunnel origin to Google's authorized origins). The IPN is registered with Pesapal
  automatically on first use.

### 3. Run
```bash
export GOOGLE_CLIENT_ID=...  PESAPAL_CONSUMER_KEY=...  PESAPAL_CONSUMER_SECRET=...
export PESAPAL_IPN_URL=https://<tunnel>/api/pesapal/ipn
export PESAPAL_CALLBACK_URL=https://<tunnel>/api/pesapal/callback
./mvnw spring-boot:run
```
Sample electronics (fictional brands, made-up prices) are seeded into an empty database; set
`SEED_SAMPLE_DATA=false` to disable. See `.env.example` for every variable.

## How payment is kept honest

* **Prices, stock and delivery fee are recomputed on the server** at checkout from the database. The
  browser's cart only carries product ids and quantities.
* **Pesapal is the only source of truth.** The IPN, the callback and the confirmation page all just
  call Pesapal's status endpoint with the tracking id, so a forged URL can't mark anything paid.
* An order is marked paid only if Pesapal reports `COMPLETED` **and** the amount and currency match
  what we asked for. A mismatch becomes `AMOUNT_MISMATCH` and is logged as `MANUAL ACTION`.
* IPN and callback can race; the payment row is locked so it settles exactly once. Stock is
  decremented at that moment (not when the order is created, so abandoned carts don't hold stock).
* Each retry is a new payment attempt with its own merchant reference (Pesapal rejects duplicates).
* Search the logs for `MANUAL ACTION` (mismatches, reversals, duplicate payments needing a refund).

## Layout

```
auth/     Google token verification, session user, Customer entity
catalog/  Product, search, sample-data seeder
cart/     Session-scoped cart + server-side pricing
order/    CustomerOrder, delivery fee, Kenyan phone/county helpers, placeOrder
payment/  PesapalClient (HTTP), PaymentService (settlement), IPN/callback controller
ui/       MainLayout, ShopView, ProductView, CartView, CheckoutView, OrderConfirmationView, OrdersView, SignInView
```

## Before going live

* Use a real database (Postgres) instead of the H2 file, and Flyway/Liquibase instead of `ddl-auto=update`.
* Use **live** Pesapal credentials with `PESAPAL_BASE_URL=https://pay.pesapal.com/v3`, and `SPRING_PROFILES_ACTIVE=prod`
  (the Dockerfile does this), which requires every variable and turns off the H2 console and SQL logging.
* Replace the sample products with real ones in the admin workspace (`/admin`).
* Cart and login live in the in-memory HTTP session, so a restart signs everyone out and empties carts.
* Not included: order emails/SMS, an admin/fulfilment screen, refunds, pagination for large catalogues.

## Tests
`./mvnw test` runs plain unit tests for phone normalisation, delivery fees and cart rules.

## Administrator access (Google One Tap)

Administrator access uses the same verified Google sign-in flow as customers. The backend checks the verified Google email against the `admin_accounts` table; a browser-supplied role is never trusted.

### Bootstrap the first super administrator

Set `SHOP_ADMIN_EMAILS` to one or more comma-separated Google account email addresses before starting the application. Each address is inserted as `SUPER_ADMIN` if it is not already present:

```bash
export SHOP_ADMIN_EMAILS="your-google-account@gmail.com"
./mvnw spring-boot:run
```

For Docker, pass `SHOP_ADMIN_EMAILS` as an environment variable. The first account must also have `GOOGLE_CLIENT_ID` configured so Google ID tokens can be verified. After signing in with that Google account, open `/admin` or use the Administration item in the account menu.

A super administrator can invite additional accounts and assign `ADMIN`, `PRODUCT_MANAGER`, or `ORDER_MANAGER`. Invited users must sign in with the exact Google account email that was added. Disabling or deleting an account in `admin_accounts` revokes access on the next authorization check. Keep the H2 database file persistent and back it up; losing it loses the administrator allowlist.

The allowlist is intentionally database-backed after bootstrap. Adding an address to `SHOP_ADMIN_EMAILS` later also bootstraps it as `SUPER_ADMIN`; do not use that variable as a routine invitation mechanism. Use the `/admin` screen instead.

## Administration and product media

The `/admin` route is protected by the Google-authenticated administrator allowlist. Configure the initial SUPER_ADMIN with `SHOP_ADMIN_EMAILS` and set `GOOGLE_CLIENT_ID` to the same OAuth client used by Google One Tap. Administrators are persisted in the H2 database.

The administration workspace includes product create/edit/publish controls, multi-image uploads (JPEG/PNG/WEBP/GIF, up to 8 images per upload dialog and 5 MB per file), stock adjustment, order review/status updates, a sales overview based on PAID orders, and administrator access management. Uploaded files are written to `SHOP_IMAGES_DIRECTORY` (default `./data/product-images`) and served from `/product-images/**`. Back up this directory together with the H2 database; in production, mount it on persistent storage or replace `ProductImageStorage` with object storage.

The current domain model represents categories as the `Category` enum. The admin Categories tab therefore provides a catalogue and product counts for the six built-in categories; it does not yet support creating arbitrary new category records. Supporting fully dynamic category CRUD requires migrating `Product.category` from the enum to a database relationship and migrating existing product rows.

Order status `PAID` is controlled by the Pesapal settlement flow and is intentionally not offered as a manual admin status transition. Administrators can review orders and cancel pending orders. Sales totals include only orders settled as PAID.

Role scope: SUPER_ADMIN manages administrator access; PRODUCT_MANAGER manages products/categories/inventory; ORDER_MANAGER manages orders; ADMIN has general operational access. Backend/domain authorization should be extended alongside any future REST endpoints; Vaadin route access is not a substitute for securing new API endpoints.

## UI refresh

The storefront and customer journeys now share a consistent responsive visual system: branded navigation, editorial storefront hero, catalogue/search controls, product cards and detail gallery, cart and checkout surfaces, sign-in, order history and payment confirmation. The administration area uses the same typography, spacing, cards, tabs, tables and form styling. This refresh is presentation-focused and retains the existing Vaadin routes and service/payment/authentication flows.


## In-shop sales, stock and sales reporting

**One stock count for both channels.** Every stock change goes through `InventoryService`: an atomic
database update (two buyers can never both take the last unit) plus a row in the `stock_movements`
ledger (who, why, how many, balance after). Admin > *Stock log* shows it.

* **Online orders reserve stock when placed** and release it if cancelled or unpaid after 60 minutes
  (`OrderExpiryService`, which asks Pesapal first and leaves the order alone if Pesapal can't be reached).
  If a payment arrives for an order that was already cancelled/expired, the order is marked PAID, the stock
  is taken again (it can go negative if it was sold meanwhile) and a `MANUAL ACTION` error is logged.
* **Point of sale** (`/pos`, account menu > *Point of sale*): search products, build a basket, optional
  discount, pay by cash, M-Pesa (confirmation code required) or card, print a receipt (`SH-XXXXXXXX`).
  Prices always come from the database; the sale and its stock movements commit or roll back together.
* **Roles.** New `CASHIER` role: till only. `ADMIN` and `SUPER_ADMIN` can also sell. Role checks are
  enforced in `PosService` and re-checked in the admin UI at the moment of each action, not only on page entry.
* **Voiding** a shop sale (`ADMIN`/`SUPER_ADMIN`, reason required) puts the goods back in stock and removes the
  sale from revenue. Refunding the customer is done outside the system.
* **Reporting.** Admin > *Overview* shows sales today and for 30 days split by channel, and top products.
  Online orders count when PAID (delivery included); shop sales count when COMPLETED (after discount).
* Stock quantities are no longer editable in the product form. Use Inventory (*Receive* for deliveries,
  *Set count* for stock takes) so every change is logged.

Deploy note: online orders that are PENDING_PAYMENT from before this change have no stock reserved; cancel or
clear them before going live, otherwise stock will not reconcile for those orders.

## Categories and administrator accounts

* **Categories are data, not code.** Admin > *Categories*: add, rename, reorder (this is the tab order in the shop)
  and delete. A category with products can only be deleted by choosing another category to move them to.
  Each category has a permanent `code` that products reference, so renaming never breaks anything. The six
  starter categories are created automatically on an empty database. New categories without a bundled picture
  use `/images/products/generic.svg` as the placeholder.
* **Upgrading an existing database:** products already store the old enum names (`PHONES`, ...) in `products.category`,
  and those are now the category codes, so no data migration is needed. Hibernate's `ddl-auto=update` may log a
  one-off warning that it could not add the new foreign key to old rows; it is harmless, and goes away when you
  move to Postgres with proper migrations.
* **Administrators** (super admins only): change anyone's role, enable/disable, or delete permanently. Rules enforced in
  `AdminAccessService`: you cannot change, disable or delete yourself; there must always be another enabled super admin;
  accounts listed in `SHOP_ADMIN_EMAILS` cannot be deleted (they would be re-created at the next restart, so remove
  them from that setting first). Changes take effect on the person's next click, and are logged (`ADMIN ROLE CHANGED`,
  `ADMIN DELETED`, ...).

## Running in Docker

```bash
cp .env.example .env            # fill in the values (no trailing comments on a line)
docker compose up --build       # http://localhost:8080
docker compose down             # stop; data survives in the "eshop-data" volume
```

* State lives in `/data` inside the container (H2 database and product images). Always mount a volume there.
  `docker compose down -v` deletes it.
* The image runs the `prod` profile, so every variable without a default in `application-prod.properties`
  must be set or the container exits at startup. Check with `docker compose logs eshop`.
* Pesapal must be able to reach `PESAPAL_IPN_URL` and `PESAPAL_CALLBACK_URL` (use ngrok for local tests).

Publishing to Docker Hub:

```bash
docker login -u <user>                                 # use an access token, not your password
docker build -t <user>/eshop:1.0.0 -t <user>/eshop:latest .
docker push <user>/eshop:1.0.0 && docker push <user>/eshop:latest
# if the server is a different CPU type than your machine (e.g. build on Apple Silicon, run on amd64):
docker buildx build --platform linux/amd64,linux/arm64 -t <user>/eshop:1.0.0 --push .
```


## Install as an app (PWA)

The shop is installable: `manifest.webmanifest`, the icons in `icons/` and a minimal `sw.js` (offline page only,
the live UI is never cached) are served from the site root. Needs HTTPS in production. Chrome/Edge: Install icon in the
address bar. iPhone: Safari > Share > Add to Home Screen. Check DevTools > Application > Manifest for errors.

## Shop sales: what to expect in the till

Administration > Shop sales shows, for the days you pick (default today), the **cash to expect**, the **M-Pesa** and
**card** totals, a per-cashier split of cash to hand in, and the sales list (filter by Cash / M-Pesa / Card / Voided).
Voided sales are excluded. Online (Pesapal) money is shown on a separate line so it is never mistaken for till cash.

## Orders, delivery and refunds

* Orders can be filtered by the day placed and by: To dispatch, Out for delivery, Delivered, Delivery failed, Refunds,
  Awaiting payment, Cancelled (each with a count).
* New role **DELIVERY** (add it under Administrators). A delivery person signs in with Google and sees only
  **My deliveries**: the orders assigned to them with phone, address and a Maps link, and two buttons: Delivered or
  Couldn't deliver (a reason is required). An order manager or owner assigns the order with **Dispatch**, and can
  send a failed delivery out again.
* **Refunds** are recorded by owners (SUPER_ADMIN / ADMIN) from the order's Details. This records the refund (and
  optionally returns the goods to stock); it does not move money, so refund the customer in Pesapal/M-Pesa first.
  Refunds reduce online revenue in the sales figures.
* Existing databases: on start-up `SchemaUpgrade` converts H2 enum columns to VARCHAR once, so the new DELIVERY role and
  REFUND_RESTOCK stock movement can be stored. New columns on `shop_orders` are added by Hibernate (`ddl-auto=update`).
  **Back up `/data` before deploying.**
