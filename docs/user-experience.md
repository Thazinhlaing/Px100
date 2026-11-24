# Px100 — User experience

Status: Draft for review. Defines intended behavior; no UI has been implemented.

## 1. Scope and experience goals

One limited-edition sneaker, 100 pairs divided by size, guest access, and simulated purchases. No payment, account, shipping, or actual reservation occurs.

Guests should always understand which size they selected, whether their attempt is pending or confirmed, and what they can safely do next. Availability is a snapshot; only a confirmed backend purchase secures a pair.

## 2. Product page structure

1. Px100 identity and visible notice: “Demo drop — simulated purchases. No payment or delivery.”
2. Sneaker image, meaningful alternative text, product name, and short description.
3. Total remaining pairs with a short availability disclaimer.
4. Size selector with an explicit sizing-system label, selected state, and per-size availability.
5. Buy Now button and contextual guidance.
6. Purchase status, recovery controls, or confirmed reference and size.
7. Manual availability refresh when no purchase is unresolved.

Final size system, stock distribution, product copy, imagery, and visual styling remain open. Do not invent a real checkout price or shipping promise.

## 3. Primary journey

```mermaid
flowchart TD
    Open[Open product page] --> Load[Fetch inventory]
    Load --> Available[Choose an available size]
    Load --> Empty[Entire drop sold out]
    Load --> LoadError[Retry inventory loading]
    Available --> Submit[Buy Now: preserve key and selected size]
    Submit --> Pending[Purchase pending]
    Pending --> Success[Confirmed reference and size]
    Pending --> SizeGone[Selected size sold out]
    Pending --> Unknown[Outcome uncertain]
    Unknown --> Retry[Retry the same attempt]
    Retry --> Pending
    SizeGone --> Refresh[Refresh availability]
    Refresh --> Available
    Refresh --> Empty
```

The loading and error branches depend on the API result. An unavailable database is an error, not a sold-out result.

## 4. Size selection

- Initially, no size is selected. Guidance: “Choose your size to continue.”
- Show the sizing system explicitly, for example “UK size” only after that system is agreed.
- Show each size's latest remaining quantity; mark zero-stock options as sold out and prevent their selection.
- Expose unavailable options and their explanation to assistive technology even when they cannot be selected.
- Selecting a size changes the selection only; it does not reserve stock or send a purchase request.
- Enable Buy Now only with loaded availability, an available selected size, and no unresolved purchase.
- If refreshed stock makes the selection unavailable, clear the active selection, explain the change, and require an explicit new selection.
- Never silently substitute a size.

## 5. Interface state contract

| State | Suggested message | Controls and next action |
|---|---|---|
| Loading inventory | “Loading availability…” | Purchase disabled; announce progress |
| Available, no size | “Choose your size to continue.” | Available sizes selectable; Buy Now disabled |
| Available, size selected | “Size {size} selected.” | Buy Now enabled |
| Purchasing | “Checking availability for size {size}…” | Disable size changes, Buy Now, and duplicate submissions |
| Slow response | “Still checking your purchase. Please wait.” | Keep the same attempt; do not start another |
| Confirmed | “Pair secured! Size {size}. Reference: {reference}.” | Show reference; refresh availability separately |
| Selected size sold out | “Size {size} just sold out.” | Resolve attempt, refresh inventory, then allow another size |
| Entire drop sold out | “All 100 pairs have been claimed.” | Disable buying; keep any purchase confirmation visible |
| Inventory load failure | “We couldn’t load availability.” | Retry availability; buying disabled until loaded |
| Purchase outcome uncertain | “We couldn’t confirm your purchase yet.” | Offer “Check purchase”; keep size and attempt unchanged |
| Rate limited | “Too many requests. Try again shortly.” | Honor Retry-After before retrying the same attempt |
| Invalid request | “We couldn’t process this selection.” | Explain correction; do not silently create another attempt |

“Check purchase” resubmits the original POST with its existing idempotency key; it is not a separate lookup endpoint. A success response remains authoritative even if a subsequent inventory refresh fails. Do not replace a confirmed result with an inventory-loading error.

## 6. Submission and recovery rules

Before the initial POST, create a cryptographically random UUID and preserve it with the exact product, size, and quantity in session storage. Guard submission synchronously so rapid clicks cannot start multiple attempts before React renders its disabled state.

While unresolved, freeze the purchase payload and suppress new purchase intents. Retries reuse both key and payload. A timed-out or cancelled browser request does not prove the server rolled back.

On page reload, restore an unresolved attempt before enabling purchase controls. Show “Recovering your previous purchase…” and offer recovery using the same key. Never generate a replacement key merely because a response was lost.

If session storage cannot preserve the attempt before sending, explain that reliable recovery is unavailable and block submission in this initial version. If stored recovery data is corrupted, do not automatically purchase; explain the recovery limitation without claiming the old attempt failed.

A terminal result ends the attempt. Retain the last confirmation in session storage for same-session display, without implying account history. Any subsequent purchase requires an explicit “Start another purchase” action, a new size selection, and a new key. Intentional separate guest purchases are allowed.

Cleared storage, a closed session, or a different device may prevent recovery. Explain this limitation; do not promise permanent purchase history.

## 7. Latency and availability feedback

Show pending text and progress immediately. Proposed threshold: after 10 seconds, replace brief progress copy with a longer waiting explanation. Client and server timeout values must be agreed in system design; elapsed time alone never means sold out or failure.

Fetch inventory on initial load, after a resolved attempt, and when returning to the page if no purchase is unresolved. Keep background availability refresh from overwriting purchase outcomes. Provide manual refresh. Continuous polling and WebSockets are deferred.

Label the count as latest reported availability. Avoid countdowns, queue positions, reservation timers, or “pair reserved” messages because the initial architecture does not provide those guarantees.

## 8. Accessibility and responsive layout

Use semantic headings and form controls. Prefer an accessible radio-group model for single-size selection, with selected and unavailable states communicated in text and semantics. Provide visible focus and full keyboard operation.

Use polite live announcements for progress and routine availability updates; use alert behavior sparingly for errors needing immediate attention. Avoid repeated announcements on every render. Keep confirmation and recovery messages near the purchase action. Preserve focus on updates; after an explicit action moves to a new interaction area, provide predictable focus behavior without unexpected jumps.

Do not rely on color alone. Include text beside spinners, support reduced motion, readable contrast, zoom, and touch-friendly controls. On mobile, use a single-column layout with size selection before the purchase action. On desktop, product media and purchase details may appear side by side with the same logical reading order.

## 9. UX acceptance checks

- A guest understands that purchases are simulated and no account is needed.
- Buy Now cannot submit without an available selected size.
- A guest can distinguish overall inventory from their size's inventory.
- Double-clicking starts only one attempt.
- Success displays the correct size and confirmed reference.
- A size selling out does not imply every other size is sold out.
- A lost response and page refresh recover the original attempt without another decrement.
- A failed post-success inventory refresh does not erase confirmation.
- Rate-limited retries preserve the key and respect the indicated delay.
- Storage failure before submission cannot silently remove recovery protection.
- Keyboard, screen-reader, mobile, zoom, and reduced-motion checks cover the complete journey.

These checks describe intended behavior. Record actual test evidence during implementation.

## 10. Related documents and next step

- [Requirements](requirements.md)
- [User personas](user-personas.md)
- [System design](system-design.md) — next review: align the data model, API, and transaction strategy with size-specific inventory and this recovery flow.
- [Testing strategy](testing.md) — update its cases when its review is reached.
