/**
 * Files dragged from outside the browser over the window: whether such a drag is running, what it
 * carries, and what becomes of files nobody takes.
 *
 * <p>A drag from outside has neither a `dragstart` nor a `dragend` in the page. It is followed by the
 * events of the window ({@link installFileDrag}): it runs from the first event carrying files until
 * the files are dropped, or the drag leaves the window - which a cancel with Escape and the release
 * over a target refusing the files look like as well.</p>
 *
 * <p>A browser opens a file dropped on a page in place of the page. Files that no element takes are
 * therefore refused for the whole window. An element takes or refuses files by preventing the default
 * of the `dragover` and of the `drop`; the event is then left alone here, and by the drop targets
 * enclosing the element (see `useFileDrop`).</p>
 */

import { DRAG_PAYLOAD_TYPE } from './drag-drop';

/** The `dataTransfer` type of a drag carrying files. */
export const FILES_TRANSFER_TYPE = 'Files';

/** The kind of the `dataTransfer` items holding files. */
const ITEM_KIND_FILE = 'file';

/** Identifier of the file drag over the window, `null` while there is none. */
let _fileDrag: string | null = null;

/** Number of file drags seen in this document, a part of their identifier. */
let _fileDragCount = 0;

/** The element under the pointer of the running file drag. */
let _dragOver: EventTarget | null = null;

/**
 * Whether a drag started in this document is running. The browser adds a file to the drag of an image
 * or a link of the page, which is nothing brought from outside.
 */
let _ownDrag = false;

/** Whether {@link installFileDrag} has installed the listeners. */
let _installed = false;

/** Called when a file drag starts or ends. */
const _listeners = new Set<() => void>();

/**
 * Whether a drag carries files from outside the browser, as opposed to objects, text or an element of
 * this page. The transfer is missing in a drag event a script dispatches without one.
 */
export function isFileDrag(dataTransfer: DataTransfer | null | undefined): boolean {
  if (!dataTransfer || _ownDrag) {
    return false;
  }
  const types = Array.from(dataTransfer.types);
  return types.includes(FILES_TRANSFER_TYPE) && !types.includes(DRAG_PAYLOAD_TYPE);
}

/**
 * The identifier of the file drag running over the window, `null` if there is none. It is unique
 * also across a reload of the page.
 */
export function runningFileDrag(): string | null {
  return _fileDrag;
}

/** The element under the pointer of the running file drag, `null` if there is none. */
export function fileDragElement(): EventTarget | null {
  return _dragOver;
}

/**
 * Calls the listener whenever a file drag over the window starts or ends, until the returned function
 * is called.
 */
export function subscribeFileDrag(listener: () => void): () => void {
  _listeners.add(listener);
  return () => {
    _listeners.delete(listener);
  };
}

/**
 * The MIME type of each dragged file, the empty string for a file whose type the browser does not
 * know. Readable while the files are dragged; empty in a browser that tells nothing about them until
 * they are dropped.
 */
export function draggedFileTypes(dataTransfer: DataTransfer): string[] {
  return Array.from(dataTransfer.items ?? [])
    .filter((item) => item.kind === ITEM_KIND_FILE)
    .map((item) => item.type);
}

/** What was dropped: the files, and the names of the folders among them. */
export interface DroppedFiles {
  files: File[];
  folders: string[];
}

/**
 * The content of a `drop` of files. The browser lists a dropped folder as a file without content,
 * which only its file system entry tells apart. To be called within the handler of the event: the
 * entries are gone once it has returned.
 */
export function readDroppedFiles(dataTransfer: DataTransfer): DroppedFiles {
  const items = Array.from(dataTransfer.items ?? []).filter((item) => item.kind === ITEM_KIND_FILE);
  if (items.length === 0) {
    return { files: Array.from(dataTransfer.files), folders: [] };
  }
  const files: File[] = [];
  const folders: string[] = [];
  for (const item of items) {
    const entry = item.webkitGetAsEntry?.();
    if (entry?.isDirectory) {
      folders.push(entry.name);
      continue;
    }
    const file = item.getAsFile();
    if (file !== null) {
      files.push(file);
    }
  }
  return { files, folders };
}

/** Whether the browser itself puts files dropped at the given event into a file input. */
export function dropsIntoFileInput(event: Event): boolean {
  const target = event.composedPath()[0] ?? event.target;
  return target instanceof HTMLInputElement && target.type === 'file' && !target.disabled;
}

/**
 * Installs the listeners following file drags and refusing files nobody takes. Called once for each
 * window; further calls do nothing.
 */
export function installFileDrag(): void {
  if (_installed) {
    return;
  }
  _installed = true;
  window.addEventListener('dragstart', ownDragStarted, true);
  window.addEventListener('dragenter', fileDragMoved, true);
  window.addEventListener('dragover', fileDragMoved, true);
  window.addEventListener('dragleave', fileDragLeft, true);
  window.addEventListener('drop', endFileDrag, true);
  // In the bubble phase: every element of the page has had the event before.
  window.addEventListener('dragover', refuseUnclaimed);
  window.addEventListener('drop', refuseUnclaimed);
}

function notify(): void {
  for (const listener of Array.from(_listeners)) {
    listener();
  }
}

function fileDragMoved(event: DragEvent): void {
  if (!isFileDrag(event.dataTransfer)) {
    return;
  }
  _dragOver = event.target;
  if (_fileDrag === null) {
    _fileDragCount++;
    _fileDrag = 'files-' + Date.now().toString(36) + '-' + _fileDragCount;
    // The browser reports no pointer while a drag runs: a moving pointer tells that the drag has
    // ended without an event, e.g. because the element under it was removed.
    window.addEventListener('pointermove', endFileDrag, true);
    notify();
  }
}

/**
 * Ends the drag that leaves the window. Moving on to another element enters that one before the
 * former is left, so only leaving the window leaves the element entered last. The `relatedTarget`
 * alone does not tell: some browsers never set it.
 */
function fileDragLeft(event: DragEvent): void {
  if (event.relatedTarget === null && event.target === _dragOver) {
    endFileDrag();
  }
}

function endFileDrag(): void {
  if (_fileDrag === null) {
    return;
  }
  _fileDrag = null;
  _dragOver = null;
  window.removeEventListener('pointermove', endFileDrag, true);
  notify();
}

function ownDragStarted(event: DragEvent): void {
  _ownDrag = true;
  // The source may be removed before its drag ends, and a cancelled dragstart is followed by no
  // dragend: the pointer, silent during a drag, ends it as well.
  event.target?.addEventListener('dragend', ownDragEnded, { once: true });
  window.addEventListener('dragend', ownDragEnded, true);
  window.addEventListener('drop', ownDragDropped, true);
  window.addEventListener('pointermove', ownDragEnded, true);
  window.addEventListener('pointerdown', ownDragEnded, true);
}

/** Ends the drag once the handlers of its drop are through. */
function ownDragDropped(): void {
  window.setTimeout(ownDragEnded, 0);
}

function ownDragEnded(): void {
  _ownDrag = false;
  window.removeEventListener('dragend', ownDragEnded, true);
  window.removeEventListener('drop', ownDragDropped, true);
  window.removeEventListener('pointermove', ownDragEnded, true);
  window.removeEventListener('pointerdown', ownDragEnded, true);
}

/** Keeps the browser from opening files that no element of the page takes. */
function refuseUnclaimed(event: DragEvent): void {
  if (event.defaultPrevented || !isFileDrag(event.dataTransfer) || dropsIntoFileInput(event)) {
    return;
  }
  event.preventDefault();
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = 'none';
  }
}
