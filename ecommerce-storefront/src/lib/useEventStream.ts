import { useEffect, useRef, useState } from 'react'
import { hosted } from './links'
import { api, eventStreamUrl } from './api'
import type { StreamEvent } from './types'

export interface StreamState {
  events: StreamEvent[]
  connected: boolean
}

/**
 * Subscribes to GET /api/events/stream (SSE). The server replays its last ~200 events to
 * every new subscriber, so this hook holds the full visible history and appends live ones.
 * Auto-reconnects with backoff.
 */
export function useEventStream(limit = 400): StreamState {
  const [events, setEvents] = useState<StreamEvent[]>([])
  const [connected, setConnected] = useState(false)
  const esRef = useRef<EventSource | null>(null)

  useEffect(() => {
    let retry = 0
    let stopped = false
    let timer: ReturnType<typeof setTimeout> | undefined

    if (hosted) {
      const poll = async () => {
        try {
          const rows = await api.recentEvents()
          if (!stopped) { setEvents(rows); setConnected(true) }
        } catch { if (!stopped) setConnected(false) }
        if (!stopped) timer = setTimeout(poll, 15000)
      }
      void poll()
      return () => { stopped = true; clearTimeout(timer) }
    }

    const connect = () => {
      if (stopped) return
      const es = new EventSource(eventStreamUrl, { withCredentials: true })
      esRef.current = es

      es.onopen = () => {
        retry = 0
        setConnected(true)
      }
      es.addEventListener('event', (ev) => {
        try {
          const parsed = JSON.parse((ev as MessageEvent).data) as StreamEvent
          setEvents((prev) => {
            const next = [...prev, parsed]
            return next.length > limit ? next.slice(next.length - limit) : next
          })
        } catch { /* ignore malformed frame */ }
      })
      es.onerror = () => {
        setConnected(false)
        es.close()
        if (stopped) return
        retry = Math.min(retry + 1, 6)
        timer = setTimeout(connect, 500 * 2 ** (retry - 1))
      }
    }

    connect()
    return () => {
      stopped = true
      clearTimeout(timer)
      esRef.current?.close()
    }
  }, [limit])

  return { events, connected }
}
