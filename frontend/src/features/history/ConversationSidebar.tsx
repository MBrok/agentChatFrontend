import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { NavLink, useNavigate, useParams } from 'react-router-dom'
import { createConversation, deleteConversation, listConversations } from '../../api/chat'
import { listModelProfiles } from '../../api/profiles'
import { SessionPanel } from '../auth/SessionPanel'

export function ConversationSidebar({
  collapsed,
  onToggle,
}: {
  collapsed: boolean
  onToggle: () => void
}) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { id: activeId } = useParams()

  const { data: conversations, isPending } = useQuery({
    queryKey: ['conversations'],
    queryFn: ({ signal }) => listConversations(signal),
  })

  // The list used to show the engine mode, which stays DIRECT whichever local
  // agent is picked — it read as stale state. The agent is what the user chose,
  // so that is what belongs here.
  const { data: profiles } = useQuery({
    queryKey: ['model-profiles'],
    queryFn: ({ signal }) => listModelProfiles(signal),
  })

  const create = useMutation({
    mutationFn: createConversation,
    onSuccess: (conversation) => {
      void queryClient.invalidateQueries({ queryKey: ['conversations'] })
      navigate(`/c/${conversation.id}`)
    },
  })

  const remove = useMutation({
    mutationFn: deleteConversation,
    onSuccess: (_result, deletedId) => {
      void queryClient.invalidateQueries({ queryKey: ['conversations'] })
      if (deletedId === activeId) {
        navigate('/')
      }
    },
  })

  return (
    <aside className="sidebar">
      <div className="sidebar-top">
        <button
          type="button"
          className="icon-button"
          onClick={onToggle}
          aria-label={collapsed ? 'Menü ausklappen' : 'Menü einklappen'}
          title={collapsed ? 'Menü ausklappen' : 'Menü einklappen'}
        >
          <span aria-hidden="true">{collapsed ? '›' : '‹'}</span>
        </button>
        {!collapsed && <span className="wordmark">ChatFrontend</span>}
      </div>

      <button
        type="button"
        className="new-chat"
        onClick={() => create.mutate()}
        disabled={create.isPending}
        title="Neue Unterhaltung"
      >
        <span className="new-chat-plus" aria-hidden="true">+</span>
        <span className="new-chat-label">Neue Unterhaltung</span>
      </button>

      <nav>
        {isPending && <p className="muted small">Lade…</p>}
        {conversations?.length === 0 && (
          <p className="muted small">Noch keine Unterhaltungen.</p>
        )}
        <ul>
          {conversations?.map((conversation) => (
            <li key={conversation.id}>
              <NavLink
                to={`/c/${conversation.id}`}
                className={({ isActive }) => (isActive ? 'conv active' : 'conv')}
              >
                <span className="conv-title">{conversation.title ?? 'Ohne Titel'}</span>
                <span className="conv-meta">
                  {conversation.mode === 'A2A'
                    ? 'Remote-Agent'
                    : (profiles?.find((p) => p.id === conversation.modelProfileId)?.name ??
                      'Standard')}
                </span>
              </NavLink>
              <button
                type="button"
                className="conv-delete"
                aria-label="Unterhaltung löschen"
                title="Unterhaltung löschen"
                onClick={() => remove.mutate(conversation.id)}
              >
                ×
              </button>
            </li>
          ))}
        </ul>
      </nav>

      <SessionPanel collapsed={collapsed} />

      <footer className="sidebar-footer">
        <NavLink to="/settings/models" className="settings-link" title="Lokale Agenten">
          <span>Lokale Agenten</span>
        </NavLink>
        <NavLink to="/settings/agents" className="settings-link" title="Remote-Agenten">
          <span>Remote-Agenten</span>
        </NavLink>
        <NavLink to="/settings/mcp" className="settings-link" title="MCP-Server">
          <span>MCP-Server</span>
        </NavLink>
        <NavLink to="/settings/model" className="settings-link" title="Modell">
          <span>Modell</span>
        </NavLink>
      </footer>
    </aside>
  )
}
