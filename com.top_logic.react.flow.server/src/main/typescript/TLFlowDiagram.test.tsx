import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';
import { DROP_MODE_CONTROL, DROP_MODE_ONTO, mount, register, registerPart, unmount } from 'tl-react-bridge';
import TLFlowDiagram from './TLFlowDiagram';

// Files dragged from outside the browser onto a flow diagram, and the object drags beside them. The GWT control is
// replaced by one knowing a single node.

const ID = 'diagram';
const FILE_PROBE = 'fileDropProbe';
const OBJECT_PROBE = 'dropProbe';

/** The node of the diagram, in client coordinates; the diagram is drawn at half its size. */
const NODE = { id: '7', left: 100, top: 100, width: 50, height: 50 };
const SCALE = 0.5;

/** A drop region with arguments that stands for the diagram as a whole: right of this position. */
const REGION = { id: '9', left: 202 };

type Sent = { command: string; args: Record<string, any> };
let sent: Sent[] = [];
let uploads: FormData[] = [];

/** The hit test of the GWT control. */
const nodeAt = vi.fn((x: number, y: number, findNode: boolean) => {
    const onNode = findNode && x >= NODE.left && x < NODE.left + NODE.width && y >= NODE.top && y < NODE.top + NODE.height;
    return onNode
        ? { node: NODE.id, x: (x - NODE.left) / SCALE, y: (y - NODE.top) / SCALE, left: NODE.left, top: NODE.top,
            width: NODE.width, height: NODE.height }
        : { node: null, x: x / SCALE, y: y / SCALE, ...(x >= REGION.left && { region: REGION.id }) };
});

/** The event stream of the page, bringing the updates the server sends. */
let stream: StreamStub;

class StreamStub {
    static readonly OPEN = 1;
    readyState = StreamStub.OPEN;
    onmessage?: (event: { data: string; lastEventId: string }) => void;

    constructor() {
        stream = this;
    }

    close(): void {}
}

beforeAll(() => {
    (globalThis as any).IS_REACT_ACT_ENVIRONMENT = true;
    register('TLFlowDiagram', TLFlowDiagram);
    // Shown while dropped files are uploaded.
    registerPart('Spinner', () => null);
});

beforeEach(() => {
    sent = [];
    uploads = [];
    nodeAt.mockClear();
    (window as any).GWT_FlowDiagram = {
        mount: () => ({ nodeAt, onServerState: () => {}, setMenuTarget: () => {}, destroy: () => {} }),
    };
    vi.stubGlobal('EventSource', StreamStub);
    vi.stubGlobal('ResizeObserver', class {
        observe(): void {}
        unobserve(): void {}
        disconnect(): void {}
    });
    vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
        if (init?.body instanceof FormData) {
            uploads.push(init.body);
        } else {
            const body = JSON.parse(String(init?.body ?? '{}'));
            if (body.command) sent.push({ command: body.command, args: body.arguments });
        }
        return new Response('{"success":true}', { status: 200, headers: { 'Content-Type': 'application/json' } });
    }));
    Element.prototype.getBoundingClientRect = () => new DOMRect(0, 0, 1000, 1000);
});

afterEach(async () => {
    act(() => { window.dispatchEvent(new Event('pointermove')); });
    act(() => unmount(ID));
    await settle();
    document.body.replaceChildren();
    vi.unstubAllGlobals();
});

async function settle(): Promise<void> {
    await act(async () => {
        for (let round = 0; round < 5; round++) {
            await new Promise<void>((resolve) => setTimeout(resolve, 0));
        }
    });
}

function mountDiagram(modes: string[], extra: Record<string, unknown> = {}): HTMLElement {
    const element = document.createElement('div');
    element.setAttribute('data-react-mount', ID);
    document.body.appendChild(element);
    act(() => mount(ID, 'TLFlowDiagram', {
        diagram: '{}', fileDrops: modes.map((mode) => ({ mode, accept: null, multiple: true })), ...extra,
    }, 'w', '/ctx'));
    return document.getElementById(ID)!;
}

