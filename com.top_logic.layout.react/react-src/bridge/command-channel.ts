/**
 * The single client-side channel for control commands.
 *
 * <p>Every command POST to the server goes through one strict FIFO chain: a command is sent only
 * after the previous command's response has arrived. Two interactions can therefore never overtake
 * each other on the wire — a field value flushed right before a button click is guaranteed to be
 * applied server-side before the click command executes.</p>
 *
 * <p>The channel also tracks form fields that hold a debounced, not-yet-transmitted value (see
 * {@link registerPendingFlush}). Enqueueing an action command (any command except
 * {@link CMD_VALUE_CHANGED} and {@link CMD_VALUE_TYPED}) first flushes those pending values into the
 * chain, so the action always operates on the complete form state — e.g. submitting a login dialog
 * with Enter while the password field still holds its latest keystrokes in the debounce window.</p>
 *
 * <p>A page that is leaving (see {@link isPageLeaving}) sends no command any more: the server it
 * would reach may already hold the state the navigation brings, and an answer to such a command
 * says nothing about the page that comes next.</p>
 *
 * <p>Every command except a {@link CommandOptions.background background} one counts as one the user
 * waits for: while such commands take longer than the delay of the page, the page is locked (see
 * {@link busyCommandEnqueued}).</p>
 */

import { busyCommandAnswered, busyCommandEnqueued } from './busy';
import { ERROR_CODE_STALE_UI, readErrorCode, reloadWhenReachable, reportReachable, reportUnreachable } from './connection';
import { isPageLeaving, leavePage, reloadForStaleUi, unlessClosingWithOpener } from './page-leave';
import { focusFirstInvalidField } from './focus-invalid';
import { eventsDelivered, expectEvents } from './sse-client';
import { openFileChooser, serveFileRequest } from './file-request';
import { ARG_FILE_NAMES, ARG_REASON } from './upload-request';
import type { FileChooserJson } from '../state/control-state';

/** Command name for transmitting a form-field value to the server. */
export const CMD_VALUE_CHANGED = 'valueChanged';

/**
 * Command name for transmitting what the user has typed so far into a field that sends its value when
 * the edit is finished. Must match {@code ReactFormFieldControl#CMD_VALUE_TYPED}.
 */
export const CMD_VALUE_TYPED = 'valueTyped';

/** Whether the command transmits the value of a field, rather than being an action on the values. */
function isFieldValue(command: string): boolean {
  return command === CMD_VALUE_CHANGED || command === CMD_VALUE_TYPED;
}

/**
 * Command name for reporting a form-field value the user has finished entering. Must match
 * {@code ReactFormFieldControl#SUBMIT_COMMAND}.
 */
export const CMD_SUBMIT = 'submit';

/**
 * Command name for reporting an edit the user has finished in a typed field. Must match
 * {@code ReactFormFieldControl#COMMIT_COMMAND}.
 */
export const CMD_COMMIT = 'commit';

/**
 * Command name for reporting files the client refused to upload, with the reason. Must match
 * {@code ReactServlet#CMD_UPLOAD_REJECTED}.
 */
export const CMD_UPLOAD_REJECTED = 'uploadRejected';

/**
 * Machine-readable error code from the server: the control a command addresses is not displayed
 * any more, while the page itself is still valid (e.g. the control left the display before the
 * command arrived). Must match {@code ReactServlet#ERROR_CODE_CONTROL_GONE}.
 */
const ERROR_CODE_CONTROL_GONE = 'control-gone';

/**
 * Machine-readable error code of a command the server refused because of input the user has to
 * correct first: the focus goes to the first field showing an error in the control the answer
 * names in {@link FIELD_INVALID_INPUT_SCOPE}, or else in the control the command was sent to (see
 * {@link focusFirstInvalidField}). Must match {@code ReactCommandAnswer#ERROR_CODE_INVALID_INPUT}.
 */
const ERROR_CODE_INVALID_INPUT = 'invalid-input';

/**
 * Field of the answer to a command refused with {@link ERROR_CODE_INVALID_INPUT}: the ID of the
 * control whose fields hold the input to correct - e.g. the form a Save button in a toolbar
 * stores. Must match {@code ReactCommandAnswer#FIELD_INVALID_INPUT_SCOPE}.
 */
const FIELD_INVALID_INPUT_SCOPE = 'invalidInputScope';

/**
 * Header of a command's answer: the number of the last event the server wrote for the window.
 * Must match {@code ReactServlet#LAST_EVENT_HEADER}.
 */
const LAST_EVENT_HEADER = 'X-TL-Last-Event';

