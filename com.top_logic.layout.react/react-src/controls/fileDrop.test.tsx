import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

// Files dragged from outside the browser onto a tree, a table, a data grid, a panel, a
// window, a data list and an upload button, alone and within an enclosing
// target, and what the window does with files nobody takes.

/** The listener of each mounted control for the updates the server sends, by control ID. */
const listeners = vi.hoisted(() => new Map<string, (state: Record<string, unknown>) => void>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (id: string, listener: (state: Record<string, unknown>) => void) => { listeners.set(id, listener); },
  unsubscribe: (id: string) => { listeners.delete(id); },
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, TLChild, register, registerPart, useFileDrop, useTLState } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLTreeView from './TLTreeView';
import TLTableView from './TLTableView';
import TLDataGrid from './TLDataGrid';
import TLPanel from './TLPanel';
import TLWindow from './TLWindow';
import TLDataList from './TLDataList';
import TLUploadButton from './TLUploadButton';
import CardPart from './card/CardPart';
import TLFileUpload from './TLFileUpload';
import TLImageField from './TLImageField';
import TLValueList from './TLValueList';
import TLBinaryField from './TLBinaryField';
import TLFileChips from './TLFileChips';
import ButtonPart from './button/ButtonPart';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import CheckboxPart from './form/CheckboxPart';
import TextInputPart from './form/TextInputPart';
import ChipPart from './chip/ChipPart';
import BadgePart from './chip/BadgePart';
import SkeletonPart from './skeleton/SkeletonPart';
import MenuTriggerPart from './button/MenuTriggerPart';
import SpinnerPart from './progress/SpinnerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const OUTER_ID = 'outer';
const INNER_ID = 'inner';
const FIELD_ID = 'field';

const PROBE = 'fileDropProbe';
const UPLOAD_REJECTED = 'uploadRejected';

type Sent = { control: string; command: string; args: Record<string, any> };
let sent: Sent[] = [];
let uploads: FormData[] = [];
/** Answers the held uploads, in order; `null` while uploads are answered at once. */
let held: (() => void)[] | null = null;

/** A target enclosing another control, taking files as a whole. */
const Outer: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const fileDrop = useFileDrop(() => ({ key: null, zone: 'none' }));
  return (
    <div id={controlId} data-tl-state={fileDrop.rootState} onDragOver={fileDrop.onDragOver}
      onDragLeave={fileDrop.onDragLeave} onDrop={fileDrop.onDrop}>
      <TLChild control={state.content} />
      {fileDrop.overlay}
    </div>
  );
};

const Text: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('Card', CardPart);
  registerPart('Avatar', () => null);
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('TextInput', TextInputPart);
  registerPart('Chip', ChipPart);
  registerPart('Badge', BadgePart);
  registerPart('Skeleton', SkeletonPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('Spinner', SpinnerPart);
  registerPart('ProgressBar', () => null);
  register('FileDropOuter', Outer);
  register('FileDropText', Text);
  register('TLTreeView', TLTreeView);
  register('TLTableView', TLTableView);
  register('TLDataGrid', TLDataGrid);
  register('TLPanel', TLPanel);
  register('TLWindow', TLWindow);
  register('TLDataList', TLDataList);
  register('TLUploadButton', TLUploadButton);
  register('TLFileUpload', TLFileUpload);
  register('TLImageField', TLImageField);
  register('TLValueList', TLValueList);
  register('TLBinaryField', TLBinaryField);
  register('TLFileChips', TLFileChips);
});

beforeEach(() => {
  sent = [];
  uploads = [];
  held = null;
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    if (init?.body instanceof FormData) {
      uploads.push(init.body);
      if (held) await new Promise<void>((resolve) => held!.push(resolve));
    } else {
      const body = JSON.parse(String(init?.body ?? '{}'));
      if (body.command) sent.push({ control: body.controlId, command: body.command, args: body.arguments });
    }
    return new Response('{"success":true}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
});

const mounted: string[] = [];

afterEach(async () => {
  drag('dragleave', document.body, transfer([]), null, true);
  for (const id of mounted.splice(0)) {
    act(() => unmount(id));
    findMountPoint(id)?.remove();
  }
  await settle();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>((resolve) => setTimeout(resolve, 0));
    }
  });
}

