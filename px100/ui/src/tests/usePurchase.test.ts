// @vitest-environment jsdom
import { act, cleanup, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { buyProduct } from '../services/productApi'
import { usePurchase } from '../hooks/usePurchase'

vi.mock('../services/productApi', () => ({
  buyProduct: vi.fn(),
  ApiError: class extends Error {},
}))

const request = { productId: 'px100-sneaker', size: '7', quantity: 1 } as const
const confirmation = {
  purchaseId: 'first-reference', productId: request.productId,
  size: '7', quantity: 1, sizeRemainingAfterPurchase: 14,
}

beforeEach(() => {
  vi.resetAllMocks()
})
afterEach(cleanup)

it('allows another purchase with a new key and keeps only the latest confirmation', async () => {
  vi.mocked(buyProduct).mockResolvedValueOnce(confirmation)
    .mockResolvedValueOnce({ ...confirmation, purchaseId: 'second-reference' })
  const { result } = renderHook(() => usePurchase())
  await act(async () => { await result.current.purchase(request) })
  await act(async () => { await result.current.purchase(request) })
  expect(result.current.confirmedPurchase?.purchaseId).toBe('second-reference')
  const calls = vi.mocked(buyProduct).mock.calls
  expect(calls[0][1]).not.toBe(calls[1][1])
})

it('blocks new purchases after network failure and retries with the original key', async () => {
  vi.mocked(buyProduct).mockRejectedValueOnce(new TypeError('Network failure'))
    .mockResolvedValueOnce(confirmation)
  const { result } = renderHook(() => usePurchase())
  await act(async () => { await result.current.purchase(request) })
  await act(async () => { await result.current.purchase({ ...request, size: '8' }) })
  expect(buyProduct).toHaveBeenCalledTimes(1)
  await act(async () => { await result.current.retry() })
  const calls = vi.mocked(buyProduct).mock.calls
  expect(calls[1]).toEqual(calls[0])
  expect(result.current.confirmedPurchase).toEqual(confirmation)
})
