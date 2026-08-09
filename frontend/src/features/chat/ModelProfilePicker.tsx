import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { listModelProfiles, setConversationProfile } from '../../api/profiles'
import { getConversation } from '../../api/chat'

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

  const assign = useMutation({
    mutationFn: (profileId: string | null) => setConversationProfile(conversationId, profileId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['conversation', conversationId] })
    },
  })

  if (!profiles || profiles.length === 0) {
    return null
  }

  return (
    <label className="profile-picker">
      <span className="chips-label">Profil</span>
      <select
        value={conversation?.modelProfileId ?? ''}
        onChange={(event) => assign.mutate(event.target.value || null)}
        disabled={assign.isPending}
      >
        <option value="">Standard (ohne Systemprompt)</option>
        {profiles.map((profile) => (
          <option key={profile.id} value={profile.id}>
            {profile.name}
          </option>
        ))}
      </select>
    </label>
  )
}
