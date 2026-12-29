import type { RunState, SessionDetail } from './api'
import { readDraftAttachments, readRunState } from './api'
import type { DraftAttachment } from './types'

/**
 * What a chat control delivers of the conversation its window shows, as the browser reads it.
 *
 * The server's `ChatControl` observes the conversation while it is displayed and sends what the runs
 * do as its own transient state: batches of frames under {@link STATE_FRAMES}, numbered one after
 * the other. Its full state carries a snapshot of the conversation with the number of the last batch
 * delivered before ({@link STATE_CONVERSATION}). A batch is read from the control's patches as they
 * arrive (`subscribe` of the bridge), not from the state a component renders: the bridge merges the
 * patches of one message into the state, which would keep the last batch of them only.
 */

/** Transient state key of a batch of frames. Must match `ChatControl#STATE_FRAMES`. */
export const STATE_FRAMES = 'frames'

/** State key of the snapshot of the conversation. Must match `ChatControl#STATE_CONVERSATION`. */
export const STATE_CONVERSATION = 'conversation'

/**
 * Transient state key of the result of a prompt improvement the control started. Must match
 * `ChatControl#STATE_PROMPT_IMPROVED`.
 */
export const STATE_PROMPT_IMPROVED = 'promptImproved'

/** Field of a batch: its number. Must match `ConversationFrames.Batch#SEQ`. */
export const FIELD_SEQ = 'seq'

/** Field of a batch: its frames. Must match `ConversationFrames.Batch#FRAMES`. */
export const FIELD_FRAMES = 'frames'

/** One frame: what happened, and its payload. */
export interface Frame {
  event: string
  data: unknown
}

/** A batch of frames, numbered one above the batch before. */
export interface FrameBatch {
  seq: number
  frames: Frame[]
}

/** The conversation as a control's full state carries it (`ConversationSnapshot` of `messages.proto`). */
export interface ConversationSnapshot {
  /**
   * What names the conversation: the id of a stored chat, a key of its own (`t:<uuid>`) for a
   * conversation not stored yet; empty while the control shows none. A snapshot of another key than
   * the one a store shows is a switch to that conversation.
   */
  key: string
  /** The chat; empty for a conversation that is not stored yet. */
  sessionId: string
  /** The text the account has written in the conversation and not sent yet. */
  draft: string
  /** The files the account has attached in the conversation and not sent yet. */
  draftAttachments: DraftAttachment[]
  /** The number of the last batch delivered before the snapshot was taken. */
  seq: number
  /** The transcript; absent for a control that shows none, and for no stored chat. */
  transcript?: SessionDetail
  /** The run of the chat. */
  runState?: RunState
}

/** Reads a batch out of a patch value, `undefined` for anything else. */
export function readBatch(value: unknown): FrameBatch | undefined {
  if (value == null || typeof value !== 'object') return undefined
  const raw = value as Record<string, unknown>
  const seq = raw[FIELD_SEQ]
  const frames = raw[FIELD_FRAMES]
  if (typeof seq !== 'number' || !Array.isArray(frames)) return undefined
  return {
    seq,
    frames: (frames as { event?: unknown; data?: unknown }[])
      .filter((frame) => typeof frame?.event === 'string')
      .map((frame) => ({ event: frame.event as string, data: frame.data ?? {} })),
  }
}

/** Reads the snapshot out of a state value, `undefined` for anything else. */
export function readSnapshot(value: unknown): ConversationSnapshot | undefined {
  if (value == null || typeof value !== 'object') return undefined
  const raw = value as Record<string, unknown>
  if (typeof raw.seq !== 'number') return undefined
  return {
    key: typeof raw.key === 'string' ? raw.key : '',
    sessionId: typeof raw.sessionId === 'string' ? raw.sessionId : '',
    draft: typeof raw.draft === 'string' ? raw.draft : '',
    draftAttachments: readDraftAttachments(raw.draftAttachments) ?? [],
    seq: raw.seq,
    transcript: raw.transcript != null && typeof raw.transcript === 'object' ? (raw.transcript as SessionDetail) : undefined,
    runState: raw.runState != null ? readRunState(raw.runState) : undefined,
  }
}

/** What to do with a batch: apply it, drop it as one already held, or recover from a missed one. */
export type BatchVerdict = 'apply' | 'held' | 'gap'

/**
 * The numbers of the batches a store has seen.
 *
 * A batch is applied when its number is the next one. One with a number not above the last is in
 * what the store holds already - a snapshot that was taken after it - and is dropped. One that skips
 * a number follows a batch the store missed: the store reads the conversation again, and goes on
 * from that batch.
 */
export class FrameSequence {
  private last: number | null = null

  /** The number of the last batch the store holds; `null` before the first snapshot or batch. */
  get current(): number | null {
    return this.last
  }

  /**
   * Takes the number of a snapshot.
   *
   * @returns whether the snapshot is newer than what the store holds: the first one, or one taken
   *   after batches the store did not get.
   */
  takeSnapshot(seq: number): boolean {
    if (this.last !== null && seq <= this.last) return false
    this.last = seq
    return true
  }

  /**
   * Takes the number of a snapshot of another conversation than the one the store showed: whatever
   * its number, it is what the store shows now, and the batches go on from it.
   *
   * @returns whether batches after the snapshot were counted already - applied to the conversation
   *   left, so the store has to read the one it switched to again. The count stays where it is then,
   *   so the next batch is applied.
   */
  restart(seq: number): boolean {
    if (this.last !== null && this.last > seq) return true
    this.last = seq
    return false
  }

  /** Decides about the batch with the given number, and counts it unless it is held already. */
  accept(seq: number): BatchVerdict {
    if (this.last === null || seq === this.last + 1) {
      this.last = seq
      return 'apply'
    }
    if (seq <= this.last) return 'held'
    this.last = seq
    return 'gap'
  }
}
