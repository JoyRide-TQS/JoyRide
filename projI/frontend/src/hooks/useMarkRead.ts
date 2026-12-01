import { useMutation, useQueryClient, type QueryKey } from '@tanstack/react-query'

/**
 * Marks one message of a list (the tourist's notifications, the operator's problem reports) as read: the list shows it
 * at once, and is then loaded again.
 */
export function useMarkRead<T extends { id: string; read: boolean }>(
  queryKey: QueryKey,
  markRead: (id: string) => Promise<void>,
) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: markRead,
    onSuccess: (_, id) => {
      queryClient.setQueryData<T[]>(queryKey, (current) =>
        current?.map((message) => (message.id === id ? { ...message, read: true } : message)),
      )
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey }),
  })
}
