import { v4 as uuidv4 } from 'uuid'
import { useRef, useState } from 'react'
import { ApiError, buyProduct } from '../services/productApi'
import type { BuyRequest, BuyResponse } from '../types/product'

type PurchaseState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'success'; purchase: BuyResponse }
  | { status: 'sold-out'; message: string }
  | { status: 'error'; message: string; canRetry: boolean }

type PurchaseResult =
  | { status: 'success'; purchase: BuyResponse }
  | { status: 'sold-out' }

interface PurchaseAttempt {
  request: BuyRequest
  key: string
}

export function usePurchase() {
  const [state, setState] = useState<PurchaseState>({ status: 'idle' })
  const [confirmedPurchase, setConfirmedPurchase] = useState<BuyResponse | null>(null)
  const pendingAttempt = useRef<PurchaseAttempt | null>(null)
  const busy = useRef(false)

  async function submit(attempt: PurchaseAttempt): Promise<PurchaseResult | undefined> {
    if (busy.current) return

    busy.current = true
    setState({ status: 'loading' })

    try {
      const purchase = await buyProduct(attempt.request, attempt.key)

      pendingAttempt.current = null
      setConfirmedPurchase(purchase)
      setState({ status: 'success', purchase })
      return { status: 'success', purchase }
    } catch (error) {
      if (error instanceof ApiError && error.code === 'SIZE_SOLD_OUT') {
        pendingAttempt.current = null
        setState({ status: 'sold-out', message: error.message })
        return { status: 'sold-out' }
      } else if (error instanceof ApiError && error.status === 400) {
        pendingAttempt.current = null
        setState({
          status: 'error',
          message: error.message,
          canRetry: false,
        })
      } else {
        setState({
          status: 'error',
          message: 'Purchase not confirmed. Retry to check the same purchase.',
          canRetry: true,
        })
      }
    } finally {
      busy.current = false
    }
  }

  async function purchase(request: BuyRequest) {
    if (busy.current || pendingAttempt.current) return

    const attempt: PurchaseAttempt = {
      request: { ...request },
      key: uuidv4(),
    }

    pendingAttempt.current = attempt
    return submit(attempt)
  }

  async function retry() {
    if (pendingAttempt.current) {
      return submit(pendingAttempt.current)
    }
  }

  return { state, confirmedPurchase, purchase, retry }
}