const PNG = new File(['x'], 'a.png', { type: 'image/png' });

const files = () => ({
    types: ['Files'],
    items: [{ kind: 'file', type: PNG.type, getAsFile: () => PNG, webkitGetAsEntry: () => ({ isDirectory: false }) }],
    files: [PNG], dropEffect: 'move', getData: () => '',
});

const objects = () => ({
    types: ['application/x-tl-drag+json'], items: [], files: [], dropEffect: 'move',
    getData: () => '{"source":"x","keys":["1"],"selection":false}',
});

function drag(type: string, x: number, y: number, dataTransfer: any): DragEvent {
    const event = new MouseEvent(type, { bubbles: true, cancelable: true, clientX: x, clientY: y });
    Object.defineProperty(event, 'dataTransfer', { value: dataTransfer });
    act(() => { document.getElementById(ID)!.dispatchEvent(event); });
    return event as DragEvent;
}

const probes = () => sent.filter((s) => s.command === FILE_PROBE);
const words = () => (document.getElementById(ID)!.getAttribute('data-tl-state') ?? '').split(' ');
const frame = () => document.querySelector<HTMLElement>('.tl-flow-diagram__drop-marker');

/** Answers the probes sent so far, in order, with the given verdicts. */
function answer(...verdicts: Record<string, unknown>[]): void {
    const state = Object.fromEntries(verdicts.map((verdict, index) => [probes()[index].args.probe, verdict]));
    act(() => stream.onmessage!({
        data: JSON.stringify(['PatchEvent', { controlId: ID, patch: JSON.stringify({ fileDropVerdicts: state }) }]),
        lastEventId: '',
    }));
}

