import { useEffect, useRef } from 'react'
import * as THREE from 'three'
import anime from 'animejs'

/**
 * A precision object drawn as an engineering render — pale faces, blueprint-blue edges —
 * that assembles from an exploded state on load. Built entirely from primitive geometry:
 * no asset loading, so it's instant and never janks. Drag to rotate.
 *
 * This is the one deliberate non-user-triggered motion moment in the app.
 */
type Variant = 'headphones' | 'lantern'

export function ExplodedView({ variant = 'headphones', className }: { variant?: Variant; className?: string }) {
  const mountRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const mount = mountRef.current
    if (!mount) return

    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    const css = getComputedStyle(document.documentElement)
    const edgeColor = new THREE.Color((css.getPropertyValue('--signal') || '#3A5BD9').trim())
    const faceColor = new THREE.Color((css.getPropertyValue('--paper') || '#FCFCFA').trim())
    const faceColorDeep = new THREE.Color((css.getPropertyValue('--glass') || '#E8ECEF').trim())

    const scene = new THREE.Scene()
    const camera = new THREE.PerspectiveCamera(38, 1, 0.1, 100)
    camera.position.set(0, 0.4, 7.4)

    const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, powerPreference: 'high-performance' })
    renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2))
    mount.appendChild(renderer.domElement)
    renderer.domElement.style.width = '100%'
    renderer.domElement.style.height = '100%'
    renderer.domElement.style.cursor = 'grab'
    renderer.domElement.style.touchAction = 'pan-y'

    scene.add(new THREE.AmbientLight(0xffffff, 0.9))
    const key = new THREE.DirectionalLight(0xffffff, 1.1)
    key.position.set(4, 6, 6)
    scene.add(key)

    const root = new THREE.Group()
    scene.add(root)

    const faceMat = new THREE.MeshStandardMaterial({ color: faceColor, roughness: 0.85, metalness: 0.05, flatShading: true })
    const faceMatDeep = new THREE.MeshStandardMaterial({ color: faceColorDeep, roughness: 0.8, metalness: 0.05 })

    interface Part { mesh: THREE.Object3D; home: THREE.Vector3; boom: THREE.Vector3 }
    const parts: Part[] = []

    const addPart = (geo: THREE.BufferGeometry, mat: THREE.Material, pos: [number, number, number], boomDir: [number, number, number], rot?: [number, number, number]) => {
      const g = new THREE.Group()
      const solid = new THREE.Mesh(geo, mat)
      const edges = new THREE.LineSegments(
        new THREE.EdgesGeometry(geo, 22),
        new THREE.LineBasicMaterial({ color: edgeColor, transparent: true, opacity: 0.85 }),
      )
      g.add(solid, edges)
      if (rot) g.rotation.set(rot[0], rot[1], rot[2])
      const home = new THREE.Vector3(...pos)
      const boom = home.clone().add(new THREE.Vector3(...boomDir))
      g.position.copy(reduceMotion ? home : boom)
      root.add(g)
      parts.push({ mesh: g, home, boom })
    }

    if (variant === 'headphones') {
      // headband arc
      addPart(new THREE.TorusGeometry(2.15, 0.16, 12, 40, Math.PI * 1.05), faceMatDeep, [0, 0.15, 0], [0, 2.4, 0])
      // left / right earcups
      addPart(new THREE.CylinderGeometry(1.05, 1.15, 0.7, 32), faceMat, [-2.05, -0.55, 0], [-2.6, 0, 0], [0, 0, Math.PI / 2])
      addPart(new THREE.CylinderGeometry(1.05, 1.15, 0.7, 32), faceMat, [2.05, -0.55, 0], [2.6, 0, 0], [0, 0, Math.PI / 2])
      // ear pads
      addPart(new THREE.TorusGeometry(0.72, 0.28, 14, 28), faceMatDeep, [-2.42, -0.55, 0], [-1.6, 0, 0.9], [0, Math.PI / 2, 0])
      addPart(new THREE.TorusGeometry(0.72, 0.28, 14, 28), faceMatDeep, [2.42, -0.55, 0], [1.6, 0, 0.9], [0, Math.PI / 2, 0])
      // yokes
      addPart(new THREE.BoxGeometry(0.18, 1.5, 0.5), faceMatDeep, [-1.95, 0.55, 0], [0, 2.0, 0])
      addPart(new THREE.BoxGeometry(0.18, 1.5, 0.5), faceMatDeep, [1.95, 0.55, 0], [0, 2.0, 0])
    } else {
      // lantern: base, fuel chamber, glass globe (as ring cage), cap, bail handle
      addPart(new THREE.CylinderGeometry(1.15, 1.35, 0.55, 24), faceMatDeep, [0, -2.0, 0], [0, -2.4, 0])
      addPart(new THREE.CylinderGeometry(0.95, 1.1, 0.9, 20), faceMat, [0, -1.35, 0], [0, -1.6, 0])
      addPart(new THREE.CylinderGeometry(1.05, 1.05, 2.1, 18, 1, true), faceMat, [0, 0.1, 0], [0, 0, 2.6])
      addPart(new THREE.TorusGeometry(1.05, 0.06, 8, 24), faceMatDeep, [0, 1.0, 0], [0, 1.2, 0])
      addPart(new THREE.TorusGeometry(1.05, 0.06, 8, 24), faceMatDeep, [0, -0.85, 0], [0, -1.1, 0])
      addPart(new THREE.CylinderGeometry(1.1, 0.7, 0.6, 20), faceMatDeep, [0, 1.5, 0], [0, 2.4, 0])
      addPart(new THREE.TorusGeometry(0.95, 0.05, 8, 24, Math.PI), faceMatDeep, [0, 2.05, 0], [0, 2.6, 0])
    }

    root.scale.setScalar(0.92)
    root.rotation.x = -0.12

    // --- assembly animation ---
    const state = { t: reduceMotion ? 1 : 0, spin: 0 }
    if (!reduceMotion) {
      anime({
        targets: state,
        t: 1,
        duration: 1500,
        delay: 220,
        easing: 'cubicBezier(0.16, 1, 0.3, 1)',
      })
    }

    // --- drag to rotate ---
    let dragging = false
    let last = 0
    let vel = 0
    const onDown = (e: PointerEvent) => { dragging = true; last = e.clientX; vel = 0; renderer.domElement.style.cursor = 'grabbing' }
    const onMove = (e: PointerEvent) => {
      if (!dragging) return
      const dx = e.clientX - last
      last = e.clientX
      vel = dx * 0.006
      state.spin += vel
    }
    const onUp = () => { dragging = false; renderer.domElement.style.cursor = 'grab' }
    renderer.domElement.addEventListener('pointerdown', onDown)
    window.addEventListener('pointermove', onMove)
    window.addEventListener('pointerup', onUp)

    // --- size to container ---
    const resize = () => {
      const w = mount.clientWidth || 1
      const h = mount.clientHeight || 1
      renderer.setSize(w, h, false)
      camera.aspect = w / h
      camera.updateProjectionMatrix()
    }
    resize()
    const ro = new ResizeObserver(resize)
    ro.observe(mount)

    // --- render loop, paused when offscreen / hidden ---
    let raf = 0
    let visible = true
    const io = new IntersectionObserver(([entry]) => { visible = entry.isIntersecting }, { threshold: 0.05 })
    io.observe(mount)

    const tmp = new THREE.Vector3()
    const tick = () => {
      raf = requestAnimationFrame(tick)
      if (!visible) return
      for (const p of parts) {
        tmp.lerpVectors(p.boom, p.home, state.t)
        p.mesh.position.copy(tmp)
      }
      if (!dragging) {
        vel *= 0.94
        state.spin += vel
        if (!reduceMotion) state.spin += 0.0016
      }
      root.rotation.y = state.spin
      const opacity = 0.25 + 0.6 * state.t
      root.traverse((o) => {
        const anyO = o as THREE.LineSegments
        if (anyO.isLineSegments) (anyO.material as THREE.LineBasicMaterial).opacity = opacity
      })
      renderer.render(scene, camera)
    }
    tick()

    return () => {
      cancelAnimationFrame(raf)
      ro.disconnect()
      io.disconnect()
      renderer.domElement.removeEventListener('pointerdown', onDown)
      window.removeEventListener('pointermove', onMove)
      window.removeEventListener('pointerup', onUp)
      renderer.dispose()
      scene.traverse((o) => {
        const m = o as THREE.Mesh
        if (m.geometry) m.geometry.dispose()
      })
      mount.removeChild(renderer.domElement)
    }
  }, [variant])

  return <div ref={mountRef} className={className} aria-hidden />
}
