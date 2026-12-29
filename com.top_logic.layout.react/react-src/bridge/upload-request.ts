/**
 * The upload of files to a control or a file request of the server.
 */

import { getApiBase } from './page-context';
import { parseResponse } from './command-channel';
import type { CommandResponse } from './command-channel';

/** Name of the multipart part holding a file. Must match {@code UploadSupport#FILE_PART}. */
const FILE_PART = 'file';

/**
 * Reason of an upload the client refuses: a file exceeds the size limit. Must match
 * {@code UploadRejection#TOO_LARGE}.
 */
export const UPLOAD_REJECTED_TOO_LARGE = 'tooLarge';

/** Argument of `CMD_UPLOAD_REJECTED` holding the reason. Must match {@code ReactServlet#ARG_REASON}. */
export const ARG_REASON = 'reason';

/**
 * Argument of `CMD_UPLOAD_REJECTED` listing the names of what was refused. Must match
 * {@code ReactServlet#ARG_FILE_NAMES}.
 */
export const ARG_FILE_NAMES = 'fileNames';

/** Where files are uploaded to. */
export interface UploadTarget {
  /** The ID of the control, or of the file request, that receives the files. */
  controlId: string;

  /** The name of the window it belongs to. */
  windowName: string;

  /** The maximum size of one file in bytes, 0 for no limit. */
  limit: number;

  /** Tells the server that files were not uploaded for the given reason, which it shows to the user. */
  reject: (reason: string, fileNames: string[]) => Promise<unknown>;
}

/** The form data holding the given files in their order. */
export function filesFormData(files: Iterable<File>): FormData {
  const formData = new FormData();
  for (const file of files) {
    formData.append(FILE_PART, file, file.name);
  }
  return formData;
}

/** The first file in the given form data that is larger than the given limit, `null` for none. */
function oversizedFile(formData: FormData, limit: number): File | null {
  for (const value of formData.values()) {
    if (value instanceof File && value.size > limit) {
      return value;
    }
  }
  return null;
}

/**
 * Uploads the given form data. A selection holding a file larger than the limit of the target is
 * rejected instead of being transmitted.
 *
 * @returns the answer of the server; `undefined` when the upload could not be processed or was not
 *          transmitted. Never rejects.
 */
export async function sendUpload(formData: FormData, target: UploadTarget): Promise<CommandResponse | undefined> {
  if (target.limit > 0) {
    const oversized = oversizedFile(formData, target.limit);
    if (oversized !== null) {
      await target.reject(UPLOAD_REJECTED_TOO_LARGE, [oversized.name]);
      return undefined;
    }
  }

  formData.append('controlId', target.controlId);
  formData.append('windowName', target.windowName);
  try {
    const resp = await fetch(getApiBase() + 'react-api/upload', {
      method: 'POST',
      body: formData,
    });
    const body = await resp.text();
    if (!resp.ok) {
      console.error('[TLReact] Upload failed:', resp.status, body);
      return undefined;
    }
    return parseResponse(body);
  } catch (e) {
    console.error('[TLReact] Upload error:', e);
    return undefined;
  }
}
