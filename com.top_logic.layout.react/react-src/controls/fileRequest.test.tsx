// The files a command asks for, whichever element of the page has sent it: the file chooser opens as part of the
// gesture where the element knows of the upload, and the files are uploaded to the request of the server.
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { initKeyboardDispatcher } from '../bridge/keyboard-dispatcher';
import { register, registerPart } from 'tl-react-bridge';
import TLMenu from './TLMenu';
import TLSidebar from './TLSidebar';
import TLButton from './TLButton';
import TLUploadButton from './TLUploadButton';
import DisclosureTogglePart from './button/DisclosureTogglePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTROL_ID = 'control';

const REQUEST_ID = 'request';

const CHOOSER = { accept: '.pdf', multiple: true };

/** A command or an upload that reached the server. */
type Sent = { controlId: string; command?: string; args?: Record<string, unknown>; files?: string[] };

let sent: Sent[] = [];

/** The file choosers opened, by the number of commands sent before. */
let opened: { input: HTMLInputElement; sentBefore: number }[] = [];

/** The answer of the server to a command of the control. */
let answer: Record<string, unknown> = {};

/** The answer of the server to an upload. */
let uploadAnswer = '{"success":true}';

let userActive: boolean | undefined;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  initKeyboardDispatcher();
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('Button', ({ label, onClick }) => <button onClick={onClick}>{label}</button>);
  register('TLMenu', TLMenu);
  register('TLSidebar', TLSidebar);
  register('TLButton', TLButton);
  register('TLUploadButton', TLUploadButton);
  // jsdom lays nothing out; the menu only roves over entries that are rendered.
  Element.prototype.getClientRects = () => [{}] as unknown as DOMRectList;
});

