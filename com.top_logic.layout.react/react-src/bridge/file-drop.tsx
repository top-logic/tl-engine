import React from 'react';
import { createPortal } from 'react-dom';
import { BACKGROUND_COMMAND } from './command-channel';
import { stateAttr } from './css';
import {
  DROP_ARG_REGION, DROP_ARG_TARGET_KEY, DROP_ARG_ZONE, DROP_MARKER_STATE, DROP_MODE_ONTO, putDropPoint,
} from './drag-drop';
import type { TLDropPoint, TLDropZone } from './drag-drop';
import { DropHint } from './drop-hint';
import type { DropVerdict, HintAnchor } from './drop-hint';
import {
  draggedFileTypes, dropsIntoFileInput, fileDragElement, isFileDrag, readDroppedFiles, runningFileDrag,
  subscribeFileDrag,
} from './file-drag';
import { useI18N } from './i18n';
import { usePart } from './parts';
import { usePopover } from './popover';
import { UPLOAD_REJECTED_FOLDER, useTLCommand, useTLState, useTLUpload, useUploadRejection } from './tl-react-bridge';

// Everything a drop target does about files dragged from outside the browser. The control tells only
// where the pointer is, and spreads the state words answered here over its elements.

/** State key of the operations offered for files (DropSupport.FILE_DROPS). */
const FILE_DROPS = 'fileDrops';

/** State key of the verdicts on the probes, by probe identifier (DropSupport.FILE_DROP_VERDICTS). */
const FILE_DROP_VERDICTS = 'fileDropVerdicts';

/** Command asking whether the dragged files would be accepted (DropSupport.CMD_FILE_DROP_PROBE). */
const CMD_FILE_DROP_PROBE = 'fileDropProbe';

/** Argument of a probe naming its drag (ProbeArguments.DRAG). */
const ARG_DRAG = 'drag';

/** Argument of a probe holding its identifier (ProbeArguments.PROBE). */
const ARG_PROBE = 'probe';

/** Argument of a probe listing the MIME types of the files (FileDropProbeArguments.TYPES). */
const ARG_TYPES = 'types';

/** Name of the part of an upload holding a file (UploadSupport.FILE_PART). */
const PART_FILE = 'file';

/** State word (drag.css) of a target that may take what is dragged, wherever the pointer is. */
const STATE_DROP_POSSIBLE = 'drop-possible';

/** State word (drag.css) of the hovered place refusing what is dragged. */
const STATE_DROP_REFUSED = 'drop-refused';

const I18N_KEYS = {
  'js.uploading': 'Uploading\u2026',
};

/** An operation offered for files, an entry of {@link FILE_DROPS}. */
interface FileDropOffer {
  /** The wire name of the drop mode (DropSupport.FILE_DROP_MODE). */
  mode: string;
}

/** Where in its target files are dropped. */
export interface FileDropPlace {
  /** Client-side key of the item under the pointer, `null` beside the items. */
  key: string | null;
  /** The zone of that item, `none` beside the items. */
  zone: TLDropZone;
  /** Client-side key of the part of the control's surface under the pointer, for a drop beside the items. */
  region?: string;
  /** The point of the drop, for a control displaying its items on a surface. */
  point?: TLDropPoint;
  /**
   * What tells this place from others of the same key and zone, for a control where the answer of the
   * server depends on more than these two: the server is asked once for each value. A control
   * reporting a {@link point} names the square of a grid it lies in ({@link dropSquareOf}), so that
   * not every move of the pointer asks.
   */
  part?: string;
}

/**
 * The hit test of a control: the place the event points at, with an item split into zones as the
 * given drop modes need, `null` where the control takes no files and leaves them to the enclosing
 * targets.
 */
export type FileDropPlaceAt = (event: React.DragEvent, modes: readonly string[]) => FileDropPlace | null;

/** The {@link FileDropPlaceAt} of a control that takes files as a whole only: anywhere on it. */
export const WHOLE_CONTROL: FileDropPlaceAt = () => ({ key: null, zone: 'none' });

/** What {@link useFileDrop} gives a control to connect. */
export interface FileDrop {
  /** Handlers of the root element of the control. They leave every drag alone that carries no files. */
  onDragOver(event: React.DragEvent): void;
  onDragLeave(event: React.DragEvent): void;
  onDrop(event: React.DragEvent): void;
  /** The `data-tl-state` words of the root element. */
  rootState: string | undefined;
  /** The `data-tl-state` word of the item of the given key. */
  itemState(key: string): string | undefined;
  /** Whether dropped files are being uploaded, the `aria-busy` of the root element. */
  busy: boolean;
  /**
   * The place under the pointer, `null` while no files hover the control. Stable for one place: its
   * {@link FileDropPlace.point} is the one the place was entered at.
   */
  place: FileDropPlace | null;
  /** The refusal hint and the display of a running upload, to be rendered anywhere in the control. */
  overlay: React.ReactNode;
}

