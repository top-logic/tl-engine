// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import { resetTLDownloads, TL_DATA_URL, tlSavedFiles } from '../test/tl-react-bridge'
import { dataKey, DATA_FILE } from './api'
import { bundle } from './i18n'
import { Thread } from './thread'
import type { ChatMessage, MessageFile } from './types'

/** Runs `work` and waits until its effects and what it started are done. */
async function act(work: () => unknown): Promise<void> {
  flushSync(() => void work())
  await new Promise((resolve) => setTimeout(resolve))
}

const labels = bundle('en')

const PICTURE: MessageFile = { fileId: 'AgentFile:1', name: 'shot.png', mediaType: 'image/png', size: 2048 }
const TABLE: MessageFile = { fileId: 'AgentFile:2', name: 'data.csv', mediaType: 'text/csv', size: 1536 }

const href = (id: string) => `${TL_DATA_URL}&key=${encodeURIComponent(dataKey(DATA_FILE, id))}`

const onEditSend = vi.fn(async () => true)

let container: HTMLElement
let root: Root

beforeEach(() => {
  resetTLDownloads()
  onEditSend.mockClear()
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
})

afterEach(async () => {
  await act(() => root.unmount())
  container.remove()
})

/** Shows a conversation with one message. */
async function show(files: MessageFile[] | undefined, text = '', props: object = {}): Promise<void> {
  const messages: ChatMessage[] = [{ type: 'user', id: 'u1', text, timestamp: 0, files }]
  await act(() =>
    root.render(
      React.createElement(Thread, {
        messages,
        traceMode: 'none',
        welcomeName: 'User',
        busy: false,
        regenerating: false,
        feedback: [],
        labels,
        language: 'en',
        effort: '',
        onEditSend,
        onRegenerate: () => undefined,
        onRate: () => undefined,
        title: 'Title',
        ...props,
      } as never),
    ),
  )
}

const buttons = () => [...container.querySelectorAll('button')]

/** The button a screen reader announces with the given name. */
function button(name: string): HTMLButtonElement {
  const found = buttons().find(
    (item) =>
      item.getAttribute('aria-label') === name ||
      item.textContent?.trim() === name ||
      item.querySelector('img')?.alt === name,
  )
  if (!found) throw new Error(`no button '${name}' in ${container.innerHTML}`)
  return found
}

const press = (name: string) => act(() => button(name).click())

const startEdit = () => press(labels.editAndSendAgain)

