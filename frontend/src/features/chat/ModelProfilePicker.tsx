import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { listModelProfiles, setConversationProfile } from '../../api/profiles'
import { getConversation } from '../../api/chat'
import { listA2aAgents, setConversationMode } from '../../api/agents'

/** Picks the profile that supplies the system prompt for this conversation. */
export function ModelProfilePicker({ conversationId }: { conversationId: string }) {
  const queryClient = useQueryClient()

  const { data: profiles } = useQuery({
    queryKey: ['model-profiles'],
    queryFn: ({ signal }) => listModelProfiles(signal),
  })

  const { data: conversation } = useQuery({
    queryKey: ['conversation', conversationId],
    queryFn: ({ signal }) => getConversation(conversationId, signal),
  })

  const { data: remoteAgents } = useQuery({
    queryKey: ['a2a-agents'],
    queryFn: ({ signal }) => listA2aAgents(signal),
  })

  // Local and remote agents are one choice for the user, so they share one
  // control. The value is prefixed because the two are stored differently:
  // a local agent is a profile on a DIRECT conversation, a remote one switches
  // the conversation's mode entirely.
  const assign = useMutation({
    mutationFn: async (value: string) => {
      if (value.startsWith('remote:')) {
        return setConversationMode(conversationId, 'A2A', value.slice('remote:'.length))
      }
      await setConversationMode(conversationId, 'DIRECT', null)
      return setConversationProfile(conversationId, value ? value.slice('local:'.length) : null)
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['conversation', conversationId] })
      // The sidebar shows the chosen agent, so it has to refetch too — without
      // this the list keeps showing the previous one until something else
      // happens to invalidate it.
      void queryClient.invalidateQueries({ queryKey: ['conversations'] })
    },
  })

  const hasAny = (profiles?.length ?? 0) > 0 || (remoteAgents?.length ?? 0) > 0
  if (!hasAny) {
    return null
  }

  const current =
    conversation?.mode === 'A2A'
      ? `remote:${conversation.a2aAgentId ?? ''}`
      : conversation?.modelProfileId
        ? `local:${conversation.modelProfileId}`
        : ''

  return (
    <label className="profile-picker">
      <span className="chips-label">Agent</span>
      <select
        value={current}
        onChange={(event) => assign.mutate(event.target.value)}
        disabled={assign.isPending}
      >
        <option value="">Standard (ohne Systemprompt)</option>
        {(profiles?.length ?? 0) > 0 && (
          <optgroup label="Lokal">
            {profiles?.map((profile) => (
              <option key={profile.id} value={`local:${profile.id}`}>
                {profile.name}
              </option>
            ))}
          </optgroup>
        )}
        {(remoteAgents?.length ?? 0) > 0 && (
          <optgroup label="Remote (A2A)">
            {remoteAgents?.map((agent) => (
              <option key={agent.id} value={`remote:${agent.id}`}>
                {agent.name}
              </option>
            ))}
          </optgroup>
        )}
      </select>
    </label>
  )
}
