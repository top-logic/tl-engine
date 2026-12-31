import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { activeShortcuts, initKeyboardDispatcher, pageScope } from '../bridge/keyboard-dispatcher';
import { React, ButtonDefaults, register, registerPart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLButton from './TLButton';
import TLAudioPlayer from './TLAudioPlayer';
import TLMenu from './TLMenu';
import TLUploadButton from './TLUploadButton';
import ButtonPart from './button/ButtonPart';
import MenuTriggerPart from './button/MenuTriggerPart';
import BadgePart from './chip/BadgePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'button';

const LABEL = 'Save';

/** The commands sent so far, by name. */
let sent: string[] = [];

/** The answers of the commands sent so far, in order, to be released by the test. */
let answers: Array<() => void> = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Button', ButtonPart);
  registerPart('Badge', BadgePart);
  register('TLButton', TLButton);
  register('TLMenu', TLMenu);
  register('TLUploadButton', TLUploadButton);
  register('RowTrigger', ({ controlId }: TLCellProps) => (
    <ButtonDefaults small><MenuTriggerPart id={controlId} appearance="ghost" expanded={false} label={LABEL} icon={ICON} /></ButtonDefaults>
  ));
  register('HoverTrigger', ({ controlId }: TLCellProps) => (
    <MenuTriggerPart id={controlId} appearance="ghost" expanded={false} label={LABEL} icon={ICON} data-tl-trigger="hover" />
  ));
  register('RowButton', (props: TLCellProps) => <ButtonDefaults small><TLButton {...props} /></ButtonDefaults>);
  register('RowPlayer', (props: TLCellProps) => <ButtonDefaults small><TLAudioPlayer {...props} /></ButtonDefaults>);
});

afterEach(async () => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  for (const release of answers) release();
  await settle();
  vi.unstubAllGlobals();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

/** Mounts a button whose commands wait for their answer until the test releases it. */
function mountButton(state: Record<string, unknown> = {}, component = 'TLButton'): void {
  sent = [];
  answers = [];
  vi.stubGlobal('fetch', vi.fn((url: string, init?: RequestInit) => {
    if (url.includes('react-api/i18n')) {
      // Translations requested before the mount are sent once the mount makes the context path known.
      return Promise.resolve(new Response('{}', { status: 200 }));
    }
    const { controlId, command } = JSON.parse(String(init?.body ?? '{}'));
    if (controlId === '') {
      // The page reports its display class with the first mount.
      return Promise.resolve(new Response('{"success":true}', { status: 200 }));
    }
    sent.push(command);
    return new Promise<Response>((resolve) => {
      answers.push(() => resolve(new Response('{"success":true}', { status: 200 })));
    });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, component, { label: LABEL, ...state }, 'w', '/ctx'));
}

/** Waits until the command channel has handed all queued commands to fetch, and their answers back. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

function button(): HTMLButtonElement {
  return document.getElementById(ROOT_ID) as HTMLButtonElement;
}

describe('TLButton', () => {
  it('ignores a second click while the command of the first awaits its answer', async () => {
    mountButton();

    act(() => button().click());
    act(() => button().click());
    await settle();
    expect(sent).toEqual(['click']);

    // The second click left nothing queued behind the first.
    answers[0]();
    await settle();
    expect(sent).toEqual(['click']);

    act(() => button().click());
    await settle();
    expect(sent).toEqual(['click', 'click']);
  });
});

/** The control offering the command of the button at a second place. */
const SECOND_ID = 'second';

/** The ID both places publish for the one command. */
const COMMAND_ID = 'command-1';

/** Mounts the control offering a command at a second place, beside the one of {@link mountButton}. */
function mountSecond(state: Record<string, unknown>, component = 'TLButton'): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, SECOND_ID);
  document.body.appendChild(element);
  act(() => mount(SECOND_ID, component, state, 'w', '/ctx'));
}

function press(key: string): void {
  act(() => {
    document.body.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
  });
}

