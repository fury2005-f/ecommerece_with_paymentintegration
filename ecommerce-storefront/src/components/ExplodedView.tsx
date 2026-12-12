import { useEffect, useRef, useState, type ReactNode } from 'react'
import * as THREE from 'three'
import anime from 'animejs'


type Variant = 'headphones' | 'lantern'

export function ExplodedView({ variant = 'headphones', className, fallback }: { variant?: Variant; className?: string; fallback?: ReactNode }) {
  const [failed, setFailed] = useState(false)
  const mountRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const mount = mountRef.current
    if (!mount) return

    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    const scene = new THREE.Scene()
    const camera = new THREE.PerspectiveCamera(38, 1, 0.1, 100)
    camera.position.set(0, 0, 7.4)

    let renderer: THREE.WebGLRenderer
    try {
      renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true })
    } catch {
      setFailed(true)
      return
    }
    renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2))
    mount.appendChild(renderer.domElement)
    renderer.domElement.style.width = '100%'
    renderer.domElement.style.height = '100%'
    renderer.domElement.style.cursor = 'grab'
    renderer.domElement.style.touchAction = 'pan-y'

    scene.add(new THREE.AmbientLight(0xffffff, 0.9))
    const key = new THREE.DirectionalLight(0xffffff, 1.1)
    key.position.set(4, 6, 6)
    key.intensity = 3
    scene.add(key)
    const rim = new THREE.DirectionalLight(0xcbdfff, 5)
    rim.position.set(-4, 4, -3)
    scene.add(rim)

    const root = new THREE.Group()
    scene.add(root)

    const faceMat = new THREE.MeshStandardMaterial({color: 0x424752, roughness: .36, metalness: .38})
    const faceMatDeep = new THREE.MeshStandardMaterial({color: 0x202128, roughness: .75})
    const silver = new THREE.MeshStandardMaterial({color: 0xb4bdcc, metalness: .42, roughness: .29})
    const amber = new THREE.MeshStandardMaterial({color: 0xffcc87, emissive: 0xffad44, emissiveIntensity: .6})

    interface Part { mesh: THREE.Object3D; home: THREE.Vector3; boom: THREE.Vector3 }
    const parts: Part[] = []

    const addPart = (geo: THREE.BufferGeometry, mat: THREE.Material, pos: [number, number, number], boomDir: [number, number, number], rot?: [number, number, number]) => {
      const g = new THREE.Group()
      const solid = new THREE.Mesh(geo, mat)
      g.add(solid)
      if (rot) g.rotation.set(rot[0], rot[1], rot[2])
      const home = new THREE.Vector3(...pos)
      const boom = home.clone().add(new THREE.Vector3(...boomDir))
      g.position.copy(reduceMotion ? home : boom)
      root.add(g)
      parts.push({ mesh: g, home, boom })
    }

    if (variant === 'headphones') {
      const band = new THREE.TorusGeometry(1.84, .17, 24, 96, Math.PI)
      band.scale(1,1,2.25)
      addPart(band,faceMatDeep,[0,.24,0],[0,2,0])
      for (const side of [-1,1]) {
        const x = side * 1.84
        addPart(new THREE.BoxGeometry(.14,1,.48),silver,[x,-.16,0],[0,1,0])
        addPart(new THREE.BoxGeometry(.26,.4,.64),faceMat,[x,.17,0],[0,1.6,0])
        const cup = (radius: number, depth: number, offset: number, mat: THREE.Material, distance: number) => {
          const shape = new THREE.CylinderGeometry(radius,radius,depth,80)
          shape.scale(1.15,1,1)
          addPart(shape,mat,[x+offset*side,-.92,0],[side*distance,0,0],[0,0,Math.PI/2])
        }
        cup(.99,.48,0,faceMat,1.6)
        cup(.94,.08,.25,silver,2.2)
        cup(.91,.13,.34,faceMat,2.8)
        cup(.88,.18,-.3,faceMatDeep,.9)
        const cushion = new THREE.TorusGeometry(.71,.275,32,80)
        cushion.scale(1,1.15,1.18)
        addPart(cushion,faceMatDeep,[x-side*.56,-.92,0],[-side*.9,0,0],[0,Math.PI/2,0])
      }
    } else {
      // lantern: base, fuel chamber, glass globe (as ring cage), cap, bail handle
      addPart(new THREE.CylinderGeometry(1.15, 1.35, 0.55, 24), faceMatDeep, [0, -2.0, 0], [0, -2.4, 0])
      addPart(new THREE.CylinderGeometry(0.95, 1.1, 0.9, 20), faceMat, [0, -1.35, 0], [0, -1.6, 0])
      addPart(new THREE.CylinderGeometry(1.05, 1.05, 2.1, 48), amber, [0, 0.1, 0], [0, 0, 2.6])
      addPart(new THREE.TorusGeometry(1.05, 0.06, 8, 24), faceMatDeep, [0, 1.0, 0], [0, 1.2, 0])
      addPart(new THREE.TorusGeometry(1.05, 0.06, 8, 24), faceMatDeep, [0, -0.85, 0], [0, -1.1, 0])
      addPart(new THREE.CylinderGeometry(1.1, 0.7, 0.6, 20), faceMatDeep, [0, 1.5, 0], [0, 2.4, 0])
      addPart(new THREE.TorusGeometry(0.95, 0.05, 8, 24, Math.PI), faceMatDeep, [0, 2.05, 0], [0, 2.6, 0])
    }

    root.rotation.z = variant === "headphones" ? -.25 : 0
    root.rotation.x = -0.12

    // --- assembly animation ---
    const state = { t: reduceMotion ? 1 : 0, spin: -.78 }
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

    const rotate = (e: KeyboardEvent) => {
      if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return
      e.preventDefault()
      vel = 0
      state.spin += e.key === 'ArrowLeft' ? -.25 : .25
    }
    mount.addEventListener('keydown',rotate)
    window.addEventListener('pointercancel',onUp)

    // --- size to container ---
    let dirty = true
    const resize = () => {
      const w = mount.clientWidth || 1
      const h = mount.clientHeight || 1
      dirty = true
      renderer.setSize(w, h, false)
      camera.aspect = w / h
      root.scale.setScalar((variant === "headphones" ? .78 : .71) * Math.min(1,w/h))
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

    const start = performance.now()
    let lastFrame = start
    let assembly = -1
    const tmp = new THREE.Vector3()
    const tick = () => {
      raf = requestAnimationFrame(tick)
      const now = performance.now()
      const dt = Math.min(50, now - lastFrame)
      lastFrame = now
      if (!visible) return
      if (!dragging) {
        vel = reduceMotion || Math.abs(vel) < .0001 ? 0 : vel * Math.pow(.94,dt/16.67)
        state.spin += vel * dt/16.67
        if (!reduceMotion && now - start < 4800) state.spin += dt * .00012
      }
      if (!dirty && assembly === state.t && root.rotation.y === state.spin) return
      dirty = false
      assembly = state.t
      for (const p of parts) {
        tmp.lerpVectors(p.boom, p.home, state.t)
        p.mesh.position.copy(tmp)
      }
      root.rotation.y = state.spin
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
      mount.removeEventListener('keydown',rotate)
      window.removeEventListener('pointercancel',onUp)
      anime.remove(state)
      for (const mat of [faceMat,faceMatDeep,silver,amber]) mat.dispose()
      renderer.dispose()
      scene.traverse((o) => {
        const m = o as THREE.Mesh
        if (m.geometry) m.geometry.dispose()
      })
      mount.removeChild(renderer.domElement)
    }
  }, [variant])

  if (failed) return <>{fallback}<span className="no-webgl">3D unavailable on this device</span></>
  return <div ref={mountRef} className={className} role="group" aria-label="3D model. Drag or use arrow keys to rotate." tabIndex={0} />
}
