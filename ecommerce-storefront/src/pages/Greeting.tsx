import { useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import anime from 'animejs'
import { useAuth } from '../lib/auth'
import { prefersReducedMotion } from '../lib/motion'
import '../styles/greeting.css'

const DROPS = 22

/** Says hello, bursts the bubble, then hands over to `children`. */
export function Greeting({ children }: { children: ReactNode }) {
  const { user } = useAuth()
  const [done, setDone] = useState(prefersReducedMotion)
  const root = useRef<HTMLElement>(null)
  const hour = new Date().getHours()
  const hello = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening'

  useLayoutEffect(() => {
    if (done) return
    const q = (s: string) => root.current!.querySelectorAll(s)
    // droplets fly just past the bubble, whatever the screen size
    const reach = q('.hello__bubble')[0].clientWidth * 0.72
    const angle = (i: number) => (i / DROPS) * Math.PI * 2
    const tl = anime.timeline({ easing: 'easeOutExpo', complete: () => setDone(true) })
      .add({ targets: q('.hello__word'), translateY: ['110%', '0%'], duration: 900, delay: anime.stagger(130) })
      .add({ targets: q('.hello__fade'), opacity: [0, 1], translateY: [20, 0], duration: 600 }, 500)
      // the bubble strains, then pops
      .add({ targets: q('.hello__bubble'), scale: [{ value: 0.92, duration: 260 }, { value: 1.1, duration: 240 }], easing: 'easeInOutSine' }, 1800)
      .add({ targets: q('.hello__bubble'), scale: 1.5, opacity: 0, duration: 220, easing: 'easeOutQuad' }, 2300)
      .add({ targets: q('.hello__ring'), scale: [1, 1.9], opacity: [{ value: 0.9, duration: 1 }, { value: 0, duration: 600, easing: 'linear' }], duration: 600 }, 2300)
      .add({
        targets: q('.hello__drop'),
        translateX: (_: Element, i: number) => [Math.cos(angle(i)) * reach * 0.6, Math.cos(angle(i)) * reach * (i % 2 ? 1.5 : 1.1)],
        translateY: (_: Element, i: number) => [Math.sin(angle(i)) * reach * 0.6, Math.sin(angle(i)) * reach * (i % 2 ? 1.5 : 1.1) + 60],
        scale: [1, 0.2],
        opacity: [{ value: 1, duration: 1 }, { value: 0, duration: 650, easing: 'easeInQuad' }],
        duration: 700,
      }, 2300)
      .add({ targets: q('h1, .hello__fade'), opacity: 0, scale: 1.12, duration: 420, easing: 'easeInQuad' }, 2450)
    return () => tl.pause()
  }, [done])

  if (done) return <>{children}</>

  return (
    <main className="hello" ref={root}>
      <div className="hello__bubble" aria-hidden><img src="/aurora.png" alt="" /></div>
      <div className="hello__ring" aria-hidden />
      {Array.from({ length: DROPS }, (_, i) => <i className="hello__drop" key={i} aria-hidden />)}
      <h1 aria-label={hello}>
        {hello.split(' ').map((word) => (
          <span className="hello__clip" key={word} aria-hidden><span className="hello__word">{word}</span></span>
        ))}
      </h1>
      <p className="hello__fade">{user ? `Welcome back, ${user.displayName}.` : 'Welcome to Glassbox.'}</p>
      <button className="hello__fade hello__cue" onClick={() => setDone(true)}>Skip</button>
    </main>
  )
}