describe('the files of a message', () => {
  it('shows a picture with its name as alternative text, and opens it in full size', async () => {
    await show([PICTURE], 'Look')

    const image = container.querySelector('img')!
    expect(image.getAttribute('src')).toBe(href('AgentFile:1'))
    expect(image.alt).toBe('shot.png')
    expect(container.textContent).toContain('Look')

    await press('shot.png')
    const dialog = container.querySelector('dialog')!
    expect(dialog.getAttribute('aria-label')).toBe('shot.png')
    expect(dialog.querySelector('img')!.getAttribute('src')).toBe(href('AgentFile:1'))

    await press(labels.imageClose)
    expect(container.querySelector('dialog')).toBeNull()
    expect(document.activeElement).toBe(button('shot.png'))
  })

  it('shows any other file with name and size, and saves it', async () => {
    await show([TABLE])

    expect(container.querySelector('img')).toBeNull()
    expect(container.textContent).toContain('data.csv')
    expect(container.textContent).toContain('1.5 KB')
    const chip = buttons().find((item) => item.textContent?.includes('data.csv'))!
    await act(() => chip.click())
    expect(tlSavedFiles()).toEqual([{ url: href('AgentFile:2'), fileName: 'data.csv' }])
  })

  it('draws no picture of a type the server does not display', async () => {
    await show([{ ...PICTURE, name: 'drawing.svg', mediaType: 'image/svg+xml' }])

    expect(container.querySelector('img')).toBeNull()
    expect(container.textContent).toContain('drawing.svg')
  })

  it('offers a picture the browser cannot show as a file', async () => {
    await show([PICTURE])
    await act(() => {
      container.querySelector('img')!.dispatchEvent(new Event('error'))
    })

    expect(container.querySelector('img')).toBeNull()
    expect(buttons().some((item) => item.textContent?.includes('shot.png'))).toBe(true)
  })

  it('shows only the name of a file that is gone', async () => {
    await show([{ ...PICTURE, missing: true }, { ...TABLE, missing: true }], '', { canEdit: false })

    expect(container.textContent).toContain('shot.png')
    expect(container.textContent).toContain('data.csv')
    expect(container.querySelector('img')).toBeNull()
    expect(container.querySelector('a')).toBeNull()
    expect(buttons().filter((item) => /shot|data/.test(item.textContent ?? ''))).toEqual([])
  })

  it('takes the link off a file that turns out to be gone', async () => {
    resetTLDownloads('not-found')
    const onDownloadFailed = vi.fn()
    await show([TABLE], '', { canEdit: false, onDownloadFailed })
    await act(() => buttons().find((item) => item.textContent?.includes('data.csv'))!.click())

    expect(container.textContent).toContain('data.csv')
    expect(buttons().filter((item) => item.textContent?.includes('data.csv'))).toEqual([])
    expect(onDownloadFailed).not.toHaveBeenCalled()
  })

  it('keeps the link of a file whose download failed, and reports the failure', async () => {
    resetTLDownloads('error')
    const onDownloadFailed = vi.fn()
    await show([TABLE], '', { canEdit: false, onDownloadFailed })
    const chip = () => buttons().find((item) => item.textContent?.includes('data.csv'))!
    await act(() => chip().click())
    expect(onDownloadFailed.mock.calls).toEqual([['data.csv']])
    expect(tlSavedFiles()).toEqual([])

    resetTLDownloads()
    await act(() => chip().click())
    expect(tlSavedFiles()).toEqual([{ url: href('AgentFile:2'), fileName: 'data.csv' }])
  })

  it('shows a file the server has not named yet without a link', async () => {
    await show([{ name: 'shot.png', mediaType: 'image/png', size: 10 }], '', { canEdit: false })

    expect(container.textContent).toContain('shot.png')
    expect(container.querySelector('img')).toBeNull()
  })
})

describe('editing a message with files', () => {
  it('sends the files that stay', async () => {
    await show([PICTURE, TABLE], 'Look')
    await startEdit()
    await press(labels.removeFile('shot.png'))
    expect(container.querySelector('img')).toBeNull()

    await press(labels.send)
    expect(onEditSend).toHaveBeenCalledWith('u1', 0, 'Look', ['AgentFile:2'])
  })

  it('names the file in the label of every cross', async () => {
    await show([PICTURE, TABLE], 'Look')
    expect(buttons().some((item) => item.getAttribute('aria-label') === labels.removeFile('data.csv'))).toBe(false)

    await startEdit()
    button(labels.removeFile('shot.png'))
    button(labels.removeFile('data.csv'))
  })

  it('sends a message without text as long as a file stays', async () => {
    await show([PICTURE, TABLE])
    await startEdit()
    await press(labels.removeFile('data.csv'))
    expect(button(labels.send).disabled).toBe(false)

    await press(labels.removeFile('shot.png'))
    expect(button(labels.send).disabled).toBe(true)
    await press(labels.send)
    expect(onEditSend).not.toHaveBeenCalled()
  })

  it('brings the files back when the edit is cancelled', async () => {
    await show([TABLE], 'Look')
    await startEdit()
    await press(labels.removeFile('data.csv'))
    await press(labels.cancel)
    expect(container.textContent).toContain('data.csv')

    await startEdit()
    button(labels.removeFile('data.csv'))
  })

  it('says nothing about files for a message without any', async () => {
    await show(undefined, 'Look')
    await startEdit()
    await press(labels.send)
    expect(onEditSend).toHaveBeenCalledWith('u1', 0, 'Look', undefined)
  })
})