function mountControl(id: string, module: string, state: Record<string, unknown>): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, id);
  document.body.appendChild(element);
  mounted.push(id);
  act(() => mount(id, module, state, 'w', '/ctx'));
}

const offer = (mode: string) => ({ mode, accept: null, multiple: true });

const treeState = (extra: Record<string, unknown>) => ({
  nodes: [0, 1].map((index) => ({
    id: 'n' + index, depth: 0, expandable: false, expanded: false, leaf: true, loading: false, selected: false,
    content: { controlId: 'text-' + index, module: 'FileDropText', state: {} },
  })),
  selectionMode: 'single',
  ...extra,
});

const tableState = (extra: Record<string, unknown>) => ({
  columns: [{ name: 'info', label: 'Info', width: 100, sortable: false }],
  rows: [0, 1].map((index) => ({
    id: 'n' + index, index, cells: { info: { controlId: 'text-' + index, module: 'FileDropText', state: {} } },
  })),
  totalRowCount: 2,
  viewportStart: 0,
  selectionMode: 'single',
  rowHeight: 20,
  ...extra,
});

const card = (key: string) => ({ key, content: { controlId: 'text-' + key, module: 'FileDropText', state: {} } });

const gridState = (extra: Record<string, unknown>) => ({
  columns: [
    { key: 'n0', label: 'Open', count: 2, cards: [card('c0'), card('c1')] },
    { key: 'n1', label: 'Done', count: 0, cards: [] },
  ],
  rows: [],
  selected: [],
  ...extra,
});

/** The controls whose items are targets: their module, state and the selector of an item. */
const KINDS = [
  { name: 'tree', module: 'TLTreeView', state: treeState, item: '[data-drop-node="n0"]' },
  { name: 'table', module: 'TLTableView', state: tableState, item: '[data-drop-row="n0"]' },
  { name: 'data grid', module: 'TLDataGrid', state: gridState, item: '[data-drop-cell="n0"]' },
];

function mountNested(module: string, state: Record<string, unknown>, outerModes: string[] = ['control']): void {
  mountControl(OUTER_ID, 'FileDropOuter', {
    fileDrops: outerModes.map(offer),
    content: { controlId: INNER_ID, module, state },
  });
}

const PNG = new File(['x'], 'a.png', { type: 'image/png' });
const TXT = new File(['y'], 'b.unknown');

/** The `dataTransfer` of files, or of the given folders and files. */
function transfer(files: File[], folders: string[] = []): any {
  const folderItems = folders.map((name) => ({
    kind: 'file', type: '', getAsFile: () => new File([''], name),
    webkitGetAsEntry: () => ({ isDirectory: true, name }),
  }));
  const fileItems = files.map((file) => ({
    kind: 'file', type: file.type, getAsFile: () => file,
    webkitGetAsEntry: () => ({ isDirectory: false, name: file.name }),
  }));
  return {
    types: ['Files'],
    items: [...folderItems, ...fileItems],
    files: [...folders.map((name) => new File([''], name)), ...files],
    dropEffect: 'move',
    getData: () => '',
  };
}

function drag(type: string, target: EventTarget, dataTransfer: any, relatedTarget: EventTarget | null = null, enter = false): Event {
  if (enter) drag('dragenter', target, dataTransfer);
  const event = new MouseEvent(type, { bubbles: true, cancelable: true, relatedTarget, clientX: 5, clientY: 5 });
  Object.defineProperty(event, 'dataTransfer', { value: dataTransfer });
  act(() => { target.dispatchEvent(event); });
  return event;
}

const find = (selector: string) => {
  const element = document.querySelector<HTMLElement>(selector);
  expect(element, selector).not.toBeNull();
  return element!;
};
const words = (id: string) => (document.getElementById(id)!.getAttribute('data-tl-state') ?? '').split(' ');
const probes = (control = INNER_ID) => sent.filter((s) => s.control === control && s.command === PROBE);

