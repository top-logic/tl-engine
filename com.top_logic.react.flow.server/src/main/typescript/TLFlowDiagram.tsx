import {
    BACKGROUND_COMMAND, React, createPortal, rootClassName, stateAttr, subscribe, unsubscribe, useFill, useTLCommand,
    isContextMenuKey, useMenuTarget, REPORTS_CONTEXT_MENU,
    DROP_ARG_REGION, DROP_MODE_ONTO, DropHint, NO_DRAG_IMAGE, dragKindAccepted, dragModes, dropSquareOf, onDragEnd,
    putDropPoint, readDragPayload, runningDrag, useFileDrop,
} from 'tl-react-bridge';
import type { DropVerdict, FileDropPlace, HintAnchor, TLDropZone } from 'tl-react-bridge';

/**
 * CSS class of the element the diagram is drawn into (tl-react-flow.css): the SVG is positioned within it and never
 * gives it a size of its own.
 */
const DIAGRAM_CLASS = 'tl-flow-diagram';

/** CSS class of the frame drawn over the node a drag hovers (tl-react-flow.css). */
const DROP_MARKER_CLASS = 'tl-flow-diagram__drop-marker';

/** How long to keep waiting for the GWT module to register itself, and how often to look. */
const MOUNT_TIMEOUT_MS = 10000;

const MOUNT_RETRY_MS = 50;

/** The command applying a drop (`DropSupport.CMD_DROP`). */
const CMD_DROP = 'drop';

/** The command asking whether a drop where the drag hovers would be accepted (`DropSupport.CMD_DROP_PROBE`). */
const CMD_DROP_PROBE = 'dropProbe';

/**
 * The command telling the context menu around the diagram the element it is opened on
 * (`FlowControlCommon.CMD_CONTEXT_MENU`).
 */
const CMD_CONTEXT_MENU = 'contextMenu';

/**
 * Argument of {@link CMD_CONTEXT_MENU}: the ID of the element, missing for the empty area of the diagram
 * (`FlowControlCommon.ARG_NODE_ID`).
 */
const ARG_NODE_ID = 'nodeId';

/** Arguments of a drop and a drop probe (`DropArguments`, `DropProbeArguments`). */
const ARG_SOURCE = 'source';
const ARG_KEYS = 'keys';
const ARG_SELECTION = 'selection';
const ARG_TARGET_KEY = 'targetKey';
const ARG_ZONE = 'zone';
const ARG_DRAG = 'drag';
const ARG_PROBE = 'probe';

/** State keys announcing the drop target (`DropSupport`). */
const STATE_DROP_ACCEPTS_ANY = 'dropAcceptsAny';
const STATE_DROP_ACCEPTS = 'dropAccepts';
const STATE_DROP_MODES = 'dropModes';
const STATE_DROP_MODES_BY_KIND = 'dropModesByKind';
const STATE_DROP_VERDICTS = 'dropVerdicts';

/** The zone a drop onto a node is reported in: a node is taken as a whole. */
const ZONE_NODE: TLDropZone = 'middle';

/** The zone a drop on the diagram as a whole is reported in. */
const ZONE_NONE: TLDropZone = 'none';

/**
 * What the GWT control answers for a point of the screen (`FlowDiagramClientControl.nodeAt`): the ID of the node a
 * drop there is made onto, `null` for the diagram as a whole, the point in the coordinate system of that target in
 * diagram units, for the diagram as a whole the drop region with arguments under the pointer, and for a node its place
 * on the screen.
 */
interface NodeHit {
    node: string | null;
    region?: string;
    x: number;
    y: number;
    left?: number;
    top?: number;
    width?: number;
    height?: number;
}

/** A rectangle on the screen, in client coordinates. */
interface ScreenRect {
    left: number;
    top: number;
    width: number;
    height: number;
}

/** Where an accepted drag currently hovers. */
interface DropState {
    /** The node under the pointer, `null` for the diagram as a whole. */
    node: string | null;
    /** The probe the verdict for this place is answered under, `null` for a drag of another document. */
    probe: string | null;
    /** Where the node is drawn on the screen, clipped to the diagram; `null` for the diagram as a whole. */
    rect: ScreenRect | null;
}