describe('a command offered at two places', () => {
  afterEach(() => {
    act(() => unmount(SECOND_ID));
    findMountPoint(SECOND_ID)?.remove();
  });

  it('runs once when both buttons are pressed, and again after it has finished', async () => {
    mountButton({ commandId: COMMAND_ID });
    mountSecond({ label: 'Second', commandId: COMMAND_ID });
    const second = document.getElementById(SECOND_ID) as HTMLButtonElement;

    act(() => button().click());
    act(() => second.click());
    await settle();
    answers[0]();
    await settle();
    expect(sent).toEqual(['click']);

    act(() => second.click());
    await settle();
    expect(sent).toEqual(['click', 'click']);
  });

  it('runs once when a button is pressed and then the key of the other', async () => {
    initKeyboardDispatcher();
    mountButton({ commandId: COMMAND_ID });
    mountSecond({ label: 'Second', commandId: COMMAND_ID, keyGesture: 'F4' });

    act(() => button().click());
    press('F4');
    await settle();
    answers[0]();
    await settle();
    expect(sent).toEqual(['click']);

    press('F4');
    await settle();
    expect(sent).toEqual(['click', 'click']);
  });

  it('runs once when a button is pressed and then its entry in a menu', async () => {
    mountButton({ commandId: COMMAND_ID });
    mountSecond({
      open: true, anchorX: 0, anchorY: 0,
      items: [
        { type: 'item', id: '0:0', label: 'Same', commandId: COMMAND_ID },
        { type: 'item', id: '0:1', label: 'Other', commandId: 'command-2' },
      ],
    }, 'TLMenu');
    const entry = (label: string) => [...document.querySelectorAll<HTMLElement>('[role="menuitem"]')]
      .find(element => element.textContent!.includes(label))!;

    act(() => button().click());
    act(() => entry('Same').click());
    await settle();
    answers[0]();
    await settle();
    expect(sent).toEqual(['click']);

    act(() => entry('Other').click());
    await settle();
    expect(sent).toEqual(['click', 'selectItem']);
  });

  it('opens no file chooser while it runs from the other button', async () => {
    mountButton({ commandId: COMMAND_ID });
    mountSecond({ label: 'Upload', commandId: COMMAND_ID }, 'TLUploadButton');
    const opened = vi.fn();
    const root = findMountPoint(SECOND_ID)!;
    root.querySelector<HTMLInputElement>('input[type="file"]')!.click = opened;

    act(() => button().click());
    act(() => root.querySelector('button')!.click());
    await settle();
    expect(opened).not.toHaveBeenCalled();

    answers[0]();
    await settle();
    act(() => root.querySelector('button')!.click());
    expect(opened).toHaveBeenCalledTimes(1);
  });

  it('leaves other commands alone', async () => {
    mountButton({ commandId: COMMAND_ID });
    mountSecond({ label: 'Other', commandId: 'command-2' });

    act(() => button().click());
    act(() => (document.getElementById(SECOND_ID) as HTMLButtonElement).click());
    await settle();
    answers[0]();
    await settle();
    expect(sent).toEqual(['click', 'click']);
  });
});

/** The keys of the page as the overview of the keyboard shortcuts lists them. */
function pageShortcuts(): string[] {
  const page = activeShortcuts().find(group => group.scope === pageScope());
  return page ? page.shortcuts.map(shortcut => `${shortcut.gestures.join(',')}=${shortcut.label}`) : [];
}

describe('TLButton with a key', () => {
  it('names its key in the overview of the keyboard shortcuts by its label', () => {
    mountButton({ keyGesture: 'F2' });
    expect(pageShortcuts()).toEqual(['F2=Save']);
  });

  it('names its key by its tooltip when it has no label', () => {
    mountButton({ keyGesture: 'F2', label: '', tooltip: 'Edit' });
    expect(pageShortcuts()).toEqual(['F2=Edit']);
  });

  it('leaves its key out of the overview while disabled or hidden', () => {
    mountButton({ keyGesture: 'F2', disabled: true });
    expect(pageShortcuts()).toEqual([]);
    act(() => unmount(ROOT_ID));
    findMountPoint(ROOT_ID)?.remove();

    mountButton({ keyGesture: 'F2', hidden: true });
    expect(pageShortcuts()).toEqual([]);
  });
});