/** Answers the last probe of the given control. */
function answer(verdict: Record<string, unknown>, control = INNER_ID): void {
  const probe = probes(control).slice(-1)[0].args.probe;
  act(() => listeners.get(control)!({ fileDropVerdicts: { [probe]: verdict } }));
}

describe.each(KINDS)('files over a $name', ({ module, state, item }) => {
  it('asks once per place, naming the types, and uploads with the place', async () => {
    mountControl(INNER_ID, module, state({ fileDrops: [offer('onto')] }));
    const over = drag('dragover', find(item), transfer([PNG, TXT]));
    drag('dragover', find(item), transfer([PNG, TXT]));
    await settle();

    expect(probes()).toHaveLength(1);
    expect(probes()[0].args).toMatchObject({ targetKey: 'n0', zone: 'middle', types: ['image/png', ''] });
    // Without a verdict the files count as accepted.
    expect(over.defaultPrevented).toBe(true);
    expect((over as DragEvent).dataTransfer!.dropEffect).toBe('copy');

    answer({ accepted: true, marker: 'into', markerKey: 'n0' });
    expect(find(item).getAttribute('data-tl-state')).toContain('drop-onto');

    drag('drop', find(item), transfer([PNG, TXT]));
    await settle();
    expect(uploads).toHaveLength(1);
    expect(uploads[0].getAll('file').map((f) => (f as File).name)).toEqual(['a.png', 'b.unknown']);
    expect(uploads[0].get('targetKey')).toBe('n0');
    expect(uploads[0].get('zone')).toBe('middle');
    expect(uploads[0].get('controlId')).toBe(INNER_ID);
    expect(find(item).getAttribute('data-tl-state') ?? '').not.toContain('drop-onto');
  });

  it('shows why it refuses files, which no enclosing target takes then', async () => {
    mountNested(module, state({ fileDrops: [offer('onto')] }));
    drag('dragover', find(item), transfer([PNG]));
    await settle();
    answer({ accepted: false, reason: 'Images only' });

    const over = drag('dragover', find(item), transfer([PNG]));
    expect(over.defaultPrevented).toBe(true);
    expect((over as DragEvent).dataTransfer!.dropEffect).toBe('none');
    expect(find('.tl-drop-hint').textContent).toBe('Images only');
    expect(find(item).getAttribute('data-tl-state')).toContain('drop-refused');

    drag('drop', find(item), transfer([PNG]));
    await settle();
    expect(uploads).toHaveLength(0);
    expect(probes(OUTER_ID)).toHaveLength(0);
    expect(document.querySelector('.tl-drop-hint')).toBeNull();
  });

  it('leaves files beside its items, or not offered there, to an enclosing target', async () => {
    mountNested(module, state({ fileDrops: [offer('onto')] }));
    drag('dragover', document.getElementById(INNER_ID)!, transfer([PNG]));
    await settle();
    expect(probes()).toHaveLength(0);
    expect(probes(OUTER_ID)).toHaveLength(1);

    drag('dragover', find(item), transfer([PNG]));
    await settle();
    answer({ accepted: false, notOffered: true });
    drag('dragover', find(item), transfer([PNG]));
    drag('drop', find(item), transfer([PNG]));
    await settle();
    expect(uploads.map((upload) => upload.get('controlId'))).toEqual([OUTER_ID]);
  });

  it('reports a folder and uploads the files beside it', async () => {
    mountControl(INNER_ID, module, state({ fileDrops: [offer('control')] }));
    drag('dragover', find(item), transfer([PNG], ['photos']));
    drag('drop', find(item), transfer([PNG], ['photos']));
    await settle();
    expect(sent.filter((s) => s.command === UPLOAD_REJECTED).map((s) => s.args))
      .toEqual([{ reason: 'folder', fileNames: ['photos'] }]);
    expect(uploads).toHaveLength(1);
    expect(uploads[0].getAll('file').map((f) => (f as File).name)).toEqual(['a.png']);
    expect(uploads[0].has('targetKey')).toBe(false);
  });

  it('refuses a file larger than the limit without transmitting it', async () => {
    mountControl(INNER_ID, module, state({ fileDrops: [offer('control')], maxUploadSize: 3 }));
    const large = new File(['12345'], 'large.txt');
    drag('dragover', find(item), transfer([large]));
    drag('drop', find(item), transfer([large]));
    await settle();
    expect(uploads).toHaveLength(0);
    expect(sent.filter((s) => s.command === UPLOAD_REJECTED).map((s) => s.args))
      .toEqual([{ reason: 'tooLarge', fileNames: ['large.txt'] }]);
  });

  it('is busy while files are uploaded, and uploads those dropped meanwhile afterwards', async () => {
    held = [];
    mountControl(INNER_ID, module, state({ fileDrops: [offer('control')] }));
    for (const file of [PNG, TXT]) {
      drag('dragover', find(item), transfer([file]));
      drag('drop', find(item), transfer([file]));
    }
    await settle();
    const root = document.getElementById(INNER_ID)!;
    expect(root.getAttribute('aria-busy')).toBe('true');
    expect(find('.tl-popover .tl-status').textContent).toBe('Uploading…');
    expect(uploads).toHaveLength(1);

    held[0]();
    await settle();
    expect(uploads).toHaveLength(2);
    expect(root.getAttribute('aria-busy')).toBe('true');
    held[1]();
    await settle();
    expect(root.getAttribute('aria-busy')).toBeNull();
    expect(document.querySelector('.tl-popover .tl-status')).toBeNull();
  });

  it('takes no files where it takes objects only', async () => {
    mountControl(INNER_ID, module, state({ fileDrops: [], dropAcceptsAny: true, dropModes: ['onto'] }));
    const over = drag('dragover', find(item), transfer([PNG]));
    const drop = drag('drop', find(item), transfer([PNG]));
    await settle();
    // Refused by the window.
    expect((over as DragEvent).dataTransfer!.dropEffect).toBe('none');
    expect(drop.defaultPrevented).toBe(true);
    expect(sent).toEqual([]);
    expect(uploads).toEqual([]);
    expect(words(INNER_ID)).not.toContain('drop-possible');
  });

  it('takes no objects where it takes files only', async () => {
    mountControl(INNER_ID, module, state({ fileDrops: [offer('onto')] }));
    const objects = {
      types: ['application/x-tl-drag+json'], items: [], files: [], dropEffect: 'move',
      getData: () => '{"source":"x","keys":["1"],"selection":false}',
    };
    expect(drag('dragover', find(item), objects).defaultPrevented).toBe(false);
    drag('drop', find(item), objects);
    await settle();
    expect(sent).toEqual([]);
    expect(uploads).toEqual([]);
  });

  it('offers itself while files are over the window', () => {
    mountControl(INNER_ID, module, state({ fileDrops: [offer('onto')] }));
    const files = transfer([PNG]);
    drag('dragenter', document.body, files);
    expect(words(INNER_ID)).toContain('drop-possible');

    // Moving to another element enters that one first; some browsers name no related target.
    drag('dragenter', find(item), files);
    drag('dragleave', document.body, files);
    expect(words(INNER_ID)).toContain('drop-possible');

    // Leaving the window, which a cancel with Escape looks like as well.
    drag('dragleave', find(item), files);
    expect(words(INNER_ID)).not.toContain('drop-possible');

    drag('dragover', document.body, files);
    expect(words(INNER_ID)).toContain('drop-possible');
    drag('drop', document.body, files);
    expect(words(INNER_ID)).not.toContain('drop-possible');

    drag('dragover', document.body, files);
    act(() => { window.dispatchEvent(new Event('pointermove')); });
    expect(words(INNER_ID)).not.toContain('drop-possible');
  });
});