interface TLFlowDiagramProps {
    controlId: string;
    state: Record<string, unknown>;
}

/**
 * The intersection of the two rectangles, `null` where they do not overlap.
 */
function clip(rect: ScreenRect, bounds: DOMRect): ScreenRect | null {
    const left = Math.max(rect.left, bounds.left);
    const top = Math.max(rect.top, bounds.top);
    const right = Math.min(rect.left + rect.width, bounds.right);
    const bottom = Math.min(rect.top + rect.height, bounds.bottom);
    return right > left && bottom > top ? { left, top, width: right - left, height: bottom - top } : null;
}

function sameRect(a: ScreenRect | null, b: ScreenRect | null): boolean {
    if (a === null || b === null) {
        return a === b;
    }
    return a.left === b.left && a.top === b.top && a.width === b.width && a.height === b.height;
}

/**
 * Where the node of the given hit is drawn on the screen, clipped to the given diagram; `null` for a hit on the diagram
 * as a whole.
 */
function nodeRect(hit: NodeHit, diagram: Element): ScreenRect | null {
    if (hit.node === null || !Number.isFinite(hit.left) || !Number.isFinite(hit.top) || !Number.isFinite(hit.width)
        || !Number.isFinite(hit.height)) {
        return null;
    }
    return clip({ left: hit.left!, top: hit.top!, width: hit.width!, height: hit.height! },
        diagram.getBoundingClientRect());
}

/**
 * Minimal React lifecycle wrapper for the GWT-rendered flow diagram.
 * All diagram logic runs in GWT-compiled Java. This component only
 * manages mount/unmount lifecycle, and drops on the diagram.
 *
 * The GWT control is mounted once per control. It receives the state updates of the control
 * itself, also the serialization replacing the displayed diagram: the patches the server sends
 * after that serialization belong to the new diagram, and only a control applying the updates in
 * the order they were sent gets each patch to the diagram it was made for. The updates arriving
 * while the GWT module is still loading are kept and handed to the control once it is mounted.
 *
 * The control sends its commands through the command channel of the page (useTLCommand), so that a
 * command of the diagram - e.g. the selection a click makes - reaches the server before a command
 * the user triggers afterwards.
 *
 * A right click or the context menu key tells the element to the context menu around the diagram
 * ({@link CMD_CONTEXT_MENU}), which opens its menu then. The GWT control finds the element (`selectableAt`) and marks
 * it while the menu is open (`setMenuTarget`); the selection stays.
 *
 * A drag of the view layer's drag and drop is dropped onto the diagram as onto a table or a data grid: the GWT control
 * tells the node under the pointer and the point in diagram units (`nodeAt`), this component asks the server whether
 * a drop there is accepted (`dropProbe`), shows a refusal with its reason, and sends the drop. Files dragged from
 * outside the browser are dropped at the same places ({@link useFileDrop}).
 */
