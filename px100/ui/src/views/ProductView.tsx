import { useState } from 'react'
import { SizeSelector } from '../components/SizeSelector'
import { useInventory } from '../hooks/useInventory'
import { usePurchase } from '../hooks/usePurchase'

export function ProductView() {
  const [selectedSize, setSelectedSize] = useState<string | null>(null)
  const { inventory, loading, error, refresh } = useInventory()
  const { state, confirmedPurchase, purchase, retry } = usePurchase()

  const purchasing = state.status === 'loading'
  const unresolved = state.status === 'error' && state.canRetry
  const soldOut = inventory?.remaining === 0 // inventory might be null
  const selectedStock = inventory?.sizes.find(
    ({ size }) => size === selectedSize,
  )

  async function handleBuy() {
    if (!inventory || !selectedSize) return

    const result = await purchase({
      productId: inventory.productId,
      size: selectedSize,
      quantity: 1,
    })

    if (result?.status === 'success') setSelectedSize(null)
    if (result) await refresh()
  }

  async function handleRetry() {
    const result = await retry()
    if (result?.status === 'success') setSelectedSize(null)
    if (result) await refresh()
  }

  if (!inventory) {
    return (
      <main className="mx-auto max-w-5xl p-8">
        {loading ? (
          <div role="status" className="flex min-h-80 items-center justify-center">
            <span
              aria-hidden="true"
              className="h-10 w-10 animate-spin rounded-full border-4 border-stone-200 border-t-stone-900 motion-reduce:animate-none"
            />
            <span className="sr-only">Loading sneaker details</span>
          </div>
        ) : (
          <div role="alert">
            <p className="text-red-700">{error}</p>
            <button
              type="button"
              onClick={() => void refresh()}
              className="mt-4 rounded-lg bg-stone-900 px-5 py-3 text-white"
            >
              Try again
            </button>
          </div>
        )}
      </main>
    )
  }

  return (
    <main className="min-h-screen bg-stone-50 text-stone-900">
      <header className="mx-auto max-w-5xl px-6 py-8 text-center">
        <span className="text-2xl font-bold">PX100</span>
      </header>

      <section className="mx-auto grid max-w-5xl items-start gap-8 px-6 py-6 md:grid-cols-2">
        <div className="flex min-h-80 items-center justify-center rounded-2xl bg-stone-200">
          {inventory.imageUrl ? (
            <img
              src={inventory.imageUrl}
              alt={`${inventory.name} in ${inventory.colorway}`}
              className="h-80 w-full object-contain p-6"
            />
          ) : (
            <p className="text-stone-600">Product image coming soon</p>
          )}
        </div>

        <div className="space-y-4">
          <div>
            <p className="text-sm uppercase tracking-widest">
              Limited edition
            </p>
            <h1 className="mt-2 text-4xl font-bold">{inventory.name}</h1>
            <p className="mt-3 text-stone-600">{inventory.description}</p>
            <p className="mt-2 text-sm">Colorway: {inventory.colorway}</p>
          </div>

          <div className="space-y-3">
            <p className="text-2xl font-bold text-red-700">
              {soldOut ? 'Sold out' : `${inventory.remaining} pairs remaining`}
            </p>

            <div role="status" aria-atomic="true">
              {state.status === 'success' && confirmedPurchase && (
                <div className="rounded-lg border-l-4 border-green-700 bg-green-50 p-4 text-green-950">
                  <p className="font-semibold">Purchase confirmed</p>
                  <p className="mt-2 text-sm font-medium">
                    UK {confirmedPurchase.size} · Purchase reference
                  </p>
                  <p className="mt-1 break-all font-mono text-sm select-all">
                    {confirmedPurchase.purchaseId}
                  </p>
                </div>
              )}

              {state.status === 'sold-out' && (
                <p className="text-amber-800">{state.message}</p>
              )}

              {state.status === 'error' && (
                <p role="alert" className="text-red-700">{state.message}</p>
              )}
            </div>
          </div>

          {error && state.status !== 'error' && !purchasing && (
            <div role="alert">
              <p className="text-red-700">{error}</p>
              <button
                type="button"
                disabled={loading}
                onClick={() => void refresh()}
                className="mt-2 underline disabled:opacity-50"
              >
                Refresh inventory
              </button>
            </div>
          )}

          <SizeSelector
            sizes={inventory.sizes}
            selectedSize={selectedSize}
            onSelect={setSelectedSize}
            disabled={loading || purchasing || unresolved}
          />

          <button
            type="button"
            onClick={() => void (unresolved ? handleRetry() : handleBuy())}
            disabled={
              loading ||
              purchasing ||
              (!unresolved && (
                Boolean(error) ||
                soldOut ||
                !selectedStock ||
                selectedStock.remaining === 0
              ))
            }
            aria-busy={purchasing}
            className="flex w-full items-center justify-center gap-3 rounded-lg bg-stone-900 px-6 py-4 font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50"
          >
            {purchasing && (
              <span
                aria-hidden="true"
                className="h-5 w-5 shrink-0 animate-spin rounded-full border-2 border-white/30 border-t-white motion-reduce:animate-none"
              />
            )}
            {purchasing
              ? 'Processing purchase…'
              : unresolved
                ? 'Retry purchase'
                : soldOut
                  ? 'Sold out'
                  : 'Buy Now'}
          </button>

          <p className="text-sm text-stone-500">
            Demo purchase only. No payment will be collected.
          </p>
        </div>
      </section>
    </main>
  )
}
