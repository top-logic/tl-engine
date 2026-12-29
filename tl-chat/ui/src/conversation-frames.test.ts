import { describe, expect, it } from 'vitest'
import { FrameSequence, readBatch, readSnapshot } from './conversation-frames'

describe('the numbers of the batches a store has seen', () => {
  it('takes the first batch as it comes, and then one batch after the other', () => {
    const sequence = new FrameSequence()
    expect(sequence.accept(7)).toBe('apply')
    expect(sequence.accept(8)).toBe('apply')
    expect(sequence.current).toBe(8)
  })

  it('drops a batch it holds already', () => {
    const sequence = new FrameSequence()
    sequence.takeSnapshot(5)
    expect(sequence.accept(5)).toBe('held')
    expect(sequence.accept(3)).toBe('held')
    expect(sequence.current).toBe(5)
  })

  it('goes on from a batch that follows one it missed', () => {
    const sequence = new FrameSequence()
    sequence.takeSnapshot(2)
    expect(sequence.accept(4)).toBe('gap')
    expect(sequence.accept(5)).toBe('apply')
  })

  it('takes a snapshot only when it is the first or newer than what the store holds', () => {
    const sequence = new FrameSequence()
    expect(sequence.takeSnapshot(3)).toBe(true)
    expect(sequence.takeSnapshot(3)).toBe(false)
    expect(sequence.takeSnapshot(1)).toBe(false)
    expect(sequence.current).toBe(3)
    expect(sequence.takeSnapshot(6)).toBe(true)
    expect(sequence.accept(7)).toBe('apply')
  })
})

describe('reading what a control delivers', () => {
  it('reads a batch with its frames', () => {
    expect(readBatch({ seq: 2, frames: [{ event: 'run_started', data: { runId: 'r1' } }, { event: 'heartbeat' }] }))
      .toEqual({
        seq: 2,
        frames: [
          { event: 'run_started', data: { runId: 'r1' } },
          { event: 'heartbeat', data: {} },
        ],
      })
  })

  it('reads nothing out of what is no batch', () => {
    expect(readBatch(undefined)).toBeUndefined()
    expect(readBatch({ frames: [] })).toBeUndefined()
    expect(readBatch({ seq: 1, frames: 'x' })).toBeUndefined()
  })

  it('reads a snapshot, a conversation not stored yet as no chat', () => {
    expect(readSnapshot({ seq: 4, sessionId: 's1', transcript: { id: 's1', turnsJson: '' } })).toMatchObject({
      seq: 4,
      sessionId: 's1',
      transcript: { id: 's1' },
    })
    expect(readSnapshot({ seq: 0 })).toMatchObject({ seq: 0, sessionId: '' })
    expect(readSnapshot(null)).toBeUndefined()
  })
})