beforeEach(() => {
  sent = [];
  opened = [];
  answer = { success: true, fileRequest: { id: REQUEST_ID, ...CHOOSER, maxUploadSize: 0 } };
  uploadAnswer = '{"success":true}';
  userActive = true;
  Object.defineProperty(navigator, 'userActivation', {
    configurable: true, get: () => (userActive === undefined ? undefined : { isActive: userActive }),
  });
  vi.spyOn(HTMLInputElement.prototype, 'click').mockImplementation(function (this: HTMLInputElement) {
    opened.push({ input: this, sentBefore: sent.length });
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    if (init?.body instanceof FormData) {
      const files = init.body.getAll('file').map(file => (file as File).name);
      sent.push({ controlId: String(init.body.get('controlId')), files });
      return new Response(uploadAnswer, { status: uploadAnswer === '' ? 500 : 200 });
    }
    const body = JSON.parse(String(init?.body ?? '{}'));
    // A command without a control is one of the page: the report of its display class.
    if (typeof body.command === 'string' && body.controlId !== '') {
      sent.push({ controlId: body.controlId, command: body.command, args: body.arguments });
    }
    return new Response(JSON.stringify(body.controlId === CONTROL_ID ? answer : {}),
      { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
});

afterEach(async () => {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  await settle();
  if (opened.length > 0) {
    // A choice a test leaves open would end within the next one.
    await cancel();
  }
  document.body.replaceChildren();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

async function show(module: string, state: Record<string, unknown>): Promise<void> {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CONTROL_ID);
  document.body.appendChild(element);
  await act(async () => mount(CONTROL_ID, module, state, 'w', '/ctx'));
}

async function showMenu(entry: Record<string, unknown> = { fileChooser: CHOOSER }): Promise<HTMLElement> {
  await show('TLMenu', {
    open: true, anchorX: 10, anchorY: 10,
    items: [{ type: 'item', id: '0:upload', label: 'Upload', ...entry }],
  });
  return document.querySelector<HTMLElement>('[role="menuitem"]')!;
}

/** Picks files of the given names in the chooser opened last. */
async function pick(...names: string[]): Promise<void> {
  const { input } = opened[opened.length - 1];
  Object.defineProperty(input, 'files', { configurable: true, value: names.map(name => new File(['x'], name)) });
  await act(async () => { input.dispatchEvent(new Event('change', { bubbles: true })); });
  await settle();
}

async function cancel(): Promise<void> {
  await act(async () => { opened[opened.length - 1].input.dispatchEvent(new Event('cancel')); });
  await settle();
}

/** Presses Enter, which the browser turns into the click of a button unless the page handles the key: jsdom does not. */
function pressEnter(target: HTMLElement): void {
  act(() => {
    const event = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true });
    if (target.dispatchEvent(event)) {
      target.click();
    }
  });
}

/** What was sent after the command of the control. */
function afterCommand(): Sent[] {
  return sent.filter(entry => entry.controlId !== CONTROL_ID);
}

describe('an upload entry of a menu', () => {
  it('opens the chooser within the click and uploads the files to the request', async () => {
    const entry = await showMenu();
    act(() => entry.click());

    // Synchronously, before the server answers: the browser allows it only then.
    expect(opened).toHaveLength(1);
    expect(opened[0].sentBefore).toBe(0);
    expect(opened[0].input.accept).toBe('.pdf');
    expect(opened[0].input.multiple).toBe(true);
    await settle();
    expect(sent).toEqual([{ controlId: CONTROL_ID, command: 'selectItem', args: { itemId: '0:upload' } }]);

    // The menu closes before the user has picked the files.
    act(() => unmount(CONTROL_ID));
    await pick('a.pdf', 'b.pdf');
    expect(afterCommand()).toEqual([{ controlId: REQUEST_ID, files: ['a.pdf', 'b.pdf'] }]);
    expect(document.querySelector('input[type="file"]')).toBeNull();
  });

  it('opens the chooser by Enter', async () => {
    const entry = await showMenu();
    act(() => entry.focus());
    pressEnter(entry);

    expect(opened).toHaveLength(1);
    expect(opened[0].sentBefore).toBe(0);
    await settle();
    await pick('a.pdf');
    expect(afterCommand()).toEqual([{ controlId: REQUEST_ID, files: ['a.pdf'] }]);
  });

  it('uploads files picked before the answer arrives', async () => {
    const entry = await showMenu();
    act(() => entry.click());
    await pick('a.pdf');
    expect(afterCommand()).toEqual([{ controlId: REQUEST_ID, files: ['a.pdf'] }]);
  });

  it('ends the request when the user cancels', async () => {
    const entry = await showMenu();
    act(() => entry.click());
    await settle();
    await cancel();
    expect(afterCommand()).toEqual([{ controlId: REQUEST_ID, command: 'cancel', args: {} }]);
    expect(document.querySelector('input[type="file"]')).toBeNull();
  });

  it('uploads nothing when the server refuses the command', async () => {
    answer = { success: false };
    const entry = await showMenu();
    act(() => entry.click());
    await settle();
    await pick('a.pdf');
    expect(afterCommand()).toEqual([]);
  });

  it('opens no chooser for another entry', async () => {
    answer = { success: true };
    const entry = await showMenu({});
    act(() => entry.click());
    await settle();
    expect(opened).toHaveLength(0);
  });

  it('rejects a file that is too large and ends the request', async () => {
    answer = { success: true, fileRequest: { id: REQUEST_ID, maxUploadSize: 0.5 } };
    const entry = await showMenu();
    act(() => entry.click());
    await settle();
    await pick('big.pdf');
    expect(afterCommand().map(entry => entry.command)).toEqual(['uploadRejected', 'cancel']);
    expect(afterCommand()[0].args).toEqual({ reason: 'tooLarge', fileNames: ['big.pdf'] });
  });

  it('ends the request when the upload fails', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    uploadAnswer = '';
    const entry = await showMenu();
    act(() => entry.click());
    await settle();
    await pick('a.pdf');
    expect(afterCommand().map(entry => entry.command)).toEqual([undefined, 'cancel']);
  });

  it('ends an open choice when another chooser opens', async () => {
    const entry = await showMenu();
    act(() => entry.click());
    await settle();
    act(() => entry.click());
    await settle();
    expect(opened).toHaveLength(2);
    expect(afterCommand()).toEqual([{ controlId: REQUEST_ID, command: 'cancel', args: {} }]);
  });
});

describe('an element that does not know of the upload', () => {
  it('opens the chooser when the answer asks for files', async () => {
    const entry = await showMenu({});
    act(() => entry.click());
    expect(opened).toHaveLength(0);
    await settle();
    expect(opened).toHaveLength(1);
    expect(opened[0].input.accept).toBe('.pdf');
    await pick('a.pdf');
    expect(afterCommand()).toEqual([{ controlId: REQUEST_ID, files: ['a.pdf'] }]);
  });

  it('tells the server when the browser would refuse the chooser', async () => {
    userActive = false;
    const entry = await showMenu({});
    act(() => entry.click());
    await settle();
    expect(opened).toHaveLength(0);
    expect(afterCommand()).toEqual([{ controlId: REQUEST_ID, command: 'cancel', args: { blocked: true } }]);
  });
});

describe('the other triggers', () => {
  it('open the chooser for a button of an upload command', async () => {
    await show('TLButton', { label: 'Upload', fileChooser: CHOOSER });
    act(() => document.querySelector('button')!.click());
    expect(opened).toHaveLength(1);
    expect(opened[0].sentBefore).toBe(0);
    await settle();
    await pick('a.pdf');
    expect(afterCommand()).toEqual([{ controlId: REQUEST_ID, files: ['a.pdf'] }]);
  });

  it('open the chooser for a command item of the sidebar, also within a group', async () => {
    await show('TLSidebar', {
      items: [{ id: 'g', type: 'group', label: 'Group', expanded: true,
        children: [{ id: 'up', type: 'command', label: 'Upload', fileChooser: CHOOSER }] }],
      activeItemId: '', collapsed: false, drawerOpen: false,
    });
    const item = [...document.querySelectorAll('button')].find(button => button.textContent === 'Upload')!;
    act(() => item.click());
    expect(opened).toHaveLength(1);
    expect(opened[0].sentBefore).toBe(0);
  });

  it('open the chooser of an upload button by the key of its command', async () => {
    await show('TLUploadButton', { label: 'Upload', keyGesture: 'Ctrl+U', accept: '.pdf' });
    act(() => {
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'u', ctrlKey: true, bubbles: true, cancelable: true }));
    });
    expect(opened).toHaveLength(1);
    await pick('a.pdf');
    expect(sent).toEqual([{ controlId: CONTROL_ID, files: ['a.pdf'] }]);
  });

  it('ignore the key while the upload button is disabled', async () => {
    await show('TLUploadButton', { label: 'Upload', keyGesture: 'Ctrl+U', disabled: true });
    act(() => {
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'u', ctrlKey: true, bubbles: true, cancelable: true }));
    });
    expect(opened).toHaveLength(0);
  });
});
