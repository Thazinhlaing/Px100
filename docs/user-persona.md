# Px100 — User personas

Status: Draft for review. These personas are hypotheses derived from the project requirements, not findings from interviews or analytics.

## 1. Purpose and scope

Identify the needs that should guide the single-product page and its purchase feedback. Px100 offers one limited-edition sneaker with 100 pairs divided by size, simulated purchases, and guest access.

The first two personas describe buying needs that can overlap in the same person. The operator is a supporting role, not a customer-facing application account. Avoid inventing demographic details that do not affect the design.

## 2. Primary persona: Sneaker enthusiast

**Goal:** Secure one pair in their chosen size during a limited drop.

**Context:** May arrive on a phone and compete with other buyers for the last pair in a popular size. Browses without creating an account.

### Needs

- Recognize the sneaker and understand that purchases are simulated.
- See total availability and identify which sizes remain available.
- Select a size deliberately before buying.
- Receive prompt, clear feedback during the purchase attempt.
- See a confirmed purchase reference and the purchased size.

### Frustrations

- A total stock count that hides the fact their size is unavailable.
- A purchase button that appears unresponsive.
- An unexpected size substitution.
- Availability displayed as a guarantee when stock can change before purchase.

### Design implications

- Clearly label the sizing system and selected size.
- Mark unavailable sizes and explain their state accessibly.
- Require selection before enabling Buy Now; never silently choose another size.
- Distinguish selected-size sold out from the whole drop being sold out.
- After a rejected attempt, refresh availability and allow an explicit choice of another available size.
- Confirm success only after the backend confirms the committed purchase.

### User story

> As a guest buyer, I want to choose my size and understand the purchase outcome so that I know whether I secured the correct pair.

## 3. Secondary persona: Buyer with an interrupted connection

**Goal:** Resolve a purchase attempt without accidentally purchasing another pair.

**Context:** Uses an unstable mobile connection or refreshes the page while a purchase is pending. The server may finish a purchase even if its response never reaches the browser.

### Needs

- Understand the difference between a rejected purchase and an unknown outcome.
- Recover the original attempt with its original size.
- Receive a clear message during a long wait.
- Understand the limitations of guest recovery.

### Frustrations

- Being told to buy again while the first purchase may have succeeded.
- Losing the selected size or pending attempt after a refresh.
- Technical error messages without a useful next action.

### Design implications

- Show pending feedback immediately and explain continued waiting after the proposed 10-second threshold.
- Preserve the unresolved attempt key and payload in session storage before submission.
- Reuse that key and payload when checking or retrying the attempt.
- Block a new purchase while the previous outcome is unresolved.
- Explain that recovery is limited to the same tab/session; guest access provides no account history or cross-device recovery.
- Present a network timeout as an uncertain outcome, never proof of purchase failure.

### User story

> As a guest with an interrupted connection, I want to recover my original attempt so that retrying does not consume another pair.

## 4. Supporting persona: Project operator

**Goal:** Keep the drop available, preserve stock integrity, and diagnose failures.

**Context:** Maintains the deployed application through restricted infrastructure access. No operator dashboard or application login is included in this release.

### Needs

- Verify that initial size quantities total 100.
- Observe purchase outcomes, latency, database failures, and resource pressure.
- Deploy without resetting stock or losing confirmed outcomes.
- Restore and reconcile data safely after an incident.

### Frustrations

- Purchases or stock disappearing after a restart.
- Logs that cannot connect an error to a request.
- Public reset controls or accidental production reseeding.
- Inconsistent totals between size inventory and purchase records.

### Design implications

- Use persistent storage and versioned migrations.
- Calculate total remaining stock from size-level stock.
- Provide useful correlation IDs and metrics without logging recovery keys or secrets.
- Document deployment, backup, restore, rollback, and reconciliation procedures.
- Keep operational controls outside public purchase endpoints.

### User story

> As an operator, I want to verify stock and purchase consistency so that I can deploy and recover the service without corrupting the drop.

## 5. Accessibility across personas

Any buyer may use a keyboard, screen reader, zoomed text, reduced-motion settings, or a narrow screen. These are cross-cutting needs rather than a separate demographic persona.

Size controls must have meaningful accessible names and selection states. Availability, progress, and outcomes must be understandable without relying on color alone. Changes must preserve predictable focus and announce useful status information.

## 6. Validation questions

- Can a guest find their size and distinguish its stock from overall availability?
- Do users understand that selecting a size does not reserve stock?
- Can users distinguish pending, confirmed, selected-size sold out, and overall sold out?
- Can a guest recover a lost response or page refresh without starting a second purchase?
- Is it clear that purchases are simulated and do not include payment or shipping?
- Can keyboard and screen-reader users select a size and understand the outcome?
- Can the operator verify that remaining stock plus successful purchases equals 100?

Validate these hypotheses during UX review and browser testing. Record observations separately; do not present assumptions as research evidence.

## 7. Related documents

- [Requirements](requirements.md)
- [User experience](user-experience.md) — next review step; must align with size-specific purchases.
- [System design](system-design.md) — technical purchase and recovery mechanisms.
# Px100 — User personas

