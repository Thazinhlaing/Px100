import type {
  BuyRequest,
  BuyResponse,
  ErrorResponse,
  InventoryResponse,
} from '../types/product'

const baseUrl = import.meta.env.VITE_API_BASE_URL?.replace(/\/+$/, '')

export class ApiError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

async function request<T>(
  path: string,
  options: RequestInit = {},
): Promise<T> {
  if (!baseUrl) {
    throw new Error('VITE_API_BASE_URL is not configured.')
  }

  const response = await fetch(`${baseUrl}${path}`, {
    ...options,
    cache: 'no-store',
  })

  if (!response.ok) {
    const error: Partial<ErrorResponse> | null = await response
      .json()
      .catch(() => null)

    throw new ApiError(
      response.status,
      error?.code ?? 'REQUEST_FAILED',
      error?.message ?? 'Unable to complete the request.',
    )
  }

  return response.json() as Promise<T>
}

export function getInventory(
  signal?: AbortSignal,
): Promise<InventoryResponse> {
  return request('/inventory', { signal })
}

export function buyProduct(
  purchase: BuyRequest,
  idempotencyKey: string,
  signal?: AbortSignal,
): Promise<BuyResponse> {
  return request('/buy', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': idempotencyKey,
    },
    body: JSON.stringify(purchase),
    signal,
  })
}