/**
 * The files a command asks the user for.
 *
 * <p>A command uploading files answers with a file request (see {@code FileRequest} on the server),
 * whichever element of the page has sent it. The command channel serves the request: the files the
 * user picks are uploaded to the ID of the request, which outlives the element - the menu entry - the
 * command was sent from.</p>
 *
 * <p>A browser opens a file chooser only as part of a gesture of the user. An element that knows from
 * its state that its command uploads files (`fileChooser`) passes that with the command
 * (`CommandOptions.fileChooser`), and the chooser opens at once. For any other command, the
 * chooser opens when the answer arrives, which the browser allows for some seconds after the gesture;
 * where it does not, the server tells the user.</p>
 */

import type { FileChooserJson } from '../state/control-state';
import type { CommandResponse } from './command-channel';
import { filesFormData, sendUpload } from './upload-request';

/**
 * Field of a command's answer describing the files it asks for. Must match
 * {@code ReactCommandAnswer#FIELD_FILE_REQUEST}.
 */
const FIELD_FILE_REQUEST = 'fileRequest';

/** Command ending a file request without files. Must match {@code FileRequest#CMD_CANCEL}. */
const CMD_CANCEL = 'cancel';

/**
 * Argument of {@link CMD_CANCEL}: whether the browser refused to open the chooser. Must match
 * {@code FileRequest#ARG_BLOCKED}.
 */
const ARG_BLOCKED = 'blocked';

/** The value of {@link FIELD_FILE_REQUEST}. */
interface FileRequest extends Partial<FileChooserJson> {
  /** The ID the files are uploaded to. Must match {@code ReactCommandAnswer#FIELD_FILE_REQUEST_ID}. */
  id: string;

  /** The maximum size of one file in bytes, 0 for no limit. */
  maxUploadSize?: number;
}

/** A file chooser that has been opened. */
export interface OpenFileChooser {
  /** The files picked, `null` if the user cancelled the choice or it was discarded. */
  files: Promise<File[] | null>;

  /** Drops the choice: files picked later are ignored. */
  discard: () => void;
}

/** What a file request needs to talk to the server. */
export interface FileRequestChannel {
  /** The name of the window the command was sent from. */
  windowName: string;

  /** Sends a command that only ends the request with the given ID. */
  cancel: (requestId: string, command: string, args: Record<string, unknown>) => void;

  /** Tells the server that files for the request with the given ID were refused. */
  reject: (requestId: string, reason: string, fileNames: string[]) => Promise<unknown>;
}

/** The chooser opened last, as long as its choice is open. */
let _open: OpenFileChooser | null = null;

/**
 * Opens the file chooser of the browser. To be called from the handler of a gesture of the user.
 *
 * <p>The file input belongs to the page, not to the element that opens it, which may be gone when the
 * user has picked the files. A window shows a single file chooser: opening one ends the choice of the
 * one before, for a browser that does not report a cancelled choice.</p>
 */
export function openFileChooser(chooser: Partial<FileChooserJson>): OpenFileChooser {
  _open?.discard();
  const input = document.createElement('input');
  input.type = 'file';
  input.hidden = true;
  if (chooser.accept) {
    input.accept = chooser.accept;
  }
  input.multiple = chooser.multiple === true;

  let settle: (files: File[] | null) => void = () => undefined;
  const picked = new Promise<File[] | null>(resolve => { settle = resolve; });
  const finish = (files: File[] | null) => {
    if (_open === opened) {
      _open = null;
    }
    input.remove();
    settle(files);
  };
  const opened: OpenFileChooser = { files: picked, discard: () => finish(null) };
  _open = opened;

  input.addEventListener('change', () => {
    const files = Array.from(input.files ?? []);
    finish(files.length > 0 ? files : null);
  });
  input.addEventListener('cancel', () => finish(null));
  document.body.appendChild(input);
  input.click();
  return opened;
}

/** The file request of the given answer, `undefined` for none. */
function fileRequestOf(answer: CommandResponse | undefined): FileRequest | undefined {
  const request = answer?.[FIELD_FILE_REQUEST];
  return typeof request === 'object' && request !== null ? request as FileRequest : undefined;
}

/**
 * Serves the file request in the answer of a command, if there is one.
 *
 * @param answer the answer of the command.
 * @param opened the chooser opened together with sending the command, if any. It is discarded when
 *        the command asks for no files, e.g. because it was refused.
 */
export async function serveFileRequest(
  answer: CommandResponse | undefined,
  opened: OpenFileChooser | undefined,
  channel: FileRequestChannel,
): Promise<void> {
  const request = fileRequestOf(answer);
  if (request === undefined) {
    opened?.discard();
    return;
  }
  if (opened === undefined && navigator.userActivation?.isActive === false) {
    channel.cancel(request.id, CMD_CANCEL, { [ARG_BLOCKED]: true });
    return;
  }
  const files = await (opened ?? openFileChooser(request)).files;
  if (files === null) {
    channel.cancel(request.id, CMD_CANCEL, {});
    return;
  }
  const uploaded = await sendUpload(filesFormData(files), {
    controlId: request.id,
    windowName: channel.windowName,
    limit: request.maxUploadSize ?? 0,
    reject: (reason, fileNames) => channel.reject(request.id, reason, fileNames),
  });
  if (uploaded === undefined) {
    // Not transmitted or not processed: nothing arrives for the request any more.
    channel.cancel(request.id, CMD_CANCEL, {});
  }
}
