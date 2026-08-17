import { useCallback, useEffect, useRef, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { cancelTurn, startTurn } from '../../api/chat'
import { ApiError } from '../../api/client'
import { openTurnStream, type ChatEvent } from '../../api/events'
import type { ToolCall } from './ToolCallCard'
import { useModelKey } from '../auth/ModelKeyContext'
import { useSession } from '../auth/SessionContext'

export type TurnStatus = 'idle' | 'streaming' | 'error'

export interface Usage {
  inputTokens: number
  outputTokens: number
}

/**
 * Drives one turn: starts it, streams it, and hands the finished message back
 * to the query cache.
 *
 * Deltas are accumulated in a ref and flushed on `requestAnimationFrame`.
 * Calling `setState` per token melts the render loop on a long response — the
 * model emits far more chunks per second than the screen can paint.
 */
export function useTurnStream(conversationId: string | undefined) {
  const queryClient = useQueryClient()
  const { key: modelKey, clearKey } = useModelKey()
  const { session } = useSession()

  const [streamingText, setStreamingText] = useState('')
  const [status, setStatus] = useState<TurnStatus>('idle')
  const [error, setError] = useState<string | null>(null)
  const [usage, setUsage] = useState<Usage | null>(null)
  const [toolCalls, setToolCalls] = useState<ToolCall[]>([])
  // Shown straight away so the chat reacts to the send, rather than sitting
  // still until the model is finished. Replaced by the persisted row as soon as
  // the refetch below lands.
  const [pendingUserText, setPendingUserText] = useState<string | null>(null)

  const bufferRef = useRef('')
  const frameRef = useRef<number | null>(null)
  const closeRef = useRef<(() => void) | null>(null)
  const turnIdRef = useRef<string | null>(null)

  const flush = useCallback(() => {
    frameRef.current = null
    setStreamingText(bufferRef.current)
  }, [])

  const scheduleFlush = useCallback(() => {
    if (frameRef.current === null) {
      frameRef.current = requestAnimationFrame(flush)
    }
  }, [flush])

  const reset = useCallback(() => {
    if (frameRef.current !== null) {
      cancelAnimationFrame(frameRef.current)
      frameRef.current = null
    }
    bufferRef.current = ''
    setStreamingText('')
    setToolCalls([])
    turnIdRef.current = null
  }, [])

  // Tear the stream down if the component unmounts or the conversation changes.
  useEffect(() => {
    return () => {
      closeRef.current?.()
      if (frameRef.current !== null) {
        cancelAnimationFrame(frameRef.current)
      }
    }
  }, [conversationId])

  const handleEvent = useCallback(
    (event: ChatEvent) => {
      switch (event.type) {
        case 'text_delta':
          bufferRef.current += event.text
          scheduleFlush()
          break
        case 'usage':
          setUsage({ inputTokens: event.inputTokens, outputTokens: event.outputTokens })
          break
        case 'tool_call':
          // Rendered immediately, so a slow tool shows as running rather than as
          // the stream having stalled.
          setToolCalls((current) => [
            ...current,
            {
              id: event.id,
              serverKey: event.server,
              toolName: event.tool,
              args: event.args,
            },
          ])
          break
        case 'tool_result':
          setToolCalls((current) =>
            current.map((call) =>
              call.id === event.id
                ? { ...call, result: event.result, ok: event.ok, durationMs: event.millis }
                : call,
            ),
          )
          break
        case 'failure':
          setError(`${event.code}: ${event.message}`)
          setStatus('error')
          break
        default:
          // message_start and the A2A events. Absence is the contract, so
          // unknown types are ignored rather than treated as errors.
          break
      }
    },
    [scheduleFlush],
  )

  const send = useCallback(
    async (targetConversationId: string, text: string) => {
      if (!modelKey) {
        setStatus('error')
        setError('Kein LiteLLM-Key gesetzt.')
        return
      }

      setError(null)
      setUsage(null)
      setToolCalls([])
      bufferRef.current = ''
      setStreamingText('')
      setPendingUserText(text)
      setStatus('streaming')

      try {
        const accepted = await startTurn(targetConversationId, text, modelKey,
          session?.sessionId)
        turnIdRef.current = accepted.turnId

        // The user message is written before the turn id comes back, so it can
        // be fetched now instead of waiting for the whole answer.
        await queryClient.invalidateQueries({ queryKey: ['messages', targetConversationId] })
        setPendingUserText(null)

        closeRef.current = openTurnStream(accepted.turnId, {
          onEvent: handleEvent,
          onClose: async (streamError) => {
            closeRef.current = null
            // Await the refetch before dropping the streamed text. Clearing it
            // first leaves a gap in which the finished answer is on screen
            // nowhere: no longer streaming, not yet fetched.
            await queryClient.invalidateQueries({
              queryKey: ['messages', targetConversationId],
            })
            void queryClient.invalidateQueries({ queryKey: ['conversations'] })
            reset()
            setStatus((current) => {
              if (streamError && current === 'streaming') {
                setError(streamError.message)
                return 'error'
              }
              return current === 'error' ? 'error' : 'idle'
            })
          },
        })
      } catch (e) {
        setStatus('error')
        setPendingUserText(null)
        setError(e instanceof Error ? e.message : String(e))
        // The key was missing or rejected. Drop it so the prompt comes back
        // rather than leaving the user retrying with a key that cannot work.
        if (e instanceof ApiError && e.status === 401) {
          clearKey()
        }
      }
    },
    [clearKey, handleEvent, modelKey, queryClient, reset, session],
  )

  const cancel = useCallback(async () => {
    const turnId = turnIdRef.current
    if (!turnId) return
    try {
      await cancelTurn(turnId)
    } catch {
      // The turn may have finished between the click and the request; the
      // stream closing handles the UI either way.
    }
  }, [])

  return { streamingText, status, error, usage, toolCalls, pendingUserText, send, cancel }
}