const listState = (extra: Record<string, unknown>) => ({
  rows: [0, 1].map((index) => ({ id: 'n' + index, label: 'Row ' + index })),
  ...extra,
});

/** The controls taking files as a whole. */
const SURFACES = [
  { name: 'panel', module: 'TLPanel', state: { title: 'Panel', child: { controlId: 'body', module: 'FileDropText', state: {} } } },
  { name: 'panel without content', module: 'TLPanel', state: { title: 'Panel' } },
  { name: 'minimized panel', module: 'TLPanel', state: { title: 'Panel', showMinimize: true, expansionState: 'MINIMIZED' } },
  { name: 'maximized panel', module: 'TLPanel', state: { title: 'Panel', showMaximize: true, expansionState: 'MAXIMIZED' } },
  { name: 'card panel', module: 'TLPanel', state: { title: 'Panel', appearance: 'card' } },
  { name: 'window', module: 'TLWindow', state: { title: 'Window', child: { controlId: 'body', module: 'FileDropText', state: {} } } },
  { name: 'data list', module: 'TLDataList', state: listState({}) },
  { name: 'button', module: 'TLUploadButton', state: { label: 'Upload' } },
  { name: 'disabled button', module: 'TLUploadButton', state: { label: 'Upload', disabled: true } },
];

