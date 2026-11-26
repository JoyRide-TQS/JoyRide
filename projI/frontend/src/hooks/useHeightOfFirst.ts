import { useLayoutEffect, useRef, useState } from 'react'

/**
 * The height of a list's first `count` items, to show only them and scroll to the others (e.g. the newest payments
 * of the tourist dashboard); undefined (no limit) while it has no more than `count` items. Measured, not fixed, as a
 * row grows with a long title or larger text, and measured again when the list changes size (e.g. the window is
 * resized). The list must be positioned (e.g. `relative`), so its items' offsetTop is measured from it.
 */
export function useHeightOfFirst<T extends HTMLElement>(count: number, itemCount: number) {
  const listRef = useRef<T>(null)
  const [maxHeight, setMaxHeight] = useState<number | undefined>(undefined)

  useLayoutEffect(() => {
    const list = listRef.current
    if (!list) return
    const measure = () => {
      const last = list.children[count - 1] as HTMLElement | undefined
      setMaxHeight(itemCount > count && last ? last.offsetTop + last.offsetHeight : undefined)
    }
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(list)
    return () => observer.disconnect()
  }, [count, itemCount])

  return { listRef, maxHeight }
}
