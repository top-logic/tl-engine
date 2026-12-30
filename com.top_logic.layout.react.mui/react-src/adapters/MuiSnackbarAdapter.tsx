import {
  React, useTLState, useTLCommand, useI18N, rootClassName, registerTransientOverlay, useDisplayTime, useScrollsVertically,
} from 'tl-react-bridge';
import type { TLCellProps, SnackbarStateJson } from 'tl-react-bridge';
import Snackbar from '@mui/material/Snackbar';
import type { SnackbarCloseReason } from '@mui/material/Snackbar';
import Alert from '@mui/material/Alert';
import type { SxProps, Theme } from '@mui/material/styles';

const { useCallback, useEffect, useRef, useState } = React;

/** Command dismissing the message shown. */
const CMD_DISMISS = 'dismiss';

/** Argument of {@link CMD_DISMISS}: the generation of the message dismissed. */
const ARG_GENERATION = 'generation';

/** The display time of a message whose state names none, in milliseconds. */
const DEFAULT_DURATION_MS = 5000;

/** The reason MUI gives for a timed-out message. */
const REASON_TIMEOUT: SnackbarCloseReason = 'timeout';

/**
 * The largest width of the message, the one of TLSnackbar: its margin is at least the larger of the two safe areas at
 * the sides (the page has `viewport-fit=cover`).
 */
const MAX_WIDTH = 'min(40rem, calc(100vw - 32px - 2 * max(env(safe-area-inset-left), env(safe-area-inset-right))))';

/**
 * The message: as wide as its text, at most MAX_WIDTH.
 *
 * At most as high as the window, with the distance of SNACKBAR_SX at the top as well: a longer text scrolls between the
 * icon and the close button, below its title, which covers it with the surface of the alert.
 */
const ALERT_SX: SxProps<Theme> = {
  width: '100%',
  maxWidth: MAX_WIDTH,
  boxSizing: 'border-box',
  maxHeight: {
    xs: 'calc(100dvh - 16px - env(safe-area-inset-top) - env(safe-area-inset-bottom))',
    sm: 'calc(100dvh - 48px - env(safe-area-inset-top) - env(safe-area-inset-bottom))',
  },
  // The space above and below the text stands outside the scrolling area: within it, the text would show above the title.
  '& .MuiAlert-message': {
    paddingBlock: 0, marginBlock: '8px', overflowY: 'auto', overscrollBehavior: 'contain', background: 'inherit',
  },
  '& .MuiAlert-message > span': { background: 'inherit' },
  '& .tl-alert__title': { position: 'sticky', top: 0, background: 'inherit' },
  // MUI emphasizes the text of a filled alert: this is for the title, not for the reasons listed below it.
  '& .MuiAlert-message ul': { fontWeight: 'fontWeightRegular' },
};

/**
 * The distances of the message from the edges that MUI gives a snackbar at the bottom centre (8px, from the
 * breakpoint sm 24px at the bottom and centred), counted from the safe areas of the screen, as snackbar.css of the
 * design system does: above the home indicator and beside the notch. Without safe areas env() is 0 and nothing
 * changes.
 *
 * Its width from the breakpoint sm is the one of the text: placed at 50%, it would get only half of the window.
 */
const SNACKBAR_SX: SxProps<Theme> = {
  bottom: { xs: 'calc(8px + env(safe-area-inset-bottom))', sm: 'calc(24px + env(safe-area-inset-bottom))' },
  left: { xs: 'calc(8px + env(safe-area-inset-left))', sm: '50%' },
  right: { xs: 'calc(8px + env(safe-area-inset-right))', sm: 'auto' },
  width: { sm: 'max-content' },
  maxWidth: { sm: MAX_WIDTH },
};

const I18N_KEYS = {
  'js.snackbar.dismiss': 'Dismiss',
  'js.snackbar.message': 'Message',
};

