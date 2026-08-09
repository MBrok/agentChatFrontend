import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getConversationMcpServers, setConversationMcpServers } from '../../api/chat'
import { listMcpServers } from '../../api/mcp'

/**
 * Per-conversation tool selection (PLAN.md §10).
 *
 * Servers that are not READY are shown but cannot be enabled — silently
 * offering a tool that cannot run is worse than showing why it is unavailable.
 */
export function McpServerChips({ conversationId }: { conversationId: string }) {
  const queryClient = useQueryClient()

  const { data: servers } = useQuery({
    queryKey: ['mcp-servers'],
    queryFn: ({ signal }) => listMcpServers(signal),
  })

  const { data: selection } = useQuery({
    queryKey: ['conversation-mcp', conversationId],
    queryFn: ({ signal }) => getConversationMcpServers(conversationId, signal),
  })

  const update = useMutation({
    mutationFn: (serverIds: string[]) => setConversationMcpServers(conversationId, serverIds),
    onSuccess: () =>
      void queryClient.invalidateQueries({ queryKey: ['conversation-mcp', conversationId] }),
  })

  if (!servers || servers.length === 0) {
    return null
  }

  const selected = new Set(selection?.serverIds ?? [])

  const toggle = (id: string) => {
    const next = new Set(selected)
    if (next.has(id)) {
      next.delete(id)
    } else {
      next.add(id)
    }
    update.mutate([...next])
  }

  return (
    <div className="chips">
      <span className="chips-label">Werkzeuge</span>
      {servers.map((server) => {
        const usable = server.status === 'READY'
        const on = selected.has(server.id)
        return (
          <button
            key={server.id}
            type="button"
            className={`chip${on ? ' on' : ''}${usable ? '' : ' unusable'}`}
            onClick={() => usable && toggle(server.id)}
            disabled={!usable}
            title={
              usable
                ? `${server.tools.length} Tool(s)`
                : `Nicht verfügbar: ${server.lastError ?? server.status}`
            }
          >
            {server.key}
            {usable && <span className="chip-count">{server.tools.length}</span>}
          </button>
        )
      })}
    </div>
  )
}
