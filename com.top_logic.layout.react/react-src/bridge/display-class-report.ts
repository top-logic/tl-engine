/**
 * Reports the display class of the browser window to the server, whatever the page shows: the elements that choose
 * their presentation on the server (a list with its detail, a split panel) follow the width of the window with and
 * without an app shell.
 *
 * The first report goes out with the first control mounted, which also connects the page to the events of its window:
 * the server knows the window then, and the page receives what the report changes. Every page load reports anew, so a
 * window whose session was replaced is reported to the new one. After that, a report goes out whenever the window
 * crosses the breakpoint. A report that did not reach the server is made up for once the server answers again.
 */
import { BACKGROUND_COMMAND, enqueueCommand } from './command-channel';
import { isConnected, subscribeConnection } from './connection';
import { subscribeWindowDisplayClass, windowDisplayClass, type DisplayClass } from './display-class';
import { getApiBase, getWindowName, isContextKnown, onMountContext } from './page-context';

/**
 * Command reporting the display class of the window. Must match
 * {@code ReactServlet#CMD_REPORT_DISPLAY_CLASS}.
 */
export const CMD_REPORT_DISPLAY_CLASS = 'reportDisplayClass';

/**
 * Argument of {@link CMD_REPORT_DISPLAY_CLASS} holding the name of the display class. Must match
 * {@code ReactServlet#ARG_DISPLAY_CLASS}.
 */
export const ARG_DISPLAY_CLASS = 'displayClass';

/** The names of the display classes on the server. Must match the constants of the Java enum {@code DisplayClass}. */
const SERVER_NAMES: Readonly<Record<DisplayClass, string>> = { compact: 'COMPACT', regular: 'REGULAR' };

/** Whether the first report was sent. */
let _started = false;

/** The display class the server was told last, `null` while it was told none, or did not answer. */
let _reported: DisplayClass | null = null;

/** Starts reporting the display class of the window with the first control mounted. */
export function initDisplayClassReport(): void {
  onMountContext(start);
}

function start(): void {
  // Without the name of its window, a report is one of a window the server does not know.
  if (_started || !isContextKnown() || !getWindowName()) return;
  _started = true;
  subscribeWindowDisplayClass(report);
  subscribeConnection(() => {
    if (isConnected()) report();
  });
  report();
}

/** Reports the display class of the window, unless the server knows it. */
function report(): void {
  const displayClass = windowDisplayClass();
  if (displayClass === _reported) return;
  _reported = displayClass;
  void enqueueCommand(getApiBase() + 'react-api/command', {
    controlId: '',
    command: CMD_REPORT_DISPLAY_CLASS,
    windowName: getWindowName(),
    arguments: { [ARG_DISPLAY_CLASS]: SERVER_NAMES[displayClass] },
  }, BACKGROUND_COMMAND).then((answer) => {
    if (answer === undefined && _reported === displayClass) _reported = null;
  });
}
