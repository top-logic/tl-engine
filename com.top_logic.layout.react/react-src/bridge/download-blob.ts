import { readErrorCode } from './connection';
import { followLink } from './own-link';

/**
 * Error code of the answer for a key the control has no data under. Must match
 * {@code ReactServlet#ERROR_CODE_NO_DATA}.
 */
const ERROR_CODE_NO_DATA = 'no-data';

/**
 * Why a download failed: the server answered that there is no such data (`not-found`), or the data
 * could not be fetched for another reason (`error`), so that a further attempt may succeed.
 */
export type DownloadFailure = 'not-found' | 'error';

/**
 * Saves data a control serves itself (its data endpoint) as a file of the user.
 *
 * Unlike the download of the SSE stream (download.ts), which lets the browser navigate to a prepared
 * file, the data is fetched into the page first: the address of a data endpoint carries the control
 * and window, and the response is no attachment.
 *
 * @param url The address of the data.
 * @param fileName The name the file is saved under.
 * @param onFailure Learns why the download failed; without it a failure is only logged.
 * @returns Whether the data was fetched and handed to the browser; `false` on an HTTP or network
 *          error, which is logged.
 */
export async function downloadBlob(
  url: string,
  fileName: string,
  onFailure?: (failure: DownloadFailure) => void,
): Promise<boolean> {
  let blob: Blob;
  try {
    const resp = await fetch(url);
    if (!resp.ok) {
      console.error('[TLReact] Download failed:', resp.status);
      const noData = resp.status === 404 && readErrorCode(await resp.text()) === ERROR_CODE_NO_DATA;
      onFailure?.(noData ? 'not-found' : 'error');
      return false;
    }
    blob = await resp.blob();
  } catch (e) {
    console.error('[TLReact] Download error:', e);
    onFailure?.('error');
    return false;
  }

  // A link carrying the download attribute makes the browser save the data under the file name; the
  // blob address is freed once the link was followed.
  const blobUrl = URL.createObjectURL(blob);
  followLink(blobUrl, { download: fileName });
  URL.revokeObjectURL(blobUrl);
  return true;
}