/**
 * Renders the state of a TopLogic snackbar (module name `TLSnackbar`) with the MUI `Snackbar`
 * holding a filled `Alert`, at the bottom center of the page.
 *
 * <p>Mapping from the control state to the MUI props:</p>
 * <ul>
 * <li>visible → `open`; the message slides out when it is no longer visible;</li>
 * <li>content (HTML) → the text of the `Alert`, else message (plain text);</li>
 * <li>variant → `severity` of the `Alert` (`info`, `success`, `warning`, `error`), and its role: an
 *     `error` is announced at once (`alert`), all others politely (`status`). The `Snackbar` around
 *     it has no live role (MUI gives it `presentation`), so a message is announced once;</li>
 * <li>duration → `autoHideDuration`; zero keeps the message until it is dismissed. Pointing at the
 *     message with a mouse and the keyboard focus within it hold it, as with TLSnackbar (useDisplayTime);</li>
 * <li>the timeout, and the close button of the `Alert` → the command `dismiss` with the argument
 *     `generation` naming the message dismissed;</li>
 * <li>generation → the key of the MuiMessage: the server shows the next message of a series under
 *     a generation of its own, which enters as a message of its own. Several messages are not
 *     stacked: the server queues them and shows one after the other;</li>
 * <li>hidden → nothing is rendered; the configured CSS class → className of the `Snackbar`.</li>
 * </ul>
 *
 * <p>While shown, the `Snackbar` is a transient overlay (registerTransientOverlay): floating
 * actions it would cover move aside. The element is the one of the message shown, which is a new
 * one for each generation.</p>
 *
 * <p>While its text scrolls, the text is a tab stop with a name.</p>
 *
 * <p>The close button of the `Alert` dismisses the message at once, as the close button of
 * TLSnackbar does. A click beside the message and Escape leave it standing, as with TLSnackbar.</p>
 */
const MuiSnackbarAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<SnackbarStateJson>>();
  if (state.hidden === true) {
    return null;
  }
  const generation = state.generation ?? 0;
  return <MuiMessage key={generation} controlId={controlId} state={state} generation={generation} />;
};

/** One message of the snackbar, see {@link MuiSnackbarAdapter}. */
const MuiMessage: React.FC<{
  controlId: string;
  state: Partial<SnackbarStateJson>;
  generation: number;
}> = ({ controlId, state, generation }) => {
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);

  const { remaining, holdProps } = useDisplayTime(state.duration ?? DEFAULT_DURATION_MS);

  const messageRef = useRef<HTMLDivElement>(null);
  const scrolls = useScrollsVertically(messageRef);

  const dismiss = useCallback(() => {
    sendCommand(CMD_DISMISS, { [ARG_GENERATION]: generation });
  }, [sendCommand, generation]);

  // The element of the Snackbar: MUI renders it only while the message is open.
  const [element, setElement] = useState<HTMLDivElement | null>(null);
  const shown = state.visible === true;
  useEffect(() => {
    if (!shown || element == null) {
      return;
    }
    return registerTransientOverlay(element);
  }, [shown, element]);

  const handleClose = useCallback((_event: unknown, reason: SnackbarCloseReason) => {
    if (reason === REASON_TIMEOUT) {
      dismiss();
    }
  }, [dismiss]);

  const content = state.content;
  return (
    <Snackbar
      ref={setElement}
      id={controlId}
      className={rootClassName(state)}
      open={state.visible === true}
      autoHideDuration={remaining}
      {...holdProps}
      onClose={handleClose}
      anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}
      sx={SNACKBAR_SX}
    >
      <Alert
        severity={state.variant ?? 'info'}
        variant="filled"
        onClose={dismiss}
        closeText={i18n['js.snackbar.dismiss']}
        role={state.variant === 'error' ? 'alert' : 'status'}
        slotProps={{
          message: {
            ref: messageRef,
            ...(scrolls ? { tabIndex: 0, role: 'group', 'aria-label': i18n['js.snackbar.message'] } : undefined),
          },
        }}
        sx={ALERT_SX}
      >
        {content
          ? <span dangerouslySetInnerHTML={{ __html: content }} />
          : state.message ?? ''}
      </Alert>
    </Snackbar>
  );
};

export default MuiSnackbarAdapter;