Status: Draft for review. These personas are hypotheses derived from the project requirements, not findings from interviews or analytics.

## 1. Purpose and scope

Identify the needs that should guide the single-product page and its purchase feedback. Px100 offers one limited-edition sneaker with 100 pairs divided by size, simulated purchases, and guest access.

The first two personas describe buying needs that can overlap in the same person. The operator is a supporting role, not a customer-facing application account. Avoid inventing demographic details that do not affect the design.

## 2. Primary persona: Sneaker enthusiast

**Goal:** Secure one pair in their chosen size during a limited drop.

**Context:** May arrive on a phone and compete with other buyers for the last pair in a popular size. Browses without creating an account.

### Needs

- Recognize the sneaker and understand that purchases are simulated.
- See total availability and identify which sizes remain available.
- Select a size deliberately before buying.
- Receive prompt, clear feedback during the purchase attempt.
- See a confirmed purchase reference and the purchased size.

### Frustrations

- A total stock count that hides the fact their size is unavailable.
- A purchase button that appears unresponsive.
- An unexpected size substitution.
- Availability displayed as a guarantee when stock can change before purchase.

### Design implications

- Clearly label the sizing system and selected size.
- Mark unavailable sizes and explain their state accessibly.
- Require selection before enabling Buy Now; never silently choose another size.
- Distinguish selected-size sold out from the whole drop being sold out.
- After a rejected attempt, refresh availability and allow an explicit choice of another available size.
- Confirm success only after the backend confirms the committed purchase.

### User story

> As a guest buyer, I want to choose my size and understand the purchase outcome so that I know whether I secured the correct pair.

## 3. Secondary persona: Buyer with an interrupted connection

**Goal:** Resolve a purchase attempt without accidentally purchasing another pair.

**Context:** Uses an unstable mobile connection or refreshes the page while a purchase is pending. The server may finish a purchase even if its response never reaches the browser.

### Needs

- Understand the difference between a rejected purchase and an unknown outcome.
- Recover the original attempt with its original size.
- Receive a clear message during a long wait.
- Understand the limitations of guest recovery.

### Frustrations

- Being told to buy again while the first purchase may have succeeded.
- Losing the selected size or pending attempt after a refresh.
- Technical error messages without a useful next action.

### Design implications

- Show pending feedback immediately and explain continued waiting after the proposed 10-second threshold.
- Preserve the unresolved attempt key and payload in session storage before submission.
- Reuse that key and payload when checking or retrying the attempt.
- Block a new purchase while the previous outcome is unresolved.
- Explain that recovery is limited to the same tab/session; guest access provides no account history or cross-device recovery.
- Present a network timeout as an uncertain outcome, never proof of purchase failure.

### User story

> As a guest with an interrupted connection, I want to recover my original attempt so that retrying does not consume another pair.

## 4. Supporting persona: Project operator

**Goal:** Keep the drop available, preserve stock integrity, and diagnose failures.

**Context:** Maintains the deployed application through restricted infrastructure access. No operator dashboard or application login is included in this release.

### Needs

- Verify that initial size quantities total 100.
- Observe purchase outcomes, latency, database failures, and resource pressure.
- Deploy without resetting stock or losing confirmed outcomes.
- Restore and reconcile data safely after an incident.

### Frustrations

- Purchases or stock disappearing after a restart.
- Logs that cannot connect an error to a request.
- Public reset controls or accidental production reseeding.
- Inconsistent totals between size inventory and purchase records.

### Design implications

- Use persistent storage and versioned migrations.
- Calculate total remaining stock from size-level stock.
- Provide useful correlation IDs and metrics without logging recovery keys or secrets.
- Document deployment, backup, restore, rollback, and reconciliation procedures.
- Keep operational controls outside public purchase endpoints.

### User story

> As an operator, I want to verify stock and purchase consistency so that I can deploy and recover the service without corrupting the drop.

## 5. Accessibility across personas

Any buyer may use a keyboard, screen reader, zoomed text, reduced-motion settings, or a narrow screen. These are cross-cutting needs rather than a separate demographic persona.

Size controls must have meaningful accessible names and selection states. Availability, progress, and outcomes must be understandable without relying on color alone. Changes must preserve predictable focus and announce useful status information.

## 6. Validation questions

- Can a guest find their size and distinguish its stock from overall availability?
- Do users understand that selecting a size does not reserve stock?
- Can users distinguish pending, confirmed, selected-size sold out, and overall sold out?
- Can a guest recover a lost response or page refresh without starting a second purchase?
- Is it clear that purchases are simulated and do not include payment or shipping?
- Can keyboard and screen-reader users select a size and understand the outcome?
- Can the operator verify that remaining stock plus successful purchases equals 100?

Validate these hypotheses during UX review and browser testing. Record observations separately; do not present assumptions as research evidence.

## 7. Related documents

- [Requirements](requirements.md)
- [User experience](user-experience.md) — next review step; must align with size-specific purchases.
- [System design](system-design.md) — technical purchase and recovery mechanisms.