/** The place files hover, and the probe asking about it. */
interface Hover {
  drag: string;
  probe: string;
  place: FileDropPlace;
}

/** Shows at the given target that dropped files are being uploaded. */
const UploadStatus: React.FC<{ target: Element }> = ({ target }) => {
  const text = useI18N(I18N_KEYS)['js.uploading'];
  const Spinner = usePart('Spinner');
  const { setFloating, style } = usePopover({ open: true, anchor: target, placement: 'bottom' });
  return createPortal(
    <div ref={setFloating} className="tl-popover tl-type-body" role="status" style={style}>
      <div className="tl-status"><Spinner size="small" />{text}</div>
    </div>,
    document.body);
};

/**
 * Makes the surrounding control a target of files dragged from outside the browser, as far as its
 * state offers operations for them ({@link FILE_DROPS}).
 *
 * <p>While files hover the control, the server is asked once for each place of a drag whether it
 * accepts them there, and again when it announces its operations anew; until it answers, they count
 * as accepted. A place that accepts the files or
 * refuses them with a reason has the final say: the event's default is prevented, which tells the
 * enclosing targets to leave it alone. Likewise, this control leaves alone an event an element within
 * it has handled. An event is left to the enclosing targets where no operation applies: the server
 * says so, or only drops onto an item are offered and the pointer is beside the items.</p>
 *
 * <p>Dropped files are uploaded to the control together with the place. Uploads run one after the
 * other, so files dropped during an upload follow it. A folder is not uploaded but reported to the
 * user.</p>
 */