function TLFlowDiagram({ controlId, state }: TLFlowDiagramProps) {
    // The diagram always spans the space its container offers: the client lays it out within that space, so its
    // height must come from the container, never from its drawing.
    const fillClass = useFill(true);
    const ref = React.useRef<HTMLDivElement>(null);
    const controlRef = React.useRef<any>(null);

    const sendCommand = useTLCommand();
    const sendRef = React.useRef(sendCommand);
    sendRef.current = sendCommand;

    const diagramJson = typeof state.diagram === 'string'
        ? state.diagram
        : JSON.stringify(state.diagram);

    const dropAcceptsAny = state[STATE_DROP_ACCEPTS_ANY] === true;
    const dropAccepts = (state[STATE_DROP_ACCEPTS] as string[] | undefined) ?? [];
    const dropModes = (state[STATE_DROP_MODES] as string[] | undefined) ?? [];
    const dropModesByKind = (state[STATE_DROP_MODES_BY_KIND] as Record<string, string[]> | undefined) ?? {};
    const dropVerdicts = (state[STATE_DROP_VERDICTS] as Record<string, DropVerdict> | undefined) ?? {};

    // -- Where an accepted drag currently hovers, or null while none does. --
    const [dropState, setDropState] = React.useState<DropState | null>(null);

    // -- Drop probes sent for the running drag: each place is asked once per drag. --
    const probesRef = React.useRef<{ drag: string; sent: Set<string> } | null>(null);

    const dropVerdict: DropVerdict | undefined = dropState?.probe ? dropVerdicts[dropState.probe] : undefined;
    const dropRefused = dropVerdict !== undefined && !dropVerdict.accepted;

    // A drag hovering the diagram may end without any event reaching it: a refused drop is not dispatched here, and
    // the source's dragend reaches the source's control only.
    const dragHovers = dropState !== null;
    React.useEffect(() => {
        if (!dragHovers) {
            return undefined;
        }
        return onDragEnd(() => setDropState(null));
    }, [dragHovers]);

    // -- Where the hint on a refused drop stands - at the pointer, beside the drag image - and the hint's way to
    //    follow it: dragover fires continuously, and only the hint re-renders for each move. --
    const hintAnchorRef = React.useRef<HintAnchor>({ x: 0, y: 0, height: 0 });
    const hintMoveRef = React.useRef<((at: HintAnchor) => void) | null>(null);

    // Subscribed in a layout effect, so that no update arriving after the render that mounts the
    // control is missed.
    React.useLayoutEffect(() => {
        const div = ref.current;
        if (!div) return;

        // The serialization the control is mounted with: the one of the render mounting it. Later
        // ones reach the control as state updates.
        const mountJson = diagramJson;

        let cancelled = false;
        let retry: number | undefined;
        let waited = 0;

        const pending: Record<string, unknown>[] = [];
        const buffer = (update: Record<string, unknown>) => {
            pending.push(update);
        };
        subscribe(controlId, buffer);

        const mount = () => {
            if (cancelled) return;

            const gwtApi = (window as any).GWT_FlowDiagram;
            if (!gwtApi) {
                // The GWT module registers itself asynchronously, and a freshly loaded page renders
                // this component before that has happened. Waiting for it is the whole point: giving
                // up here left the diagram blank for good, because this effect only re-runs when the
                // control changes.
                if (waited >= MOUNT_TIMEOUT_MS) {
                    unsubscribe(controlId, buffer);
                    console.error('[TLFlowDiagram] GWT_FlowDiagram not loaded');
                    return;
                }
                waited += MOUNT_RETRY_MS;
                retry = window.setTimeout(mount, MOUNT_RETRY_MS);
                return;
            }

            // Sends a command of the control, until it is unmounted.
            const send = (command: string, args: Record<string, unknown>, background: boolean) => {
                if (cancelled) return;
                void sendRef.current(command, args, background ? BACKGROUND_COMMAND : undefined);
            };

            // The control subscribes to the updates of its own while mounting.
            unsubscribe(controlId, buffer);
            const control = gwtApi.mount(div, controlId, send, mountJson);
            controlRef.current = control;
            for (const update of pending) {
                control.onServerState(update);
            }
        };
        mount();

        return () => {
            cancelled = true;
            unsubscribe(controlId, buffer);
            if (retry !== undefined) {
                window.clearTimeout(retry);
            }
            if (controlRef.current) {
                controlRef.current.destroy();
                controlRef.current = null;
            }
        };
    }, [controlId]);

    // A serialization can also reach the component without an update of the control's own, as
    // part of a parent's update rendering the control again. The control ignores the serialization
    // it already displays.
    React.useLayoutEffect(() => {
        if (controlRef.current) {
            controlRef.current.onServerState({ diagram: diagramJson });
        }
    }, [diagramJson]);

    /**
     * The target of a drop of the running drag at the pointer, `null` while the diagram is not mounted. A node is
     * looked for only where one of the given modes of a drop is made onto a node at all.
     */
    const nodeAt = (event: React.DragEvent, modes: readonly string[]): NodeHit | null => {
        const control = controlRef.current;
        return control ? control.nodeAt(event.clientX, event.clientY, modes.includes(DROP_MODE_ONTO)) as NodeHit : null;
    };

    /** The target of a drop of the dragged object, by the drop modes announced for its kind. */
    const hitAt = React.useCallback(
        (event: React.DragEvent) => nodeAt(event, dragModes(event.dataTransfer, dropModes, dropModesByKind)),
        [dropModes, dropModesByKind]);

    // -- Files dragged from outside the browser, by operations of their own. The frame over the node they hover follows
    //    the node, which moves when the diagram is scrolled or zoomed below the resting pointer. --
    const [fileRect, setFileRect] = React.useState<ScreenRect | null>(null);
    const fileDrop = useFileDrop((event, modes): FileDropPlace | null => {
        const hit = nodeAt(event, modes);
        if (hit === null) {
            return null;
        }
        const rect = nodeRect(hit, event.currentTarget);
        setFileRect((previous) => sameRect(previous, rect) ? previous : rect);
        const point = { x: hit.x, y: hit.y };
        return { key: hit.node, zone: hit.node !== null ? ZONE_NODE : ZONE_NONE, region: hit.region, point,
            part: dropSquareOf(point) };
    });

    /** The arguments of a drop of the given drag at the given place. */
    const dropArgs = (source: string, keys: string[], selection: boolean, hit: NodeHit): Record<string, unknown> => {
        const args: Record<string, unknown> = {
            [ARG_SOURCE]: source,
            [ARG_KEYS]: keys,
            [ARG_SELECTION]: selection,
            [ARG_ZONE]: hit.node !== null ? ZONE_NODE : ZONE_NONE,
        };
        if (hit.node !== null) {
            args[ARG_TARGET_KEY] = hit.node;
        } else if (hit.region !== undefined) {
            args[DROP_ARG_REGION] = hit.region;
        }
        return putDropPoint(args, { x: hit.x, y: hit.y });
    };

    const handleDragOver = React.useCallback((event: React.DragEvent<HTMLDivElement>) => {
        // Coarse acceptance from the payload's kind alone; whether this particular drop is possible is the server's
        // answer, given once it arrives.
        if (!dragKindAccepted(event.dataTransfer, dropAcceptsAny, dropAccepts)) {
            return;
        }
        const hit = hitAt(event);
        if (hit === null) {
            return;
        }
        const drag = runningDrag();
        // The browser draws the drag image around the pointer; the hint stands beside it.
        const image = drag?.image ?? NO_DRAG_IMAGE;
        hintAnchorRef.current = { x: event.clientX, y: event.clientY + image.top, height: image.bottom - image.top };
        hintMoveRef.current?.(hintAnchorRef.current);

        let probe: string | null = null;
        if (drag) {
            // The payload is unreadable here, but a drag started in this document is known: ask the server once per
            // drag, node or region, and square of the grid whether a drop there would be accepted.
            probe = drag.id + '|' + (hit.node ?? '') + '|' + (hit.region ?? '') + '|' + dropSquareOf(hit);
            let probes = probesRef.current;
            if (!probes || probes.drag !== drag.id) {
                probes = { drag: drag.id, sent: new Set() };
                probesRef.current = probes;
            }
            if (!probes.sent.has(probe)) {
                probes.sent.add(probe);
                const args = dropArgs(drag.payload.source, drag.payload.keys, drag.payload.selection, hit);
                args[ARG_DRAG] = drag.id;
                args[ARG_PROBE] = probe;
                void sendRef.current(CMD_DROP_PROBE, args, BACKGROUND_COMMAND);
            }
        }

        const rect = nodeRect(hit, event.currentTarget);
        setDropState((previous) =>
            previous && previous.node === hit.node && previous.probe === probe && sameRect(previous.rect, rect)
                ? previous
                : { node: hit.node, probe, rect });

        const verdict = probe ? dropVerdicts[probe] : undefined;
        if (verdict && !verdict.accepted) {
            // Refused: leaving the default in place makes the target refuse the drop.
            event.dataTransfer.dropEffect = 'none';
            return;
        }
        event.preventDefault();
        event.dataTransfer.dropEffect = 'move';
    }, [dropAcceptsAny, dropAccepts, dropVerdicts, hitAt]);

    const handleDragLeave = React.useCallback((event: React.DragEvent<HTMLDivElement>) => {
        // Moving among the diagram's own descendants fires a leave on each one left behind; only leaving the diagram
        // itself ends the highlight.
        if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
            setDropState(null);
        }
    }, []);

    const handleDrop = React.useCallback((event: React.DragEvent<HTMLDivElement>) => {
        if (!dragKindAccepted(event.dataTransfer, dropAcceptsAny, dropAccepts)) {
            return;
        }
        const hit = hitAt(event);
        setDropState(null);
        if (hit === null) {
            return;
        }
        event.preventDefault();
        event.stopPropagation();
        const payload = readDragPayload(event.dataTransfer);
        if (payload) {
            void sendRef.current(CMD_DROP, dropArgs(payload.source, payload.keys, payload.selection, hit));
        }
    }, [dropAcceptsAny, dropAccepts, hitAt]);

    // -- The context menu around the diagram: it learns the element before it opens, and names the element to mark
    //    while it is open. --
    const { openedOn: menuOpenedOn, announce: announceMenuTarget } = useMenuTarget();
    const reportsContextMenu = state[REPORTS_CONTEXT_MENU] === true;
    const menuKeyPrefix = controlId + ':';

    /** Tells the element the running event requests the menu on. The event is left to the menu. */
    const reportMenuTarget = (event: React.SyntheticEvent) => {
        const control = controlRef.current;
        if (!reportsContextMenu || !control || !event.currentTarget.contains(event.target as Node)) {
            return;
        }
        const node = control.selectableAt(event.target) as string | null;
        if (node !== null) {
            announceMenuTarget(menuKeyPrefix + node);
        }
        void sendCommand(CMD_CONTEXT_MENU, node === null ? {} : { [ARG_NODE_ID]: Number(node) });
    };

    const menuTarget = menuOpenedOn?.startsWith(menuKeyPrefix) ? menuOpenedOn.substring(menuKeyPrefix.length) : null;
    React.useLayoutEffect(() => {
        controlRef.current?.setMenuTarget(menuTarget);
    }, [menuTarget]);

    // The diagram as a whole is marked where the drag points beside the nodes, a node by a frame drawn over it.
    const onDiagram = dropState !== null && dropState.node === null;
    const dropWord = dropRefused ? 'drop-refused' : 'drop-onto';
    const fileNode = fileDrop.place?.key ?? null;
    const marker = dropState !== null
        ? { rect: dropState.rect, word: dropWord }
        : { rect: fileRect, word: fileNode !== null ? fileDrop.itemState(fileNode) : undefined };

    return (
        <div id={controlId} ref={ref} className={rootClassName(state, DIAGRAM_CLASS, fillClass)}
            data-tl-state={stateAttr(onDiagram && dropWord, fileDrop.rootState)}
            aria-busy={fileDrop.busy || undefined}
            onDragOver={(event) => {
                fileDrop.onDragOver(event);
                handleDragOver(event);
            }}
            onDragLeave={(event) => {
                fileDrop.onDragLeave(event);
                handleDragLeave(event);
            }}
            onDrop={(event) => {
                fileDrop.onDrop(event);
                handleDrop(event);
            }}
            onContextMenu={reportMenuTarget}
            onKeyDown={(event) => {
                if (isContextMenuKey(event)) reportMenuTarget(event);
            }}
        >
            {fileDrop.overlay}
            {marker.rect !== null && marker.word !== undefined && createPortal(
                <div className={DROP_MARKER_CLASS} data-tl-state={marker.word}
                    style={{ left: marker.rect.left, top: marker.rect.top, width: marker.rect.width,
                        height: marker.rect.height }} />,
                document.body)}
            {dropRefused && dropVerdict?.reason && (
                <DropHint reason={dropVerdict.reason} start={hintAnchorRef.current} moveRef={hintMoveRef} />
            )}
        </div>
    );
}

export default TLFlowDiagram;