describe.each(SURFACES)('files over a $name', ({ module, state }) => {
  /** The innermost element at the start of the control. */
  const inside = () => {
    let element: Element = document.getElementById(INNER_ID)!;
    while (element.lastElementChild) element = element.lastElementChild;
    return element;
  };

  it('are dropped on it as a whole', async () => {
    mountControl(INNER_ID, module, { ...state, fileDrops: [offer('control')] });
    drag('dragover', inside(), transfer([PNG]));
    expect(words(INNER_ID)).toContain('drop-possible');
    await settle();
    expect(probes()).toHaveLength(1);
    expect(probes()[0].args.zone).toBe('none');
    answer({ accepted: true, marker: 'control' });
    expect(words(INNER_ID)).toContain('drop-onto');

    drag('drop', inside(), transfer([PNG]));
    await settle();
    expect(uploads.map((upload) => [upload.get('controlId'), upload.has('targetKey')])).toEqual([[INNER_ID, false]]);
    expect(words(INNER_ID)).not.toContain('drop-possible');
  });

  it('are refused with the reason, and asked for again when the server announces its operations anew', async () => {
    mountControl(INNER_ID, module, { ...state, fileDrops: [offer('control')] });
    drag('dragover', inside(), transfer([PNG]));
    await settle();
    answer({ accepted: false, reason: 'Closed' });
    expect(words(INNER_ID)).toContain('drop-refused');
    expect(find('.tl-drop-hint').textContent).toBe('Closed');

    act(() => listeners.get(INNER_ID)!({ fileDrops: [offer('control')] }));
    drag('dragover', inside(), transfer([PNG]));
    await settle();
    expect(probes()).toHaveLength(2);
    answer({ accepted: true, marker: 'control' });
    expect(words(INNER_ID)).toContain('drop-onto');
  });

  it('do nothing without an offer', async () => {
    mountControl(INNER_ID, module, state);
    drag('dragover', inside(), transfer([PNG]));
    drag('drop', inside(), transfer([PNG]));
    await settle();
    expect(sent).toEqual([]);
    expect(uploads).toEqual([]);
    expect(document.getElementById(INNER_ID)!.getAttribute('data-tl-state') ?? '').not.toContain('drop-');
  });
});

describe('files over a row of a data list', () => {
  it('are dropped on the row, and beside the rows on the list', async () => {
    mountControl(INNER_ID, 'TLDataList', listState({ fileDrops: [offer('onto'), offer('control')] }));
    const row = find('[data-drop-row="n1"]');
    drag('dragover', row, transfer([PNG]));
    await settle();
    expect(probes()[0].args).toMatchObject({ targetKey: 'n1', zone: 'middle' });
    answer({ accepted: true, marker: 'into', markerKey: 'n1' });
    expect(row.getAttribute('data-tl-state')).toContain('drop-onto');
    drag('drop', row, transfer([PNG]));
    drag('dragover', document.getElementById(INNER_ID)!, transfer([PNG]));
    drag('drop', document.getElementById(INNER_ID)!, transfer([PNG]));
    await settle();
    expect(uploads.map((upload) => upload.get('targetKey'))).toEqual(['n1', null]);
  });
});