export function useFileDrop(placeAt: FileDropPlaceAt): FileDrop {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const upload = useTLUpload();
  const rejectUpload = useUploadRejection();
  const offers = state[FILE_DROPS] as FileDropOffer[] | undefined;
  const modes = (offers ?? []).map((offer) => offer.mode);
  // A control taking no files is not rendered for a drag of them.
  const drag = React.useSyncExternalStore(subscribeFileDrag, () => (modes.length > 0 ? runningFileDrag() : null));
  const verdicts = (state[FILE_DROP_VERDICTS] as Record<string, DropVerdict> | undefined) ?? {};

  // In a ref as well: the drop reads the place hovered last, whatever has been rendered since.
  const hoverRef = React.useRef<Hover | null>(null);
  const [hoverState, setHoverState] = React.useState<Hover | null>(null);
  const setHover = (hover: Hover | null) => {
    if (hoverRef.current?.probe !== hover?.probe) {
      hoverRef.current = hover;
      setHoverState(hover);
    }
  };
  const hover = hoverState !== null && hoverState.drag === drag ? hoverState : null;

  /** The probes sent for the drag they belong to. */
  const probesRef = React.useRef<{ drag: string; offers: typeof offers; sent: Set<string> } | null>(null);

  const verdict = hover ? verdicts[hover.probe] : undefined;
  const refused = verdict !== undefined && !verdict.accepted && !verdict.notOffered;

  // Until the verdict on a newly hovered place arrives, the marker of the place before stays, so
  // that it does not flicker.
  const lastAcceptedRef = React.useRef<DropVerdict | null>(null);
  if (hover === null || (verdict !== undefined && !verdict.accepted)) {
    lastAcceptedRef.current = null;
  } else if (verdict !== undefined) {
    lastAcceptedRef.current = verdict;
  }
  const marker = lastAcceptedRef.current?.marker;
  const markerKey = lastAcceptedRef.current?.markerKey;

  const hintAnchorRef = React.useRef<HintAnchor>({ x: 0, y: 0, height: 0 });
  const hintMoveRef = React.useRef<((at: HintAnchor) => void) | null>(null);

  // The uploads not finished yet, and the element they were dropped on.
  const [pendingUploads, setPendingUploads] = React.useState(0);
  const uploadTargetRef = React.useRef<Element | null>(null);
  const uploadsRef = React.useRef<Promise<unknown>>(Promise.resolve());

  /** The place the given event of the given drag points at, `null` if the event is none of this control's. */
  const hoverAt = (event: React.DragEvent, dragId: string): Hover | null => {
    const native = event.nativeEvent;
    if (modes.length === 0 || !isFileDrag(event.dataTransfer) || native.defaultPrevented || dropsIntoFileInput(native)
        // An event of something portaled out of the control reaches it through the React tree only.
        || !event.currentTarget.contains(event.target as Node)) {
      return null;
    }
    const place = placeAt(event, modes);
    if (place === null || (place.zone === 'none' && modes.every((mode) => mode === DROP_MODE_ONTO))) {
      return null;
    }
    const probe = [dragId, place.key ?? '', place.zone, place.region ?? '', place.part ?? ''].join('|');
    return { drag: dragId, probe, place };
  };

  const onDragOver = (event: React.DragEvent) => {
    const dragId = runningFileDrag();
    const next = dragId === null ? null : hoverAt(event, dragId);
    setHover(next);
    if (next === null) {
      return;
    }
    let probes = probesRef.current;
    // Announcing its offers again, the server says that its answers may have changed.
    if (probes === null || probes.drag !== next.drag || probes.offers !== offers) {
      probes = { drag: next.drag, offers, sent: new Set() };
      probesRef.current = probes;
    }
    if (!probes.sent.has(next.probe)) {
      probes.sent.add(next.probe);
      void sendCommand(CMD_FILE_DROP_PROBE, {
        ...placeArguments(next.place),
        [ARG_DRAG]: next.drag,
        [ARG_PROBE]: next.probe,
        [ARG_TYPES]: draggedFileTypes(event.dataTransfer),
      }, BACKGROUND_COMMAND);
    }
    const answer = verdicts[next.probe];
    if (answer?.notOffered) {
      return;
    }
    hintAnchorRef.current = { x: event.clientX, y: event.clientY, height: 0 };
    hintMoveRef.current?.(hintAnchorRef.current);
    // Also for a refusal: a browser opens files dropped where the default is not prevented.
    event.preventDefault();
    event.dataTransfer.dropEffect = answer === undefined || answer.accepted ? 'copy' : 'none';
  };

  const onDragLeave = (event: React.DragEvent) => {
    // Moving among the descendants of the control leaves each of them. A browser that does not tell
    // where the drag goes has entered that element already.
    const to = event.relatedTarget ?? fileDragElement();
    if (!(to instanceof Node && event.currentTarget.contains(to))) {
      setHover(null);
    }
  };

  const onDrop = (event: React.DragEvent) => {
    // The files are taken only where the user was shown that they are: some element may handle the
    // drag over it and yet leave the drop alone.
    const hovered = hoverRef.current;
    setHover(null);
    const dropped = hovered === null ? null : hoverAt(event, hovered.drag);
    if (dropped === null) {
      return;
    }
    const answer = verdicts[dropped.probe];
    if (answer?.notOffered) {
      return;
    }
    event.preventDefault();
    if (answer !== undefined && !answer.accepted) {
      return;
    }
    const { files, folders } = readDroppedFiles(event.dataTransfer);
    if (folders.length > 0) {
      void rejectUpload(UPLOAD_REJECTED_FOLDER, folders);
    }
    if (files.length === 0) {
      return;
    }
    const formData = new FormData();
    for (const [name, value] of Object.entries(placeArguments(dropped.place))) {
      formData.append(name, String(value));
    }
    for (const file of files) {
      formData.append(PART_FILE, file, file.name);
    }
    uploadTargetRef.current = event.currentTarget;
    setPendingUploads((count) => count + 1);
    uploadsRef.current = uploadsRef.current
      .then(() => upload(formData))
      .finally(() => setPendingUploads((count) => count - 1));
  };

  const busy = pendingUploads > 0;
  return {
    onDragOver,
    onDragLeave,
    onDrop,
    rootState: stateAttr(
      drag !== null && STATE_DROP_POSSIBLE,
      refused && hover?.place.key == null && STATE_DROP_REFUSED,
      marker === 'control' && DROP_MARKER_STATE.control),
    itemState: (key) => {
      if (refused) {
        return hover?.place.key === key ? STATE_DROP_REFUSED : undefined;
      }
      return marker && marker !== 'control' && markerKey === key ? DROP_MARKER_STATE[marker] : undefined;
    },
    busy,
    place: hover?.place ?? null,
    overlay: (
      <>
        {refused && verdict.reason && (
          <DropHint reason={verdict.reason} start={hintAnchorRef.current} moveRef={hintMoveRef} />
        )}
        {busy && uploadTargetRef.current && <UploadStatus target={uploadTargetRef.current} />}
      </>
    ),
  };
}

/** The arguments naming a place (DropPlaceArguments); beside the items, no key is named. */
function placeArguments(place: FileDropPlace): Record<string, unknown> {
  const args: Record<string, unknown> = { [DROP_ARG_ZONE]: place.zone };
  if (place.key !== null) {
    args[DROP_ARG_TARGET_KEY] = place.key;
  } else if (place.region !== undefined) {
    args[DROP_ARG_REGION] = place.region;
  }
  return putDropPoint(args, place.point);
}