/**
 * Parsed JSON body a command is answered with.
 *
 * <p>Every answer carries {@code success}; a command that reports back beyond that adds its own
 * fields - the properties of the msgbuf message its handler returned on the server (see
 * {@code ReactCommandAnswer}) - which the caller reads by the name both sides agree on. A command
 * that failed is answered with {@code success: false} and, in {@code error}, the message the
 * window shows. The names {@code success}, {@code error}, {@code errorCode} and
 * {@link FIELD_INVALID_INPUT_SCOPE} belong to the answer itself and never name a reply field.</p>
 */
export type CommandResponse = Record<string, unknown>;

/**
 * Field of a command's payload telling the server that the command only tidies up (see
 * {@link CommandOptions.ignoreStaleUi}): the server answers it with success when its control is not
 * displayed any more, so that the browser logs no failed request. Set by {@link enqueueCommand}.
 * Must match {@code ReactServlet#FIELD_IGNORE_STALE_UI}.
 */
export const FIELD_IGNORE_STALE_UI = 'ignoreStaleUi';

/**
 * The arguments of a command, or a function building them when the command's turn in the FIFO chain
 * has come: all commands enqueued before it have been answered then, so the arguments can depend on
 * what these led to. The function may wait for the events of their answers (see
 * {@link answeredEventsDelivered}).
 */
export type CommandArguments =
  Record<string, unknown> | (() => Record<string, unknown> | Promise<Record<string, unknown>>);

/** JSON payload of a control command POST. */
export interface CommandPayload {
  controlId: string;
  command: string;
  windowName: string;
  arguments: Record<string, unknown>;
  /** See {@link FIELD_IGNORE_STALE_UI}. */
  [FIELD_IGNORE_STALE_UI]?: boolean;
}

/** A command whose arguments may still have to be built, see {@link CommandArguments}. */
type DeferrableCommand = Omit<CommandPayload, 'arguments'> & { arguments: CommandArguments };

/**
 * Tail of the strict FIFO command chain. Each enqueued command awaits its predecessor's
 * response before being sent; {@link post} never rejects, so the chain never breaks.
 */
let _chain: Promise<unknown> = Promise.resolve();

/**
 * Sends the pending value of a field through this channel.
 *
 * <p>For a {@link CommandOptions.background background} command, which is no gesture of the user, a
 * field that reports what is typed while the edit goes on sends such a {@link CMD_VALUE_TYPED report}
 * instead: it stays registered, since its edit is not finished.</p>
 */
export type PendingFlush = (background: boolean) => Promise<void>;

/** Flush callbacks of fields currently holding a debounced value that has not been sent yet. */
const _pendingFlushes = new Set<PendingFlush>();

/** The number of the last event the server wrote before any of the answers received so far. */
let _answeredEvent = 0;

/**
 * Waits until the events the server wrote for the commands answered so far have been dispatched. An
 * answer and the events of its command travel separately, so the state a command leads to may reach
 * the controls after its answer.
 */
export function answeredEventsDelivered(): Promise<void> {
  return eventsDelivered(_answeredEvent);
}

/**
 * Sends one command POST, reporting failures to the console without throwing.
 *
 * @returns the answer of a successful command, or {@code undefined} when the command failed, was
 *          answered with something other than a JSON object, or was not sent because the page is
 *          leaving.
 */
async function post(
  url: string,
  command: DeferrableCommand,
  options?: CommandOptions,
): Promise<CommandResponse | undefined> {
  if (isPageLeaving()) return undefined;
  let payload: CommandPayload;
  try {
    const args = command.arguments;
    payload = { ...command, arguments: typeof args === 'function' ? await args() : args };
  } catch (e) {
    console.error('[TLReact] Building the arguments of a command failed:', e);
    return undefined;
  }
  try {
    const resp = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
    const body = await resp.text();
    const lastEvent = resp.headers.get(LAST_EVENT_HEADER);
    if (lastEvent) {
      _answeredEvent = Math.max(_answeredEvent, Number(lastEvent));
      expectEvents(Number(lastEvent));
    }
    if (resp.ok) reportReachable();
    if (!resp.ok) {
      const errorCode = readErrorCode(body);
      if (errorCode === ERROR_CODE_STALE_UI) {
        if (options?.ignoreStaleUi) return undefined;
        // The server no longer knows this page - e.g. the session was replaced by a login or
        // logout in another tab, or the server was restarted while the page stayed open. Without
        // loading the page again, every further interaction would be rejected.
        reloadForStaleUi();
        return undefined;
      }
      // The page stays valid when only the addressed control is gone: no reload.
      if (errorCode === ERROR_CODE_CONTROL_GONE && options?.ignoreStaleUi) return undefined;
      console.error('[TLReact] Command failed:', resp.status, body);
      return undefined;
    }
    const answer = parseResponse(body);
    if (answer?.success === false && answer.errorCode === ERROR_CODE_INVALID_INPUT) {
      const scope = answer[FIELD_INVALID_INPUT_SCOPE];
      focusFirstInvalidField(typeof scope === 'string' ? scope : payload.controlId,
        lastEvent ? Number(lastEvent) : undefined);
    }
    return answer;
  } catch (e) {
    if (isPageLeaving()) return undefined;
    // No answer at all: the server or the network is down - or the page is being closed by its
    // opener, which aborts the request.
    unlessClosingWithOpener(() => {
      console.error('[TLReact] Command error:', e);
      reportUnreachable();
    });
    return undefined;
  }
}

