import { lazy, Suspense } from 'react'

/** Three.js is ~500kB — only load it when a page that shows the 3D view actually mounts. */
const ExplodedViewImpl = lazy(() =>
  import('./ExplodedView').then((m) => ({ default: m.ExplodedView })),
)

export function ExplodedView(props: { variant?: 'headphones' | 'lantern'; className?: string }) {
  return (
    <Suspense fallback={<div className={props.className} aria-hidden />}>
      <ExplodedViewImpl {...props} />
    </Suspense>
  )
}