describe('files over a tree in a panel', () => {
  it('go to the panel beside the nodes, and only there', async () => {
    mountControl(OUTER_ID, 'TLPanel', {
      title: 'Panel', fileDrops: [offer('control')],
      child: { controlId: INNER_ID, module: 'TLTreeView', state: treeState({ fileDrops: [offer('onto')] }) },
    });
    const tree = document.getElementById(INNER_ID)!;
    const node = find('[data-drop-node="n0"]');
    drag('dragover', tree, transfer([PNG]));
    await settle();
    expect(probes()).toHaveLength(0);
    answer({ accepted: true, marker: 'control' }, OUTER_ID);
    expect(words(OUTER_ID)).toContain('drop-onto');
    expect(words(INNER_ID)).toContain('drop-possible');

    drag('dragover', node, transfer([PNG]));
    await settle();
    answer({ accepted: false, reason: 'No' });
    expect(words(OUTER_ID)).toContain('drop-possible');
    expect(words(OUTER_ID)).not.toContain('drop-onto');
    drag('drop', node, transfer([PNG]));
    await settle();
    expect(uploads).toEqual([]);

    drag('dragover', tree, transfer([PNG]));
    drag('drop', tree, transfer([PNG]));
    await settle();
    expect(uploads.map((upload) => upload.get('controlId'))).toEqual([OUTER_ID]);
  });
});

describe('files over a data grid', () => {
  const cardElement = (key: string) => find(`[data-tl-item="${key}"]`);

  it('are dropped on the cell of the card they are over', async () => {
    mountControl(INNER_ID, 'TLDataGrid', gridState({ fileDrops: [offer('onto')] }));
    for (const target of [cardElement('c0'), cardElement('c1'), find('[data-drop-cell="n0"]')]) {
      drag('dragover', target, transfer([PNG]));
    }
    await settle();
    expect(probes().map((probe) => [probe.args.targetKey, probe.args.zone])).toEqual([['n0', 'middle']]);
    answer({ accepted: true, marker: 'into', markerKey: 'n0' });
    expect(find('[data-drop-cell="n0"]').getAttribute('data-tl-state')).toBe('drop-onto');
    expect(cardElement('c1').getAttribute('data-tl-state')).toBeNull();

    drag('drop', cardElement('c1'), transfer([PNG]));
    await settle();
    expect(uploads.map((upload) => upload.get('targetKey'))).toEqual(['n0']);
  });

  it('are dropped on a cell of a row', async () => {
    mountControl(INNER_ID, 'TLDataGrid', {
      ...gridState({ fileDrops: [offer('onto')] }),
      columns: [{ key: 'open', label: 'Open', count: 1 }],
      rows: [{ key: 'r0', label: 'Bugs', count: 1, cells: [{ key: 'x0', cards: [card('c0')] }] }],
    });
    drag('dragover', cardElement('c0'), transfer([PNG]));
    drag('dragover', find('.tl-data-grid__row-header'), transfer([PNG]));
    await settle();
    expect(probes().map((probe) => probe.args.targetKey)).toEqual(['x0']);
  });

  it('are inserted at the nearest card where the target asks for a place in the order', async () => {
    mountControl(INNER_ID, 'TLDataGrid', gridState({ fileDrops: [offer('ordered')] }));
    // Without a layout, the pointer is below the cards.
    drag('dragover', cardElement('c0'), transfer([PNG]));
    await settle();
    expect(probes()[0].args).toMatchObject({ targetKey: 'c1', zone: 'lower' });
    answer({ accepted: true, marker: 'after', markerKey: 'c1' });
    expect(cardElement('c1').getAttribute('data-tl-state')).toBe('drop-after');

    drag('dragover', find('[data-drop-cell="n1"]'), transfer([PNG]));
    await settle();
    expect(probes()[1].args).toMatchObject({ targetKey: 'n1', zone: 'none' });
  });
});

describe('a tree within a node of a tree', () => {
  it('leaves files to the node of the outer tree containing it', async () => {
    const inner = treeState({ fileDrops: [] });
    mountControl(OUTER_ID, 'TLTreeView', {
      ...treeState({ fileDrops: [offer('onto')] }),
      nodes: [{
        id: 'outer-node', depth: 0, expandable: false, expanded: false, leaf: true, loading: false, selected: false,
        content: { controlId: INNER_ID, module: 'TLTreeView', state: inner },
      }],
    });
    drag('dragover', find('[data-drop-node="n0"]'), transfer([PNG]));
    await settle();
    expect(probes(OUTER_ID).map((probe) => probe.args.targetKey)).toEqual(['outer-node']);
  });
});