/**
 * The answer of a command (or an upload) as a JSON object, or {@code undefined} if it is not one.
 */
export function parseResponse(body: string): CommandResponse | undefined {
  try {
    const parsed: unknown = JSON.parse(body);
    return typeof parsed === 'object' && parsed !== null ? (parsed as CommandResponse) : undefined;
  } catch {
    return undefined;
  }
}

/**
 * Options of a command sent through {@link enqueueCommand}.
 */
export interface CommandOptions {
  /**
   * Whether the pending debounced field values are sent before the command; absent: `true`. A
   * command that reads nothing of the form but its own arguments - a query for the suggestions to
   * the text typed, which carries that text - passes `false`, so that it does not send a value a
   * field holds back until it is left.
   */
  flushFields?: boolean;

  /**
   * Whether an answer saying that the UI the command was sent from is outdated is dropped silently;
   * absent: `false`. Such an answer says either that the server no longer knows this page
   * ({@link ERROR_CODE_STALE_UI}), which otherwise loads the page again, or that the addressed
   * control is no longer displayed ({@link ERROR_CODE_CONTROL_GONE}), which otherwise is logged as
   * a failed command. A command that only tidies up after something that is gone - the detach of a
   * component whose control the server has disposed already, for instance because the page or a
   * classic tab holding it was left - passes `true`: there is nothing left to tidy, and loading the
   * page again would throw away a page that is fine. The command then resolves with `undefined`.
   * The option also travels with the command (see {@link FIELD_IGNORE_STALE_UI}), so that the
   * server answers it with success when the addressed control is gone.
   */
  ignoreStaleUi?: boolean;

  /**
   * Whether the command runs in the background; absent: `false`. A command the user does not wait
   * for - a query whose answer the user keeps typing beside (the suggestions to the text typed), a
   * report of what the client did on its own (a scroll position, a size the user dragged, the
   * display class), a tidy-up nobody waits for - passes `true`. It travels the FIFO chain like any
   * other command, but it never locks the page (see {@link busyCommandEnqueued}); a command the user
   * waits for that is enqueued behind it counts from the moment it is enqueued.
   */
  background?: boolean;

  /**
   * The file chooser to open together with sending the command; absent: none. An element whose
   * command uploads files finds it in its state and passes it from the handler of the user's gesture.
   * The files picked are uploaded for the command, see {@link serveFileRequest}.
   */
  fileChooser?: Partial<FileChooserJson> | null;
}

/** The {@link CommandOptions} of a {@link CommandOptions.background background} command. */
export const BACKGROUND_COMMAND: Readonly<CommandOptions> = Object.freeze({ background: true });

/**
 * The {@link CommandOptions} of a report a control sends on its own about its own state - the part
 * of the rows a table shows, the sizes of the panes of a split panel, the size of a window. Such a
 * report means nothing once the control is no longer displayed: it runs in the
 * {@link CommandOptions.background background} and {@link CommandOptions.ignoreStaleUi ignores} a
 * control the server has disposed already.
 */
export const BACKGROUND_REPORT: Readonly<CommandOptions> = Object.freeze({ background: true, ignoreStaleUi: true });

/** The options of the command ending a file request, which reads nothing of the form. */
const TIDY_UP: Readonly<CommandOptions> = Object.freeze({ ...BACKGROUND_REPORT, flushFields: false });

