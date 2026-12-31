import { ICON_CLOSE, React, usePart, VisibleText, visibleString } from 'tl-react-bridge'
import type { bundle } from './i18n'
import type { NoticeTone } from './types'

type Labels = ReturnType<typeof bundle>

/**
 * One line above the composer: a failure, or merely what just happened.
 *
 * Extracted so a host composition can reuse it without mounting the whole composer.
 */
export function ComposerNotice({
  text,
  detail,
  tone,
  labels,
  onDismiss,
}: {
  text: string
  detail?: string
  tone: NoticeTone
  labels: Labels
  onDismiss: () => void
}) {
  const Button = usePart('Button')
  if (!text) return null
  return (
    <div className={`composer-notice${tone === 'info' ? ' is-neutral' : ''}`} role="status">
      <span title={detail ? visibleString(`${labels.errorDetails}: ${detail}`) : undefined}>
        <VisibleText text={text} />
      </span>
      <Button label={labels.dismiss} image={ICON_CLOSE} display="icon-only" appearance="ghost" small onClick={onDismiss} />
    </div>
  )
}
