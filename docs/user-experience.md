# Px100 — User Experience

## Final UI

### Product page

![Px100 product page with UK sizes and Buy Now disabled before selection](../px100/ui/public/images/prodpage_01.png)

### Purchase confirmation

![Px100 confirmation showing the purchased size, reference and updated stock](../px100/ui/public/images/prodpage_02.png)


## User Workflow (UML)

```mermaid
stateDiagram-v2
    direction TB

    state "Loading inventory" as Loading
    state "Choose an available size" as Ready
    state "Processing purchase" as Purchasing
    state "Purchase confirmed" as Confirmed
    state "Selected size sold out" as SizeSoldOut
    state "Purchase not confirmed" as Uncertain
    state "Inventory unavailable" as InventoryError
    state "All sizes sold out" as SoldOut

    [*] --> Loading
    Loading --> Ready : Stock available
    Loading --> SoldOut : No stock
    Loading --> InventoryError : Load fails
    InventoryError --> Loading : Try again / Refresh inventory

    Ready --> Purchasing : Select size and Buy Now
    Purchasing --> Confirmed : Success
    Confirmed --> Ready : Refresh stock and choose another size
    Confirmed --> SoldOut : Refresh finds no stock
    Confirmed --> InventoryError : Stock refresh fails

    Purchasing --> SizeSoldOut : Selected size unavailable
    SizeSoldOut --> Ready : Refresh finds other available sizes
    SizeSoldOut --> SoldOut : Refresh finds no stock
    SizeSoldOut --> InventoryError : Stock refresh fails

    Purchasing --> Uncertain : Network or server failure
    Uncertain --> Purchasing : Retry purchase
    Purchasing --> Ready : Invalid request - show error

    note right of Purchasing
        Spinner shown; size and buy controls disabled.
    end note
    note right of Uncertain
        Sizes stay disabled.
        Retry the original purchase.
    end note
    note right of Ready
        Selecting a size does not buy it.
        An existing confirmation stays visible.
    end note
    note right of InventoryError
        Keep any confirmed reference visible.
    end note
```

## Current Limitations

- **No recovery after refresh:** reloading loses the pending attempt and displayed reference. Buying again after an uncertain result can create a separate purchase.
- **No purchase history:** earlier confirmations cannot be retrieved through the UI. Copy the reference before starting another purchase.
- **Stock is not live:** availability refreshes on page load and after a resolved purchase, without continuous updates. Selecting a size does not reserve stock.
- **Manual recovery:** purchase retries are user-triggered. There is no frontend request timeout, so a stalled request can leave the processing indicator visible.

## Image Credits

Sneaker imagery is credited to [Salomon](https://www.salomon.com/). Used in this project for learning and demonstration purposes.