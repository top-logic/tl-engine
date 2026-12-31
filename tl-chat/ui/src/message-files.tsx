import { downloadBlob, ICON_CLOSE, ICON_FILE, React, usePart, useTLDataUrl, VisibleText } from 'tl-react-bridge'
import { fileHref } from './api'
import { sizeLabel } from './attachments'
import type { bundle } from './i18n'
import { ImagePreview, type PreviewImage } from './image-preview'
import type { MessageFile } from './types'

const { useEffect, useRef, useState } = React

type Labels = ReturnType<typeof bundle>

/**
 * The types of the files shown as a picture. Must match `ImageContent#ACCEPTED_MEDIA_TYPES`: the
 * server delivers every other file as an attachment only.
 */
const PICTURE_TYPES = new Set(['image/png', 'image/jpeg', 'image/gif', 'image/webp'])

/** Whether the file is stored, and shown as a thumbnail that opens in full size. */
export function isPicture(file: MessageFile): boolean {
  return file.fileId !== undefined && PICTURE_TYPES.has(file.mediaType)
}

/**
 * The files of a message of the user: a picture as a thumbnail that opens in full size, any other
 * file with its name and size, pressed to save it.
 *
 * @param onDownloadFailed Reports that the file of the given name could not be fetched, though it may
 *        still exist: it keeps its link for a further attempt.
 * @param onRemove Takes a file off the message being edited; without it the files offer no cross.
 */
export function MessageFiles({
  files,
  labels,
  onDownloadFailed,
  onRemove,
}: {
  files: MessageFile[]
  labels: Labels
  onDownloadFailed?: (name: string) => void
  onRemove?: (file: MessageFile) => void
}) {
  if (files.length === 0) return null
  return (
    <div className="message-files">
      {files.map((file, index) => (
        <MessageFileView
          // Counted until the server has named the files.
          key={file.fileId ?? `sent-${index}`}
          file={file}
          labels={labels}
          onDownloadFailed={onDownloadFailed}
          onRemove={onRemove ? () => onRemove(file) : undefined}
        />
      ))}
    </div>
  )
}

function MessageFileView({
  file,
  labels,
  onDownloadFailed,
  onRemove,
}: {
  file: MessageFile
  labels: Labels
  onDownloadFailed?: (name: string) => void
  onRemove?: () => void
}) {
  const dataUrl = useTLDataUrl()
  const Chip = usePart('Chip')
  const Button = usePart('Button')
  /** Whether the browser cannot show the file as the picture it was declared to be. */
  const [noPicture, setNoPicture] = useState(false)
  /** Whether the server answered that the file is gone when it was asked for. */
  const [unreadable, setUnreadable] = useState(false)
  const [preview, setPreview] = useState<PreviewImage | null>(null)
  /** The thumbnail the open preview came from, which gets the focus back once the dialog is gone. */
  const previewTrigger = useRef<HTMLElement | null>(null)

  useEffect(() => {
    if (preview) {
      previewTrigger.current = preview.trigger
      return
    }
    previewTrigger.current?.focus()
    previewTrigger.current = null
  }, [preview])

  const name = file.name || labels.unnamedFile
  const missing = file.missing === true || unreadable
  const href = file.fileId && dataUrl && !missing ? fileHref(dataUrl, file.fileId) : null

  if (href && !noPicture && PICTURE_TYPES.has(file.mediaType)) {
    return (
      <span className="message-picture">
        <button
          type="button"
          className="message-picture-open"
          title={labels.imageEnlarge}
          onClick={(event) => setPreview({ src: href, alt: name, trigger: event.currentTarget })}
        >
          <img src={href} alt={name} onError={() => setNoPicture(true)} />
        </button>
        {onRemove ? (
          <span className="message-picture-remove">
            <Button
              label={labels.removeFile(name)}
              image={ICON_CLOSE}
              display="icon-only"
              appearance="ghost"
              small
              onClick={onRemove}
            />
          </span>
        ) : null}
        {preview ? <ImagePreview image={preview} labels={labels} onClose={() => setPreview(null)} /> : null}
      </span>
    )
  }

  return (
    <Chip
      label={<VisibleText text={name} />}
      detail={sizeLabel(file.size, labels.locale)}
      icon={ICON_FILE}
      tooltip={missing ? labels.fileUnavailable : href ? labels.downloadFile(name) : undefined}
      onClick={
        href
          ? () => {
              void downloadBlob(href, name, (failure) => {
                if (failure === 'not-found') setUnreadable(true)
                else onDownloadFailed?.(name)
              })
            }
          : undefined
      }
      onRemove={onRemove}
      removeLabel={onRemove ? labels.removeFile(name) : undefined}
    />
  )
}
