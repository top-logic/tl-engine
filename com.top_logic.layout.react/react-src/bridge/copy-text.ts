/**
 * Copies the texts a command on the server computed to the clipboard of the user of this window.
 *
 * Listens for the CopyTextEvent of the SSE stream, writes the text at once and reports the outcome:
 * a browser permits writing to the clipboard only shortly after an action of the user, and a text it
 * refuses is offered by the server in a dialog, from which the user's own click copies it.
 */
import { writeToClipboard } from './clipboard';
import { BACKGROUND_COMMAND, enqueueCommand } from './command-channel';
import { getApiBase, getWindowName } from './page-context';

/** Data shape of the msgbuf-generated CopyTextEvent. */
export interface CopyTextEventData {
  /** The key naming the text in the report. */
  key: string;
  /** The text to copy. */
  text: string;
  /** Whether a success is reported, so that the server confirms it; absent counts as `true`. */
  confirm?: boolean;
}

/**
 * Command reporting whether the browser copied a text. Must match
 * {@code ReactServlet#CMD_COPY_TEXT_OUTCOME}.
 */
export const CMD_COPY_TEXT_OUTCOME = 'copyTextOutcome';

/**
 * Argument of {@link CMD_COPY_TEXT_OUTCOME} holding the key of the text. Must match
 * {@code ReactServlet#ARG_COPY_KEY}.
 */
export const ARG_COPY_KEY = 'key';

/**
 * Argument of {@link CMD_COPY_TEXT_OUTCOME} telling whether the text was copied. Must match
 * {@code ReactServlet#ARG_COPIED}.
 */
export const ARG_COPIED = 'copied';

/** Handles a CopyTextEvent from SSE: copies the text and reports the outcome. */
export async function handleCopyText(event: CopyTextEventData): Promise<void> {
  const copied = await writeToClipboard(event.text ?? '', focusedElement());
  if (!copied) {
    console.warn('[TLReact] The browser refused to copy a text to the clipboard.');
  } else if (event.confirm === false) {
    return;
  }
  void enqueueCommand(getApiBase() + 'react-api/command', {
    controlId: '',
    command: CMD_COPY_TEXT_OUTCOME,
    windowName: getWindowName(),
    arguments: { [ARG_COPY_KEY]: event.key, [ARG_COPIED]: copied },
  }, BACKGROUND_COMMAND);
}

/**
 * The element holding the focus, `null` if none does. Beside it, the element for the copy command
 * lies inside an open dialog, which would pull a focus outside of it back.
 */
function focusedElement(): Element | null {
  const focused = document.activeElement;
  return focused === document.body ? null : focused;
}
