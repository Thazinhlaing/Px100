export interface SizeStock {
  size: string
  remaining: number
}

export interface InventoryResponse {
  productId: string
  name: string
  description: string
  colorway: string
  imageUrl: string | null
  sizeSystem: string
  initialQuantity: number
  remaining: number
  sizes: SizeStock[]
}

export interface BuyRequest {
  productId: string
  size: string
  quantity: 1
}

export interface BuyResponse {
  purchaseId: string
  productId: string
  size: string
  quantity: number
  sizeRemainingAfterPurchase: number
}

export interface ErrorResponse {
  code: string
  message: string
}