/** The icon of the buttons carrying a badge. */
const ICON = 'css:bi bi-inbox';

describe('TLButton as a toggle', () => {
  it('reports whether it is pressed, also while it is not', () => {
    mountButton({ toggle: true });
    expect(button().getAttribute('aria-pressed')).toBe('false');
  });

  it('reports pressed while active', () => {
    mountButton({ toggle: true, active: true });
    expect(button().getAttribute('aria-pressed')).toBe('true');
  });

  it('is no toggle without the flag: not pressed is not reported', () => {
    mountButton({});
    expect(button().getAttribute('aria-pressed')).toBeNull();
  });
});

describe('TLButton with a badge', () => {
  function badge(): HTMLElement {
    return button().querySelector('.tl-badge') as HTMLElement;
  }

  it('draws the count after the label, as text of the button in the role of the badge', () => {
    mountButton({ badge: { content: '3', role: 'error' } });

    expect(badge().textContent).toBe('3');
    expect(badge().getAttribute('data-tl-role')).toBe('error');
    expect(badge().getAttribute('role')).toBeNull();
    // The accessible name of a button showing its label is its text: the label and the count.
    expect(button().getAttribute('aria-label')).toBeNull();
    expect(button().textContent).toBe(LABEL + ' 3');
  });

  it('draws the brand without a role attribute', () => {
    mountButton({ badge: { content: '99+' } });

    expect(badge().textContent).toBe('99+');
    expect(badge().hasAttribute('data-tl-role')).toBe(false);
  });

  it('draws a dot as an image named by the label of the badge', () => {
    mountButton({ badge: { dot: true, role: 'warning', label: 'New entries' } });

    expect(badge().classList).toContain('tl-badge--dot');
    expect(badge().textContent).toBe('');
    expect(badge().getAttribute('data-tl-role')).toBe('warning');
    expect(badge().getAttribute('role')).toBe('img');
    expect(badge().getAttribute('aria-label')).toBe('New entries');
  });

  it('puts the badge over the corner of the icon of a button showing its icon alone, and into its name', () => {
    mountButton({ image: ICON, displayMode: 'icon-only', badge: { content: '12' } });

    expect(badge().parentElement!.classList).toContain('tl-icon-badge__count');
    // The button names the count; the badge over the icon is not read a second time.
    expect(badge().getAttribute('aria-hidden')).toBe('true');
    expect(badge().hasAttribute('role')).toBe(false);
    expect(button().getAttribute('aria-label')).toBe(LABEL + ', 12');
  });

  it('combines the label of a counting badge with its count, never replacing it', () => {
    mountButton({ image: ICON, displayMode: 'icon-only', badge: { content: '1', label: 'Open tickets' } });

    expect(button().getAttribute('aria-label')).toBe(LABEL + ', Open tickets: 1');
  });

  it('names a button with icon and label by both, as its aria-label replaces the text', () => {
    mountButton({ image: ICON, displayMode: 'icon-label', badge: { content: '5', label: 'new' } });

    expect(button().getAttribute('aria-label')).toBe(LABEL + ', new: 5');
    expect(badge().textContent).toBe('5');
  });

  it('reads a counting badge with a label beside a visible label as an image of label and count', () => {
    mountButton({ badge: { content: '5', label: 'new' } });

    expect(badge().getAttribute('role')).toBe('img');
    expect(badge().getAttribute('aria-label')).toBe('new: 5');
  });

  it('draws no badge without one', () => {
    mountButton();

    expect(badge()).toBeNull();
  });

  it('reads a badge of null as none, at a button with icon and label and at one showing its icon alone', () => {
    mountButton({ image: ICON, displayMode: 'icon-label', badge: null });
    expect(badge()).toBeNull();
    expect(button().getAttribute('aria-label')).toBe(LABEL);
    act(() => unmount(ROOT_ID));
    findMountPoint(ROOT_ID)?.remove();

    mountButton({ image: ICON, displayMode: 'icon-only', badge: null });
    expect(badge()).toBeNull();
    expect(button().querySelector('.tl-icon-badge')).toBeNull();
    expect(button().getAttribute('aria-label')).toBe(LABEL);
  });
});

