import { Link } from 'react-router-dom'
import type { Product } from '../lib/types'
import { rupees } from '../lib/format'
import { StockGauge } from './StockGauge'
import { Photo } from './Photo'

export function SpecPlate({ product }: { product: Product }) {
  const out = product.available === 0
  return (
    <Link to={`/p/${encodeURIComponent(product.sku)}`} className={`plate${out ? ' plate--out' : ''}`}>
      <div className="plate__figure" onPointerMove={e => {
        if (e.pointerType !== "mouse") return
        const box = e.currentTarget.getBoundingClientRect()
        e.currentTarget.style.setProperty("--ry", ((e.clientX-box.left)/box.width-.5)*22+"deg")
        e.currentTarget.style.setProperty("--rx", (.5-(e.clientY-box.top)/box.height)*22+"deg")
      }}>
        <Photo sku={product.sku} />
      </div>
      <div className="plate__body">
        <div className="plate__line">
          <h3 className="plate__name">{product.name}</h3>
          <span className="plate__price">{rupees(product.pricePaise)}</span>
        </div>
        <div className="plate__meta">
          {product.available != null && <StockGauge available={product.available} />}
        </div>
      </div>
    </Link>
  )
}