/**
 * Enqueues a command into the strict FIFO chain.
 *
 * <p>For an action command (anything but {@link CMD_VALUE_CHANGED} and {@link CMD_VALUE_TYPED}), all
 * pending debounced field values are flushed first, unless {@link CommandOptions.flushFields} says
 * otherwise. The flushes enqueue their sends synchronously, so they precede the action in the chain
 * and are processed by the server before the action runs.</p>
 *
 * <p>A command whose answer asks for files gets them uploaded, see {@link serveFileRequest}; the
 * returned promise does not wait for that.</p>
 *
 * <p>Unless it is a {@link CommandOptions.background background} command, the command counts as one
 * the user waits for from now until its answer has arrived (see {@link busyCommandEnqueued}).</p>
 *
 * <p>A command sent with {@link CommandOptions.ignoreStaleUi} carries {@link FIELD_IGNORE_STALE_UI} in
 * its payload. So does every value of a field ({@link CMD_VALUE_CHANGED}, {@link CMD_VALUE_TYPED}): a
 * value for a field that left the display was abandoned with its field, which is no error. Unlike a
 * command sent with the option, such a command answered with {@link ERROR_CODE_STALE_UI} still loads
 * the page again.</p>
 *
 * @param payload the command; its arguments may be given as a function, see {@link CommandArguments}.
 * @returns a promise resolving with this command's answer once it has arrived, or with
 *          {@code undefined} when the command failed or the page started leaving before its turn
 *          came; it never rejects (transport failures are logged).
 */
export function enqueueCommand(
  url: string,
  payload: DeferrableCommand,
  options?: CommandOptions,
): Promise<CommandResponse | undefined> {
  const chooser = options?.fileChooser ? openFileChooser(options.fileChooser) : undefined;
  if (!isFieldValue(payload.command) && options?.flushFields !== false) {
    void flushPendingFieldValues(options?.background === true);
  }
  const sent = options?.ignoreStaleUi || isFieldValue(payload.command)
    ? { ...payload, [FIELD_IGNORE_STALE_UI]: true }
    : payload;
  const result = _chain.then(() => post(url, sent, options));
  _chain = result;
  if (options?.background !== true) {
    busyCommandEnqueued();
    // post() never rejects, so the answer always arrives here.
    void result.then(busyCommandAnswered);
  }
  const { windowName } = payload;
  void result.then(answer => serveFileRequest(answer, chooser, {
    windowName,
    cancel: (controlId, command, args) =>
      void enqueueCommand(url, { controlId, command, windowName, arguments: args }, TIDY_UP),
    reject: (controlId, reason, fileNames) => enqueueCommand(url, {
      controlId, command: CMD_UPLOAD_REJECTED, windowName,
      arguments: { [ARG_REASON]: reason, [ARG_FILE_NAMES]: fileNames },
    }),
  }));
  return result;
}

/**
 * Leaves the page (see {@link leavePage}) once every command sent so far has been answered.
 *
 * <p>A navigation the server asks for through its event stream may be the outcome of a command
 * whose answer is still on its way, and that answer may carry a cookie the next page needs - the
 * changed session ID of a login. Leaving the page before would cancel the answer and load the next
 * page without the cookie. Commands enqueued after this call are not waited for.</p>
 *
 * <p>Without an address, the page is loaded again only once the application answers (see
 * {@link reloadWhenReachable}): the server orders that reload also while it shuts down.</p>
 *
 * @param url the address to load, as for {@link leavePage}.
 */
export function leavePageWhenAnswered(url?: string): void {
  void _chain.then(() => {
    if (url) {
      leavePage(url);
    } else {
      reloadWhenReachable(() => leavePage());
    }
  });
}

/**
 * Registers a field's flush callback while the field holds a debounced, not-yet-sent value.
 *
 * <p>The callback must be identity-stable for the lifetime of the field and must deregister
 * itself (via {@link unregisterPendingFlush}) when it finishes the edit, so the same pending value is
 * never sent twice.</p>
 */
export function registerPendingFlush(flush: PendingFlush): void {
  _pendingFlushes.add(flush);
}

/** Removes a flush callback registered via {@link registerPendingFlush}. */
export function unregisterPendingFlush(flush: PendingFlush): void {
  _pendingFlushes.delete(flush);
}

/**
 * Sends every pending debounced field value now.
 *
 * <p>The sends are enqueued synchronously during this call; the returned promise resolves when
 * all of them have been answered by the server. Callers that only need ordering relative to a
 * command they enqueue afterwards need not await it — the FIFO chain already guarantees that.</p>
 *
 * @param background whether the values are sent for a background command, see {@link PendingFlush}.
 */
export function flushPendingFieldValues(background = false): Promise<void> {
  if (_pendingFlushes.size === 0) {
    return Promise.resolve();
  }
  const flushes = Array.from(_pendingFlushes);
  return Promise.all(flushes.map((flush) => flush(background))).then(() => undefined);
}
