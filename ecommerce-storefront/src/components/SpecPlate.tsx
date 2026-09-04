import { Link } from 'react-router-dom'
import type { Product } from '../lib/types'
import { rupees } from '../lib/format'
import { StockGauge } from './StockGauge'
import { ProductGlyph } from './ProductGlyph'

/** A product, presented as a spec plate: object drawing on paper, hairline, then the facts. */
export function SpecPlate({ product }: { product: Product }) {
  const out = (product.available ?? 0) <= 0
  return (
    <Link to={`/p/${encodeURIComponent(product.sku)}`} className={`plate${out ? ' plate--out' : ''}`}>
      <div className="plate__figure">
        <ProductGlyph sku={product.sku} className="plate__glyph" />
      </div>
      <div className="plate__body">
        <div className="plate__line">
          <h3 className="plate__name">{product.name}</h3>
          <span className="plate__price">{rupees(product.pricePaise)}</span>
        </div>
        <div className="plate__meta">
          <span className="mono plate__sku">{product.sku}</span>
          <StockGauge available={product.available} showLabel={false} />
        </div>
      </div>
    </Link>
  )
}
