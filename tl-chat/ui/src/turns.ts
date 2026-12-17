import type { ChatMessage, UserMessage } from './types'

/** A turn of the conversation: what opened it, and everything that followed until the next one. */
export interface RunTurn {
  id: string
  user?: UserMessage
  events: ChatMessage[]
  /**
   * Position of the turn in the conversation, which is how the server addresses it for editing,
   * regenerating and rating. Counted over the messages that open a turn, of which each recorded
   * turn has one (`turnsJsonToMessages`), so it is the index of the turn in the server's log.
   */
  index: number
}

/** The turns the messages of a conversation belong to, in their order. */
export function groupTurns(messages: ChatMessage[]): RunTurn[] {
  const turns: RunTurn[] = []
  let index = -1
  let current: RunTurn = { id: 'run-0', events: [], index: -1 }

  const flush = () => {
    if (current.user || current.events.length) turns.push(current)
  }

  for (const message of messages) {
    if (message.type === 'user') {
      flush()
      index += 1
      current = { id: `run-${message.id}`, user: message, events: [], index }
      continue
    }
    if (message.type === 'notice' && message.kind === 'lead_woken') {
      // A turn no message of the user started: the line stands where the bubble would.
      flush()
      index += 1
      current = { id: `run-${message.id}`, events: [message], index }
      continue
    }
    if (message.type === 'tool_result') continue
    current.events.push(message)
  }
  flush()
  return turns
}
