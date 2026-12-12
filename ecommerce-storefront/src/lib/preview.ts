import rows from './preview.json'
import type { Product } from './types'

export const previewCategories = ['Electronics','Home & Kitchen','Apparel','Outdoors','Books'].map((name,id) => ({
  name, id, slug: name.split(' ')[0].toLowerCase(), description: null
}))

export const preview: (Product & {slug: string})[] = rows.map(row => ({
  ...row, categoryId: null, active: false, imageUrl: null, threeDModelUrl: null,
  available: null, reserved: null, stockStatus: 'out'
}))
