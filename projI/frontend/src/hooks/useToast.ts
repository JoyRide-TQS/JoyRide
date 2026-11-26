import { useCallback, useState } from 'react'

/** A short message shown for a while (Toast); each one has its own id, so saying the same again restarts it. */
export function useToast() {
  const [toast, setToast] = useState<{ id: number; message: string } | null>(null)
  const closeToast = useCallback(() => setToast(null), [])
  const say = useCallback(
    (message: string) => setToast((previous) => ({ id: (previous?.id ?? 0) + 1, message })),
    [],
  )
  return { toast, say, closeToast }
}
