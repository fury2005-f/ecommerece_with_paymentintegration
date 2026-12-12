import rows from '../lib/preview.json'
import { ProductGlyph } from './ProductGlyph'

// The six rows of the contact sheet have slightly different heights.
const edges = [0, 266, 501, 754, 981, 1219, 1448]
export function Photo({ sku }: { sku: string }) {
  const index = rows.findIndex(row => row.sku === sku)
  if (index < 0) return <ProductGlyph sku={sku} plain className="plate__glyph" />
  const row = Math.floor(index / 4)
  const height = edges[row + 1] - edges[row]
  return <div className="product-photo" aria-hidden style={{
    aspectRatio: 271.5 / height,
    backgroundSize: '400% ' + (144800 / height) + '%',
    backgroundPosition: (index % 4 * 100 / 3) + '% ' + (100 * edges[row] / (1448 - height)) + '%'
  }} />
}