describe('a file field within a target, uploading a file', () => {
  it.each([
    { module: 'TLValueList', area: '.tl-value-list', state: { editable: true, upload: true, elements: [] } },
    { module: 'TLImageField', area: '.tl-image-field__drop',
      state: { editable: true, multiple: true, images: [] } },
  ])('$module takes no further file, and leaves none to the target', async ({ module, area, state }) => {
    held = [];
    mountNested(module, state);
    const field = () => find(area);
    expect((drag('dragover', field(), transfer([PNG])) as DragEvent).dataTransfer!.dropEffect).toBe('copy');
    drag('drop', field(), transfer([PNG]));
    await settle();
    expect(uploads).toHaveLength(1);

    expect((drag('dragover', field(), transfer([TXT])) as DragEvent).dataTransfer!.dropEffect).toBe('none');
    drag('drop', field(), transfer([TXT]));
    await settle();
    expect(probes(OUTER_ID)).toHaveLength(0);

    held[0]();
    await settle();
    expect(uploads).toHaveLength(1);
    expect(uploads[0].get('controlId')).toBe(INNER_ID);
  });
});

describe('files nobody takes', () => {
  it('do not replace the page', () => {
    const over = drag('dragover', document.body, transfer([PNG]));
    expect(over.defaultPrevented).toBe(true);
    expect((over as DragEvent).dataTransfer!.dropEffect).toBe('none');
    expect(drag('drop', document.body, transfer([PNG])).defaultPrevented).toBe(true);
  });

  it('are told from a text and from an element of the page', async () => {
    const text = { types: ['text/plain'], items: [], files: [], dropEffect: 'move', getData: () => 'x' };
    expect(drag('dragover', document.body, text).defaultPrevented).toBe(false);
    expect(drag('drop', document.body, text).defaultPrevented).toBe(false);

    // The browser adds a file to the drag of an image of the page.
    drag('dragstart', document.body, transfer([PNG]));
    expect(drag('dragover', document.body, transfer([PNG])).defaultPrevented).toBe(false);
    drag('dragend', document.body, transfer([PNG]));
    expect(drag('dragover', document.body, transfer([PNG])).defaultPrevented).toBe(true);
  });

  it('do not concern a file input, which takes them itself, nor an element handling them', () => {
    const input = document.createElement('input');
    input.type = 'file';
    const area = document.createElement('div');
    area.addEventListener('dragover', (event) => {
      event.preventDefault();
      event.dataTransfer!.dropEffect = 'copy';
    });
    document.body.append(input, area);
    expect(drag('dragover', input, transfer([PNG])).defaultPrevented).toBe(false);
    expect(drag('drop', input, transfer([PNG])).defaultPrevented).toBe(false);
    expect((drag('dragover', area, transfer([PNG])) as DragEvent).dataTransfer!.dropEffect).toBe('copy');
    input.remove();
    area.remove();
  });
});

describe('a file field within a target', () => {
  it.each([
    ['TLFileUpload', {}],
    ['TLBinaryField', { editable: true }],
    ['TLFileChips', { editable: true, chips: [] }],
    ['TLImageField', { editable: true, multiple: false, images: [] }],
    ['TLValueList', { editable: true, upload: true, elements: [] }],
  ])('%s takes the files itself', async (module, state) => {
    mountControl(OUTER_ID, 'FileDropOuter', {
      fileDrops: [offer('control')],
      content: { controlId: FIELD_ID, module, state },
    });
    const root = document.getElementById(FIELD_ID)!;
    const target = root.querySelector('.tl-image-field__drop') ?? root;
    drag('dragover', target, transfer([PNG]));
    drag('drop', target, transfer([PNG]));
    await settle();
    expect(uploads.map((upload) => upload.get('controlId'))).toEqual([FIELD_ID]);
    expect(probes(OUTER_ID)).toHaveLength(0);
  });
});
