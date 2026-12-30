import {
  ICON_CLOSE,
  ICON_PREVIOUS,
  React,
  rootClassName,
  TLChild,
  useBarFocus,
  useI18N,
  usePart,
  useTLCommand,
  useDisplayClass,
  useTLState,
  VisibleText,
  visibleString,
} from 'tl-react-bridge'
import type { TLCellProps } from 'tl-react-bridge'

/** State key of the history of the pane; the server's `PresentationPaneControl.STEPS`. */
export const STEPS = 'steps'

/** Command returning to the step below; the server's `PresentationPaneControl.BACK_COMMAND`. */
export const CMD_BACK = 'back'

/** Command emptying the pane; the server's `PresentationPaneControl.CLOSE_COMMAND`. */
export const CMD_CLOSE = 'close'

/** Command opening the pane in a browser window of its own; the server's `PresentationPaneControl.CMD_POP_OUT`. */
export const CMD_POP_OUT = 'popOut'

/** Command bringing the pane back from its window; the server's `PresentationPaneControl.CMD_DOCK`. */
export const CMD_DOCK = 'dock'

/** Icon of the button opening the pane in a window of its own, the one of a detachable panel. */
const POP_OUT_ICON = 'css:fa-solid fa-arrow-up-right-from-square'

/** Icon of the button bringing the pane back to the main window, the one of a detachable panel. */
const DOCK_ICON = 'css:fa-solid fa-arrow-right-to-bracket'

const I18N_KEYS = {
  'js.presentationPane.back': 'Back',
  'js.presentationPane.close': 'Close',
  'js.panel.popOut': 'Open in a window of its own',
  'js.panel.dock': 'Bring back to the main window',
}

/** How a step of the history shows its objects. */
export type PaneStepKind = 'table' | 'chart' | 'form' | 'document'

/** One step of the history, as the server serialized it. */
export interface PaneStep {
  /** Unique within the pane's life; what keeps a step's mounted control where it is. */
  id: number
  kind: PaneStepKind
  /** Already localised: the object's label, the agent's title, or the type and the count. */
  title: string
  /** The child control descriptor of the step. */
  control: unknown
  /** The step's commands for the header - the export of a table -, absent when it has none. */
  toolbar?: unknown
}

/** Reads the history of the pane, bottom first. The last step is the one shown. */
export function readPaneSteps(state: Record<string, unknown>): PaneStep[] {
  const raw = state[STEPS]
  if (!Array.isArray(raw)) return []
  const steps: PaneStep[] = []
  for (const entry of raw) {
    if (!entry || typeof entry !== 'object') continue
    const row = entry as Record<string, unknown>
    if (typeof row.id !== 'number' || row.control == null) continue
    // A tree table is laid out as a table.
    const kind = row.kind === 'chart' || row.kind === 'form' || row.kind === 'document' ? row.kind : 'table'
    steps.push({
      id: row.id,
      kind,
      title: typeof row.title === 'string' ? row.title : '',
      control: row.control,
      ...(row.toolbar != null ? { toolbar: row.toolbar } : {}),
    })
  }
  return steps
}

/**
 * `<presentation-pane input="…">`: what stands on a channel, for any type - an object as its form,
 * several as a table, what the agent presented as the table, chart or form it asked for.
 *
 * The server keeps a history of steps: a row clicked in a table opens that object's form on top.
 * Every step stays mounted and only the top one is shown, so "back" ({@link CMD_BACK}) shows the
 * step below exactly as it was left. The header offers the commands of the shown step - the export
 * of a table - beside the close button. The close button ({@link CMD_CLOSE}) empties the channel. An
 * empty history renders nothing.
 *
 * A detachable pane (`showPopOut`) offers to open in a browser window of its own ({@link CMD_POP_OUT}); the pane in
 * that window (`showDock`) offers to go back ({@link CMD_DOCK}), and its close button goes back as well.
 */
export function TLPresentationPane({ controlId }: TLCellProps) {
  const state = useTLState()
  const command = useTLCommand()
  const i18n = useI18N(I18N_KEYS)
  const Button = usePart('Button')
  const barFocus = useBarFocus(controlId)

  const steps = readPaneSteps(state)
  const top = steps.length > 0 ? steps[steps.length - 1] : null
  // A window of its own on a small screen would cover the application: the pane offers it only on a regular one.
  const compact = useDisplayClass() === 'compact'
  const showPopOut = state.showPopOut === true && !compact
  // In a window of its own, the header stays while the pane is empty: it holds the way back.
  const showDock = state.showDock === true
  const showHeader = top != null || showDock

  // The window opens as large as the pane is displayed.
  const popOut = () => {
    const rect = document.getElementById(controlId)?.getBoundingClientRect()
    void command(CMD_POP_OUT, rect ? { width: Math.round(rect.width), height: Math.round(rect.height) } : {})
  }

  return (
    <div id={controlId} className={rootClassName(state, 'tl-chat-presentation')} hidden={!showHeader}>
      {showHeader ? (
        <header ref={barFocus} className="tl-chat-presentation__bar">
          {steps.length > 1 ? (
            <Button
              label={i18n['js.presentationPane.back']}
              image={ICON_PREVIOUS}
              display="icon-only"
              appearance="ghost"
              onClick={() => void command(CMD_BACK)}
            />
          ) : null}
          <h2 className="tl-chat-presentation__title" title={visibleString(top?.title ?? '')}>
            <VisibleText text={top?.title ?? ''} />
          </h2>
          {top?.toolbar != null ? (
            <div key={top.id} className="tl-chat-presentation__tools">
              <TLChild control={top.toolbar} />
            </div>
          ) : null}
          {showPopOut && top != null ? (
            <Button
              label={i18n['js.panel.popOut']}
              image={POP_OUT_ICON}
              display="icon-only"
              appearance="ghost"
              onClick={popOut}
            />
          ) : null}
          {showDock ? (
            <Button
              label={i18n['js.panel.dock']}
              image={DOCK_ICON}
              display="icon-only"
              appearance="ghost"
              onClick={() => void command(CMD_DOCK)}
            />
          ) : null}
          <Button
            label={i18n['js.presentationPane.close']}
            image={ICON_CLOSE}
            display="icon-only"
            appearance="ghost"
            onClick={() => void command(CMD_CLOSE)}
          />
        </header>
      ) : null}
      <div className="tl-chat-presentation__body">
        {steps.map((step) => {
          const shown = step === top
          return (
            <div
              key={step.id}
              className={`pane-step is-${step.kind}${shown ? '' : ' is-stashed'}`}
              inert={!shown}
              aria-hidden={!shown}
            >
              <TLChild control={step.control} />
            </div>
          )
        })}
      </div>
    </div>
  )
}
