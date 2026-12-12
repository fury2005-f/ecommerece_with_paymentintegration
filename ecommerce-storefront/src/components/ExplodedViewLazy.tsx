import { lazy, Suspense, type ReactNode } from 'react'

/** Three.js is ~500kB — only load it when a page that shows the 3D view actually mounts. */
const ExplodedViewImpl = lazy(() =>
  import('./ExplodedView').then((m) => ({ default: m.ExplodedView })),
)

/** `fallback` is shown while the 3D chunk loads, so the stage is never empty. */
export function ExplodedView(props: { variant?: 'headphones' | 'lantern'; className?: string; fallback?: ReactNode }) {
  const { fallback, ...rest } = props
  return (
    <Suspense fallback={fallback ?? <div className={props.className} aria-hidden />}>
      <ExplodedViewImpl fallback={fallback} {...rest} />
    </Suspense>
  )
}