describe('files over a flow diagram', () => {
    it('are asked about once per square, and dropped at the exact point', async () => {
        mountDiagram([DROP_MODE_CONTROL]);
        // The squares have ten units of the diagram, five pixels at this scale.
        for (const x of [20, 21, 22, 23, 24]) {
            drag('dragover', x, 30, files());
        }
        await settle();
        expect(probes()).toHaveLength(1);
        expect(probes()[0].args).toMatchObject({ zone: 'none', x: 40, y: 60, types: ['image/png'] });
        expect(probes()[0].args).not.toHaveProperty('targetKey');

        drag('dragover', 26, 30, files());
        drag('dragover', 21, 30, files());
        await settle();
        expect(probes()).toHaveLength(2);

        drag('drop', 23, 31, files());
        await settle();
        expect(uploads).toHaveLength(1);
        expect(uploads[0].get('x')).toBe('46');
        expect(uploads[0].get('y')).toBe('62');
        expect(uploads[0].get('zone')).toBe('none');
        expect(uploads[0].get('controlId')).toBe(ID);
        expect(nodeAt.mock.calls.every(([, , findNode]) => !findNode)).toBe(true);
    });

    it('are decided on for each place', async () => {
        mountDiagram([DROP_MODE_ONTO, DROP_MODE_CONTROL]);
        drag('dragover', 110, 110, files());
        drag('dragover', 130, 110, files());
        drag('dragover', 20, 30, files());
        await settle();
        expect(probes().map((probe) => [probe.args.targetKey, probe.args.zone, probe.args.x]))
            .toEqual([[NODE.id, 'middle', 20], [NODE.id, 'middle', 60], [undefined, 'none', 40]]);
        answer({ accepted: true, marker: 'into', markerKey: NODE.id }, { accepted: false, reason: 'Not here' },
            { accepted: true, marker: 'control' });

        expect(words()).toContain('drop-onto');
        expect(frame()).toBeNull();

        expect(drag('dragover', 111, 110, files()).dataTransfer!.dropEffect).toBe('copy');
        expect(frame()!.getAttribute('data-tl-state')).toBe('drop-onto');
        expect(frame()!.style.left).toBe('100px');
        expect(words()).not.toContain('drop-onto');

        expect(drag('dragover', 131, 110, files()).dataTransfer!.dropEffect).toBe('none');
        expect(frame()!.getAttribute('data-tl-state')).toBe('drop-refused');
        expect(document.querySelector('.tl-drop-hint')!.textContent).toBe('Not here');
        drag('drop', 131, 110, files());
        await settle();
        expect(uploads).toHaveLength(0);
        expect(frame()).toBeNull();

        drag('dragover', 111, 112, files());
        drag('drop', 111, 112, files());
        await settle();
        expect(uploads.map((upload) => [upload.get('targetKey'), upload.get('x'), upload.get('y')]))
            .toEqual([[NODE.id, '22', '24']]);
    });

    it('are left alone beside the nodes where only nodes take them, and before the diagram is loaded', async () => {
        mountDiagram([DROP_MODE_ONTO]);
        // Refused by the window.
        expect(drag('dragover', 20, 30, files()).dataTransfer!.dropEffect).toBe('none');
        act(() => unmount(ID));
        document.body.replaceChildren();

        delete (window as any).GWT_FlowDiagram;
        mountDiagram([DROP_MODE_CONTROL]);
        expect(drag('dragover', 20, 30, files()).dataTransfer!.dropEffect).toBe('none');
        await settle();
        expect(probes()).toEqual([]);
    });

    it('name the region with arguments they are dropped on', async () => {
        mountDiagram([DROP_MODE_CONTROL]);
        // The same square, inside and outside of the region.
        drag('dragover', REGION.left - 1, 30, files());
        drag('dragover', REGION.left, 30, files());
        await settle();
        expect(probes().map((probe) => probe.args.region)).toEqual([undefined, REGION.id]);

        drag('drop', REGION.left, 30, files());
        await settle();
        expect(uploads.map((upload) => [upload.get('region'), upload.get('targetKey'), upload.get('zone')]))
            .toEqual([[REGION.id, null, 'none']]);

        act(() => unmount(ID));
        document.body.replaceChildren();
        mountDiagram([], { dropAcceptsAny: true, dropModes: [DROP_MODE_CONTROL] });
        drag('dragover', REGION.left, 30, objects());
        drag('drop', REGION.left, 30, objects());
        await settle();
        expect(sent.filter((s) => s.command === 'drop').map((s) => s.args.region)).toEqual([REGION.id]);
    });

    it('make the diagram offer itself', () => {
        mountDiagram([DROP_MODE_ONTO]);
        expect(words()).not.toContain('drop-possible');
        drag('dragover', 20, 30, files());
        expect(words()).toContain('drop-possible');
    });
});

describe('objects over a flow diagram', () => {
    it('are not taken by a drop of files', async () => {
        mountDiagram([DROP_MODE_CONTROL]);
        expect(drag('dragover', 20, 30, objects()).defaultPrevented).toBe(false);
        drag('drop', 20, 30, objects());
        await settle();
        expect(sent).toEqual([]);
        expect(uploads).toEqual([]);
    });

    it('are dropped by their own operation, which gets no files', async () => {
        mountDiagram([], { dropAcceptsAny: true, dropModes: [DROP_MODE_ONTO] });
        expect(drag('dragover', 110, 110, files()).dataTransfer!.dropEffect).toBe('none');
        drag('drop', 110, 110, files());
        expect(drag('dragover', 110, 110, objects()).defaultPrevented).toBe(true);
        drag('drop', 110, 111, objects());
        await settle();
        expect(uploads).toEqual([]);
        // A drag begun in another document is not asked about.
        expect(sent.filter((s) => s.command === OBJECT_PROBE)).toEqual([]);
        expect(sent).toEqual([{ command: 'drop',
            args: { source: 'x', keys: ['1'], selection: false, targetKey: NODE.id, zone: 'middle', x: 20, y: 22 } }]);
    });
});
