import type { SizeStock } from '../types/product'

interface SizeSelectorProps {
  sizes: SizeStock[]
  selectedSize: string | null
  onSelect: (size: string) => void
  disabled?: boolean
}

export function SizeSelector({
  sizes,
  selectedSize,
  onSelect,
  disabled = false,
}: SizeSelectorProps) {
  return (
    <fieldset disabled={disabled}>
      <legend className="mb-3 font-medium">Select size (UK)</legend>

      <div className="flex flex-wrap gap-3">
        {sizes.map(({ size, remaining }) => (
          <button
            key={size}
            type="button"
            aria-pressed={selectedSize === size}
            disabled={remaining === 0}
            onClick={() => onSelect(size)}
            className={`rounded-lg border px-5 py-3 font-medium
              focus-visible:outline-2 focus-visible:outline-offset-2
              disabled:cursor-not-allowed disabled:opacity-40 ${
                selectedSize === size
                  ? 'border-stone-900 bg-stone-900 text-white'
                  : 'border-stone-300 bg-white text-stone-900'
              }`}
          >
            {size}
            {remaining === 0 && (
              <span className="block text-xs">Sold out</span>
            )}
          </button>
        ))}
      </div>
    </fieldset>
  )
}