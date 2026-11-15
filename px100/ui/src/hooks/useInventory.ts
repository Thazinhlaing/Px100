import { useCallback, useEffect, useRef, useState } from 'react'
import { getInventory } from '../services/productApi'
import type { InventoryResponse } from '../types/product'

export function useInventory() {
  const [inventory, setInventory] = useState<InventoryResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const activeRequest = useRef<AbortController | null>(null)

  const refresh = useCallback(async () => {
    activeRequest.current?.abort()

    const controller = new AbortController()
    activeRequest.current = controller

    setLoading(true)
    setError(null)

    try {
      const data = await getInventory(controller.signal)

      if (!controller.signal.aborted) {
        setInventory(data)
      }
    } catch {
      if (!controller.signal.aborted) {
        setError('Unable to load inventory. Please try again.')
      }
    } finally {
      if (!controller.signal.aborted) {
        setLoading(false)
      }
    }
  }, [])

  useEffect(() => {
    void refresh()

    return () => activeRequest.current?.abort()
  }, [refresh])

  return { inventory, loading, error, refresh }
}