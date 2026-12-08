import { React, useTLState, useTLCommand, useI18N, rootClassName, registerTransientOverlay } from 'tl-react-bridge';
import type { TLCellProps, SnackbarStateJson } from 'tl-react-bridge';
import Snackbar from '@mui/material/Snackbar';
import type { SnackbarCloseReason } from '@mui/material/Snackbar';
import Alert from '@mui/material/Alert';
import type { SxProps, Theme } from '@mui/material/styles';

const { useCallback, useEffect, useState } = React;

/** Command dismissing the message shown. */
const CMD_DISMISS = 'dismiss';

/** Argument of {@link CMD_DISMISS}: the generation of the message dismissed. */
const ARG_GENERATION = 'generation';

/** The display time of a message whose state names none, in milliseconds. */
const DEFAULT_DURATION_MS = 5000;

/** The time a hovered message stays once the pointer has left it, in milliseconds. */
const FADEOUT_AFTER_HOVER_MS = 250;

/** The reason MUI gives for a timed-out message. */
const REASON_TIMEOUT: SnackbarCloseReason = 'timeout';

/**
 * The message: as wide as its text, at most as wide as TLSnackbar's. MUI centers it on a wide screen; its margin is
 * at least the larger of the two safe areas at the sides (the page has `viewport-fit=cover`).
 */
const ALERT_SX: SxProps<Theme> = {
  width: '100%',
  maxWidth: 'min(40rem, calc(100vw - 32px - 2 * max(env(safe-area-inset-left), env(safe-area-inset-right))))',
};

/**
 * The distances of the message from the edges that MUI gives a snackbar at the bottom centre (8px, from the
 * breakpoint sm 24px at the bottom and centred), counted from the safe areas of the screen, as snackbar.css of the
 * design system does: above the home indicator and beside the notch. Without safe areas env() is 0 and nothing
 * changes.
 */
const SNACKBAR_SX: SxProps<Theme> = {
  bottom: { xs: 'calc(8px + env(safe-area-inset-bottom))', sm: 'calc(24px + env(safe-area-inset-bottom))' },
  left: { xs: 'calc(8px + env(safe-area-inset-left))', sm: '50%' },
  right: { xs: 'calc(8px + env(safe-area-inset-right))', sm: 'auto' },
};

const I18N_KEYS = {
  'js.snackbar.dismiss': 'Dismiss',
};

/**
 * Renders the state of a TopLogic snackbar (module name `TLSnackbar`) with the MUI `Snackbar`
 * holding a filled `Alert`, at the bottom center of the page.
 *
 * <p>Mapping from the control state to the MUI props:</p>
 * <ul>
 * <li>visible → `open`; the message slides out when it is no longer visible;</li>
 * <li>content (HTML) → the text of the `Alert`, else message (plain text);</li>
 * <li>variant → `severity` of the `Alert` (`info`, `success`, `warning`, `error`);</li>
 * <li>duration → `autoHideDuration`; zero keeps the message until it is dismissed. Hovering the
 *     message pauses the timer, and the message leaves shortly after the pointer has left it, as
 *     with TLSnackbar;</li>
 * <li>the timeout, and the close button of the `Alert` → the command `dismiss` with the argument
 *     `generation` naming the message dismissed;</li>
 * <li>generation → the key of the `Snackbar`: the server shows the next message of a series under
 *     a generation of its own, which enters as a message of its own. Several messages are not
 *     stacked: the server queues them and shows one after the other;</li>
 * <li>hidden → nothing is rendered; the configured CSS class → className of the `Snackbar`.</li>
 * </ul>
 *
 * <p>While shown, the `Snackbar` is a transient overlay (registerTransientOverlay): floating
 * actions it would cover move aside. The element is the one of the message shown, which is a new
 * one for each generation.</p>
 *
 * <p>The close button of the `Alert` dismisses the message at once, as the close button of
 * TLSnackbar does. A click beside the message and Escape leave it standing, as with TLSnackbar.</p>
 */
const MuiSnackbarAdapter: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<SnackbarStateJson>>();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);

  const generation = state.generation ?? 0;
  const duration = state.duration ?? DEFAULT_DURATION_MS;

  const dismiss = useCallback(() => {
    sendCommand(CMD_DISMISS, { [ARG_GENERATION]: generation });
  }, [sendCommand, generation]);

  // The element of the Snackbar: a new one for the message of each generation.
  const [element, setElement] = useState<HTMLDivElement | null>(null);
  const shown = state.hidden !== true && state.visible === true;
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

  if (state.hidden === true) {
    return null;
  }

  const content = state.content;
  return (
    <Snackbar
      key={generation}
      ref={setElement}
      id={controlId}
      className={rootClassName(state)}
      open={state.visible === true}
      autoHideDuration={duration === 0 ? null : duration}
      resumeHideDuration={FADEOUT_AFTER_HOVER_MS}
      onClose={handleClose}
      anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}
      sx={SNACKBAR_SX}
    >
      <Alert
        severity={state.variant ?? 'info'}
        variant="filled"
        onClose={dismiss}
        closeText={i18n['js.snackbar.dismiss']}
        role="status"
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