describe('TLButton in a table row (ButtonDefaults small)', () => {
  const small = () => button().classList.contains('tl-button--sm');

  it('draws an icon button with an image small', () => {
    mountButton({ image: ICON, displayMode: 'icon-only' }, 'RowButton');
    expect(small()).toBe(true);
  });

  it('draws a button with a label as it is', () => {
    mountButton({ image: ICON, displayMode: 'icon-label' }, 'RowButton');
    expect(small()).toBe(false);
  });

  it('draws an icon-only button without an image as a label button, not small', () => {
    mountButton({ displayMode: 'icon-only' }, 'RowButton');
    expect(small()).toBe(false);
  });

  it('draws an icon button outside a row as it is', () => {
    mountButton({ image: ICON, displayMode: 'icon-only' });
    expect(small()).toBe(false);
  });

  it('draws the icon trigger of a menu or popover small, too', () => {
    mountButton({}, 'RowTrigger');
    expect(small()).toBe(true);
  });

  it('keeps a media button at its size: it is the exception that needs a surface', () => {
    mountButton({}, 'RowPlayer');
    const play = document.querySelector<HTMLButtonElement>('.tl-button--icon');
    expect(play).not.toBeNull();
    expect(play!.classList.contains('tl-button--sm')).toBe(false);
  });

  it('names an icon trigger by its label and shows the label as tooltip, except on a trigger opening on hover', () => {
    mountButton({}, 'RowTrigger');
    expect(button().hasAttribute('data-tooltip')).toBe(true);
    act(() => unmount(ROOT_ID));
    findMountPoint(ROOT_ID)?.remove();

    mountButton({}, 'HoverTrigger');
    expect(button().getAttribute('aria-label')).toBe(LABEL);
    expect(button().hasAttribute('data-tooltip')).toBe(false);
  });
});

describe('TLButton with a content', () => {
  const CONTENT = { controlId: 'content', module: 'TestContent', state: {} };

  beforeAll(() => {
    register('TestContent', ({ controlId }: TLCellProps) => <a id={controlId} href="#x">3 / 12</a>);
  });

  function cover(): HTMLElement {
    return document.querySelector<HTMLElement>('.tl-button-cover')!;
  }

  it('shows the content beside an empty button named by its label', () => {
    mountButton({ content: CONTENT, appearance: 'link' });

    expect(document.getElementById('content')!.textContent).toBe('3 / 12');
    expect(button().tagName).toBe('BUTTON');
    expect(button().childElementCount).toBe(0);
    expect(button().getAttribute('aria-label')).toBe(LABEL);
    // A link must not stand in a button, and must take neither focus nor press itself.
    expect(button().contains(document.getElementById('content'))).toBe(false);
    expect(document.getElementById('content')!.closest('[inert]')).not.toBeNull();
    expect(button().closest('[inert]')).toBeNull();
  });

  it('leaves the tooltip to its surroundings unless it has one of its own', () => {
    mountButton({ content: CONTENT });
    expect(button().hasAttribute('data-tooltip')).toBe(false);
    act(() => unmount(ROOT_ID));
    findMountPoint(ROOT_ID)?.remove();

    mountButton({ content: CONTENT, tooltip: 'No tickets', disabled: true });
    expect(button().getAttribute('data-tooltip')).toBe('text:No tickets');
    expect(button().disabled).toBe(true);
    expect(cover().getAttribute('data-tl-state')).toBe('disabled');
  });

  it('runs its command once for a double click', async () => {
    mountButton({ content: CONTENT });

    act(() => { button().dispatchEvent(new MouseEvent('click', { bubbles: true, detail: 1 })); });
    await settle();
    answers.splice(0).forEach((release) => release());
    await settle();
    act(() => { button().dispatchEvent(new MouseEvent('click', { bubbles: true, detail: 2 })); });
    await settle();
    expect(sent).toEqual(['click']);
  });

  it('shows nothing while hidden', () => {
    mountButton({ content: CONTENT, hidden: true });
    expect(cover()).toBeNull();
  });
});
