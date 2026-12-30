import {
  React, useTLState, useTLCommand, useI18N, rootClassName, usePart, tokenMs, ICON_CLOSE, useTransientOverlay,
  useDisplayTime, useScrollsVertically,
} from 'tl-react-bridge';
import type { TLCellProps, SnackbarStateJson } from 'tl-react-bridge';

const { useCallback, useEffect, useRef, useState } = React;

const I18N_KEYS = {
  'js.snackbar.dismiss': 'Dismiss',
  'js.snackbar.message': 'Message',
};

/** The command dismissing the shown message, see SnackbarStateJson. */
const DISMISS_COMMAND = 'dismiss';

/** The argument of {@link DISMISS_COMMAND} naming the message dismissed. */
const GENERATION_ARG = 'generation';

/** The fade-out before the dismiss is sent: the package animates it over --tl-duration-base. */
const FADEOUT_TOKEN = '--tl-duration-base';

/** The fade-out without the design system. */
const FADEOUT_FALLBACK_MS = 150;

/** The display time of a message whose state names none, in milliseconds. */
const DEFAULT_DURATION_MS = 5000;

/**
 * Transient notification message at bottom of screen.
 *
 * State:
 * - message: string
 * - content: string (HTML)
 * - variant: "info" | "success" | "warning" | "error"
 * - duration: number  (ms, 0 = sticky)
 * - visible: boolean
 * - generation: number
 *
 * Each message (generation) is a SnackbarMessage of its own: its timer, its fade-out and what holds it belong to it
 * alone and go with it.
 */
const TLSnackbar: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<SnackbarStateJson>>();
  if (state.visible !== true) return null;
  const generation = state.generation ?? 0;
  return <SnackbarMessage key={generation} controlId={controlId} state={state} generation={generation} />;
};

/**
 * One message of the snackbar, from its appearance to its dismissal.
 *
 * Pointing at the message with a mouse and the keyboard focus within it hold it (useDisplayTime). A close button at
 * the end of the message dismisses it right away; the next queued message, if any, is shown afterwards.
 *
 * A message higher than the window scrolls below its title. While it does, the scrolling part is a tab stop with a
 * name, so that the keyboard reaches the rest of the text.
 *
 * While shown, the message is a transient overlay (useTransientOverlay): a floating action button it would cover moves
 * aside.
 */
const SnackbarMessage: React.FC<{
  controlId: string;
  state: Partial<SnackbarStateJson>;
  generation: number;
}> = ({ controlId, state, generation }) => {
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);

  const variant = state.variant ?? 'info';
  const { remaining, holdProps } = useDisplayTime(state.duration ?? DEFAULT_DURATION_MS);

  // The message stays faded out until the server takes it off the screen or shows the next one.
  const [exiting, setExiting] = useState(false);

  // A click on the close button during the fade-out does not dismiss the message twice.
  const dismissed = useRef(false);

  const handleDismiss = useCallback(() => {
    if (dismissed.current) return;
    dismissed.current = true;
    setExiting(true);
    setTimeout(() => sendCommand(DISMISS_COMMAND, { [GENERATION_ARG]: generation }),
      tokenMs(FADEOUT_TOKEN, FADEOUT_FALLBACK_MS));
  }, [sendCommand, generation]);

  useEffect(() => {
    if (remaining === null) return;
    const timer = setTimeout(handleDismiss, remaining);
    return () => clearTimeout(timer);
  }, [remaining, handleDismiss]);

  const Button = usePart('Button');

  const ref = useRef<HTMLDivElement>(null);
  useTransientOverlay(ref, true);

  const messageRef = useRef<HTMLDivElement>(null);
  const scrolls = useScrollsVertically(messageRef);
  const messageProps = {
    ref: messageRef,
    className: 'tl-alert__message',
    ...(scrolls ? { tabIndex: 0, role: 'group', 'aria-label': i18n['js.snackbar.message'] } : undefined),
  };

  return (
    <div id={controlId} ref={ref}
      className={rootClassName(state, 'tl-alert tl-snackbar tl-type-body')}
      data-tl-role={variant}
      data-tl-state={exiting ? 'exiting' : undefined}
      role={variant === 'error' ? 'alert' : 'status'}
      {...holdProps}>
      <div className="tl-alert__body">
        {state.content
          ? <div {...messageProps} dangerouslySetInnerHTML={{ __html: state.content }} />
          : <div {...messageProps}>{state.message ?? ''}</div>
        }
      </div>
      <span className="tl-alert__close">
        <Button
          label={i18n['js.snackbar.dismiss']}
          image={ICON_CLOSE}
          display="icon-only"
          appearance="ghost"
          small
          onClick={handleDismiss}
        />
      </span>
    </div>
  );
};

export default TLSnackbar;
