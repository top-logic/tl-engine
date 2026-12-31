// The wire contract of TLButton and TLToggleButton, checked with their part Button drawn by the MUI
// adapter: the controls map their state to the part, the adapter draws it.

import { describe, it, expect, vi, afterEach } from 'vitest';
import React from 'react';
import { screen, cleanup, render } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ButtonDefaults, useButtonDefaults, TOOLTIP_ATTR, TOOLTIP_WHEN_ATTR, WHEN_TRUNCATED, formatGesture, register, replacePart } from 'tl-react-bridge';
import type { ButtonStateJson, ButtonDefaultsValue, TLCellProps, ToggleButtonStateJson } from 'tl-react-bridge';
import TLButton from '../../../com.top_logic.layout.react/react-src/controls/TLButton';
import TLToggleButton from '../../../com.top_logic.layout.react/react-src/controls/TLToggleButton';
import MuiButtonAdapter from './MuiButtonAdapter';
import MuiBadgeAdapter from './MuiBadgeAdapter';
import { CONTROL_ID, mountAdapter, settle } from './wire-test-support';

replacePart('Button', MuiButtonAdapter);
replacePart('Badge', MuiBadgeAdapter);

/** The only command a button sends: it was clicked (or its keyboard gesture was pressed). */
const CMD_CLICK = 'click';

/** A keyboard gesture in the notation of the server (see keyboard-dispatcher.ts). */
const GESTURE_SAVE = 'Ctrl+S';

/** An icon font image in its encoded form. */
const IMAGE_EDIT = 'css:fas fa-edit';

/** The address of a link. */
const LINK_ADDRESS = 'https://example.com/handbuch';

function mountButton(state: Partial<ButtonStateJson>, outer?: () => void) {
  return mountAdapter(TLButton, state,
    outer && state.keyGesture ? { outer: { gesture: state.keyGesture, onGesture: outer } } : {});
}

function pressCtrlS() {
  document.body.dispatchEvent(
    new KeyboardEvent('keydown', { key: 's', ctrlKey: true, bubbles: true, cancelable: true }));
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

/** The defaults of a menu around a button: every button there is an entry. */
const IN_MENU: ButtonDefaultsValue = { appearance: 'menu-item' };

function mountInContainer(state: Partial<ButtonStateJson>, buttonDefaults: ButtonDefaultsValue) {
  return mountAdapter(TLButton, state, { buttonDefaults });
}

describe('TLButton as MUI Button inside a container', () => {
  it('takes the ghost look of a toolbar or an app bar as variant text', () => {
    mountInContainer({ label: 'Neu' }, { appearance: 'ghost' });

    expect(screen.getByRole('button', { name: 'Neu' }).classList).toContain('MuiButton-text');
  });

  it('takes the secondary look of the button bar of a window as variant outlined', () => {
    mountInContainer({ label: 'Abbrechen', appearance: 'default' }, { appearance: 'secondary' });

    expect(screen.getByRole('button', { name: 'Abbrechen' }).classList).toContain('MuiButton-outlined');
  });

  it('keeps the appearance its state names over the one of the container', () => {
    mountInContainer({ label: 'Speichern', appearance: 'primary' }, { appearance: 'ghost' });

    expect(screen.getByRole('button', { name: 'Speichern' }).classList).toContain('MuiButton-contained');
  });

  it('shows itself by its icon alone in a compact toolbar', () => {
    mountInContainer({ label: 'Bearbeiten', image: IMAGE_EDIT, displayMode: 'icon-label' }, { iconOnly: true });

    const button = screen.getByRole('button', { name: 'Bearbeiten' });
    expect(button.classList).toContain('MuiIconButton-root');
    expect(button.textContent).toBe('');
  });

  it('keeps its label in a compact toolbar when it shows no icon', () => {
    mountInContainer({ label: 'Bearbeiten', image: IMAGE_EDIT }, { iconOnly: true });

    expect(screen.getByRole('button', { name: 'Bearbeiten' }).classList).toContain('MuiButton-root');
  });

  it('is an entry of a menu: an MUI list item button with the role and the roving tabindex of the menu', () => {
    mountInContainer({ label: 'Löschen', image: IMAGE_EDIT, appearance: 'primary', tone: 'danger' }, IN_MENU);

    const item = screen.getByRole('menuitem', { name: 'Löschen' });
    expect(item.id).toBe(CONTROL_ID);
    expect(item.classList).toContain('MuiListItemButton-root');
    expect(item.getAttribute('tabindex')).toBe('-1');
    expect(item.querySelector('.MuiListItemIcon-root i.fa-edit')).not.toBeNull();
    expect(screen.queryByRole('button')).toBeNull();
  });

  it('marks the active entry of a menu as current, not as pressed', () => {
    mountInContainer({ label: 'Hell', active: true }, IN_MENU);

    const item = screen.getByRole('menuitem', { name: 'Hell' });
    expect(item.getAttribute('aria-current')).toBe('true');
    expect(item.hasAttribute('aria-pressed')).toBe(false);
    expect(item.classList).toContain('Mui-selected');
  });

  it('sends click when its menu entry is chosen, nothing while disabled', async () => {
    const sent = mountInContainer({ label: 'Löschen' }, IN_MENU);

    await userEvent.click(screen.getByRole('menuitem', { name: 'Löschen' }));
    await settle();
    expect(sent.mock.calls).toEqual([[CMD_CLICK, {}]]);
    cleanup();

    const sentDisabled = mountInContainer({ label: 'Löschen', disabled: true }, IN_MENU);
    const item = screen.getByRole('menuitem', { name: 'Löschen' });
    expect(item.hasAttribute('disabled')).toBe(true);
    await userEvent.setup({ pointerEventsCheck: 0 }).click(item);
    await settle();
    expect(sentDisabled).not.toHaveBeenCalled();
  });

  it('carries no role of a menu entry outside a menu', () => {
    mountButton({ label: 'Speichern' });

    expect(screen.queryByRole('menuitem')).toBeNull();
    expect(screen.getByRole('button', { name: 'Speichern' }).getAttribute('tabindex')).not.toBe('-1');
  });
});

describe('TLButton as MUI Button', () => {
  it('renders an outlined MUI button carrying the control ID and the configured class', () => {
    mountButton({ label: 'Speichern', cssClass: 'my-class', cssClasses: 'cmd-class' });

    const button = screen.getByRole('button', { name: 'Speichern' });
    expect(button.id).toBe(CONTROL_ID);
    expect(button.classList).toContain('MuiButton-root');
    expect(button.classList).toContain('MuiButton-outlined');
    expect(button.classList).toContain('my-class');
    expect(button.classList).toContain('cmd-class');
    expect(button.getAttribute(TOOLTIP_ATTR)).toBe('text:Speichern');
    expect(button.getAttribute(TOOLTIP_WHEN_ATTR)).toBe(WHEN_TRUNCATED);
  });

  it('maps appearance and tone to variant and color', () => {
    mountButton({ label: 'Löschen', appearance: 'primary', tone: 'danger' });

    const button = screen.getByRole('button', { name: 'Löschen' });
    expect(button.classList).toContain('MuiButton-contained');
    expect(button.classList).toContain('MuiButton-colorError');
  });

  it('marks an active button as pressed', () => {
    mountButton({ label: 'Hell', active: true, appearance: 'ghost' });

    const button = screen.getByRole('button', { name: 'Hell' });
    expect(button.getAttribute('aria-pressed')).toBe('true');
    expect(button.classList).toContain('MuiButton-text');
  });

  it('renders an icon-only button as MUI IconButton named by its label', () => {
    mountButton({ label: 'Bearbeiten', image: IMAGE_EDIT, displayMode: 'icon-only' });

    const button = screen.getByRole('button', { name: 'Bearbeiten' });
    expect(button.id).toBe(CONTROL_ID);
    expect(button.classList).toContain('MuiIconButton-root');
    expect(button.querySelector('i.fa-edit')).not.toBeNull();
    expect(button.textContent).toBe('');
    // The label is always the tooltip of an icon-only button.
    expect(button.getAttribute(TOOLTIP_ATTR)).toBe('text:Bearbeiten');
    expect(button.hasAttribute(TOOLTIP_WHEN_ATTR)).toBe(false);
  });

  it('shows icon and label in display mode icon-label', () => {
    mountButton({ label: 'Bearbeiten', image: IMAGE_EDIT, displayMode: 'icon-label' });

    const button = screen.getByRole('button', { name: 'Bearbeiten' });
    expect(button.querySelector('.MuiButton-startIcon i.fa-edit')).not.toBeNull();
    expect(button.textContent).toBe('Bearbeiten');
  });

  it('renders nothing while hidden', () => {
    mountButton({ label: 'Speichern', hidden: true });

    expect(screen.queryByRole('button')).toBeNull();
  });

  it('sends exactly the command click when it is clicked', async () => {
    const sent = mountButton({ label: 'Speichern' });

    await userEvent.click(screen.getByRole('button', { name: 'Speichern' }));
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_CLICK, {}]]);
  });

  it('sends the command click when its keyboard gesture is pressed', async () => {
    const outer = vi.fn();
    const sent = mountButton({ label: 'Speichern', keyGesture: GESTURE_SAVE }, outer);

    pressCtrlS();
    await settle();

    expect(outer).not.toHaveBeenCalled();
    expect(sent.mock.calls).toEqual([[CMD_CLICK, {}]]);
  });

  it('sends nothing while disabled and lets its keyboard gesture fall through', async () => {
    const outer = vi.fn();
    const sent = mountButton({ label: 'Speichern', disabled: true, keyGesture: GESTURE_SAVE }, outer);

    pressCtrlS();
    expect(outer).toHaveBeenCalledTimes(1);

    const button = screen.getByRole('button', { name: 'Speichern' });
    expect(button).toHaveProperty('disabled', true);
    await userEvent.click(button);
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('takes the pointer while disabled to show its tooltip', () => {
    mountButton({ label: 'Speichern', disabled: true, tooltip: 'Nichts zu speichern.' });
    expect(getComputedStyle(screen.getByRole('button', { name: 'Speichern' })).pointerEvents).toBe('auto');
  });

  it('declines its keyboard gesture while hidden', async () => {
    const outer = vi.fn();
    const sent = mountButton({ label: 'Speichern', hidden: true, keyGesture: GESTURE_SAVE }, outer);

    pressCtrlS();
    await settle();

    expect(outer).toHaveBeenCalledTimes(1);
    expect(sent).not.toHaveBeenCalled();
  });

  it('navigates instead of sending a command when the server names a URL', async () => {
    const open = vi.fn();
    vi.stubGlobal('open', open);
    const sent = mountButton({ label: 'Anmelden', navigateUrl: '/sso', navigateNewWindow: true });

    await userEvent.click(screen.getByRole('button', { name: 'Anmelden' }));
    await settle();

    expect(open).toHaveBeenCalledWith('/sso', '_blank');
    expect(sent).not.toHaveBeenCalled();
  });
});

/** Mounts a toggle button, inside a container with the given defaults. */
function mountToggle(state: Partial<ToggleButtonStateJson>, buttonDefaults?: ButtonDefaultsValue) {
  return mountAdapter(TLToggleButton, state, { buttonDefaults });
}

describe('TLToggleButton as MUI ToggleButton inside a menu', () => {
  it('is a checkbox entry of the menu with the roving tabindex', () => {
    mountToggle({ label: 'Fett', active: true }, IN_MENU);

    const item = screen.getByRole('menuitemcheckbox', { name: 'Fett' });
    expect(item.id).toBe(CONTROL_ID);
    expect(item.classList).toContain('MuiListItemButton-root');
    expect(item.getAttribute('aria-checked')).toBe('true');
    expect(item.getAttribute('tabindex')).toBe('-1');
    expect(item.hasAttribute('aria-pressed')).toBe(false);
    expect(item.classList).not.toContain('Mui-selected');
  });

  it('sends click when the entry is chosen', async () => {
    const sent = mountToggle({ label: 'Fett' }, IN_MENU);

    const item = screen.getByRole('menuitemcheckbox', { name: 'Fett' });
    expect(item.getAttribute('aria-checked')).toBe('false');
    await userEvent.click(item);
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_CLICK, {}]]);
  });
});

describe('TLToggleButton as MUI ToggleButton', () => {
  it('renders an MUI toggle button, pressed while active', () => {
    mountToggle({ label: 'Fett', active: true, cssClass: 'my-class' });

    const button = screen.getByRole('button', { name: 'Fett' });
    expect(button.id).toBe(CONTROL_ID);
    expect(button.classList).toContain('MuiToggleButton-root');
    expect(button.classList).toContain('Mui-selected');
    expect(button.classList).toContain('my-class');
    expect(button.getAttribute('aria-pressed')).toBe('true');
  });

  it('is not pressed while inactive', () => {
    mountToggle({ label: 'Fett' });

    const button = screen.getByRole('button', { name: 'Fett' });
    expect(button.getAttribute('aria-pressed')).toBe('false');
    expect(button.classList).not.toContain('Mui-selected');
  });

  it('sends exactly the command click when it is clicked', async () => {
    const sent = mountToggle({ label: 'Fett', active: true });

    await userEvent.click(screen.getByRole('button', { name: 'Fett' }));
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_CLICK, {}]]);
  });

  it('renders nothing and sends nothing while hidden', async () => {
    const sent = mountToggle({ label: 'Fett', hidden: true });
    await settle();

    expect(screen.queryByRole('button')).toBeNull();
    expect(sent).not.toHaveBeenCalled();
  });
});

describe('the MUI button part', () => {
  it('hands the drawn element to the ref and passes on further attributes', () => {
    const ref = React.createRef<HTMLButtonElement>();

    render(<MuiButtonAdapter ref={ref} label="Schließen" image={IMAGE_EDIT} display="icon-only"
      appearance="ghost" small aria-describedby="hint" data-probe="p" />);

    const button = screen.getByRole('button', { name: 'Schließen' });
    expect(ref.current).toBe(button);
    expect(button.classList).toContain('MuiIconButton-sizeSmall');
    expect(button.getAttribute('aria-describedby')).toBe('hint');
    expect(button.getAttribute('data-probe')).toBe('p');
  });

  it('draws a link as an anchor opening its address in a window of its own', () => {
    const ref = React.createRef<HTMLElement>();

    render(<>
      <MuiButtonAdapter ref={ref} label="Öffnen" image={IMAGE_EDIT} display="icon-only" appearance="ghost"
        href={LINK_ADDRESS} target="_blank" />
      <MuiButtonAdapter label="Handbuch" display="label-only" appearance="link" href={LINK_ADDRESS} />
    </>);

    const iconLink = screen.getByRole('link', { name: 'Öffnen' });
    expect(iconLink.tagName).toBe('A');
    expect(ref.current).toBe(iconLink);
    expect(iconLink.classList).toContain('MuiIconButton-root');
    expect(iconLink.getAttribute('href')).toBe(LINK_ADDRESS);
    expect(iconLink.getAttribute('target')).toBe('_blank');
    expect(iconLink.getAttribute('rel')).toBe('noopener noreferrer');
    expect(iconLink.getAttribute('aria-label')).toBe('Öffnen');
    const textLink = screen.getByRole('link', { name: 'Handbuch' });
    expect(textLink.classList).toContain('MuiButton-root');
    expect(textLink.hasAttribute('target')).toBe(false);
    expect(textLink.hasAttribute('rel')).toBe(false);
  });

  it('draws a disabled link as an anchor without address', () => {
    render(<MuiButtonAdapter label="Öffnen" image={IMAGE_EDIT} display="icon-only" appearance="ghost"
      href={LINK_ADDRESS} disabled />);

    const anchor = document.querySelector('a')!;
    expect(anchor.hasAttribute('href')).toBe(false);
    expect(anchor.getAttribute('aria-disabled')).toBe('true');
    expect(anchor.getAttribute('aria-label')).toBe('Öffnen');
  });

  it('drops the press of a disabled link', () => {
    const press = vi.fn();
    render(<MuiButtonAdapter label="Öffnen" display="label-only" appearance="ghost" href={LINK_ADDRESS} disabled onClick={press} />);

    document.querySelector('a')!.click();
    expect(press).not.toHaveBeenCalled();
  });

  it('draws no TopLogic button classes', () => {
    render(<MuiButtonAdapter label="Speichern" display="label-only" appearance="primary" />);

    const button = screen.getByRole('button', { name: 'Speichern' });
    expect(button.classList).toContain('MuiButton-contained');
    expect(button.classList).not.toContain('tl-button');
  });
});

describe('radio group in a menu', () => {
  const Entry: React.FC<{ label: string; checked: boolean }> = ({ label, checked }) => {
    const defaults = useButtonDefaults();
    return (
      <MuiButtonAdapter label={label} display="label-only" appearance="menu-item" checked={checked}
        radio={defaults.radio} onClick={() => {}} />
    );
  };

  it('draws menuitemradio entries, one checked, selected look, no radio attribute, no warning', () => {
    const errors = vi.spyOn(console, 'error').mockImplementation(() => {});
    render(
      <ButtonDefaults appearance="menu-item" radio>
        <Entry label="Paragraph" checked={false} />
        <Entry label="Heading 1" checked />
        <Entry label="Heading 2" checked={false} />
      </ButtonDefaults>,
    );
    const radios = screen.getAllByRole('menuitemradio');
    expect(radios).toHaveLength(3);
    expect(radios.filter(r => r.getAttribute('aria-checked') === 'true').map(r => r.textContent)).toEqual(['Heading 1']);
    expect(radios.map(r => r.classList.contains('Mui-selected'))).toEqual([false, true, false]);
    radios.forEach(r => expect(r.hasAttribute('radio')).toBe(false));
    expect(errors).not.toHaveBeenCalled();
  });
});

describe('TLButton with a badge as MUI Button', () => {
  it('draws the count after the label, read with the label', () => {
    mountButton({ label: 'Inbox', badge: { content: '3', role: 'error' } as ButtonStateJson['badge'] });

    const button = screen.getByRole('button', { name: /^Inbox\s*3$/ });
    const marker = button.querySelector('.MuiBadge-badge')!;
    expect(marker.textContent).toBe('3');
    expect(marker.classList).toContain('MuiBadge-colorError');
  });

  it('puts the badge over the corner of the icon of an icon button and into its name', () => {
    mountButton({ label: 'Inbox', image: IMAGE_EDIT, displayMode: 'icon-only', badge: { content: '12' } as ButtonStateJson['badge'] });

    const button = screen.getByRole('button', { name: 'Inbox, 12' });
    expect(button.querySelector('.tl-icon-badge__count .MuiBadge-root')!.getAttribute('aria-hidden')).toBe('true');
  });

  it('puts the badge over the corner of the icon of a toggle showing its icon alone and into its name', () => {
    render(<MuiButtonAdapter label="Group" image={IMAGE_EDIT} display="icon-only" appearance="secondary" checked
      badge={{ content: '2', label: 'Level' }} onClick={() => {}} />);

    const button = screen.getByRole('button', { name: 'Group, Level: 2' });
    expect(button.getAttribute('aria-pressed')).toBe('true');
    expect(button.querySelector('.tl-icon-badge__count .MuiBadge-root')!.getAttribute('aria-hidden')).toBe('true');
    expect(button.querySelector('.MuiBadge-badge')!.textContent).toBe('2');
  });

  it('combines the label of a counting badge with its count in the name of an icon button', () => {
    mountButton({ label: 'Inbox', image: IMAGE_EDIT, displayMode: 'icon-only', badge: { content: '1', label: 'Open tickets' } as ButtonStateJson['badge'] });

    expect(screen.getByRole('button', { name: 'Inbox, Open tickets: 1' })).not.toBeNull();
  });

  it('reads a badge of null as none, with icon and label and with the icon alone', () => {
    mountButton({ label: 'Inbox', image: IMAGE_EDIT, displayMode: 'icon-label', badge: null as unknown as ButtonStateJson['badge'] });
    expect(screen.getByRole('button', { name: 'Inbox' }).querySelector('.MuiBadge-root')).toBeNull();
    cleanup();

    mountButton({ label: 'Inbox', image: IMAGE_EDIT, displayMode: 'icon-only', badge: null as unknown as ButtonStateJson['badge'] });
    const button = screen.getByRole('button', { name: 'Inbox' });
    expect(button.querySelector('.MuiBadge-root')).toBeNull();
    expect(button.querySelector('.tl-icon-badge')).toBeNull();
  });
});

describe('buttons in a table row (ButtonDefaults small)', () => {
  const ROW: ButtonDefaultsValue = { small: true };
  const small = () => screen.getByRole('button').classList.contains('MuiIconButton-sizeSmall');

  it('draws an icon button with an image small', () => {
    mountInContainer({ label: 'Bearbeiten', image: IMAGE_EDIT, displayMode: 'icon-only' }, ROW);
    expect(small()).toBe(true);
  });

  it('draws an icon button outside a row as it is', () => {
    mountButton({ label: 'Bearbeiten', image: IMAGE_EDIT, displayMode: 'icon-only' });
    expect(small()).toBe(false);
  });

  it('draws a button with a label as it is', () => {
    mountInContainer({ label: 'Bearbeiten', image: IMAGE_EDIT, displayMode: 'icon-label' }, ROW);
    expect(screen.getByRole('button').classList).not.toContain('MuiButton-sizeSmall');
  });

  it('draws an icon-only button without an image as a label button, not small', () => {
    mountInContainer({ label: 'Bearbeiten', displayMode: 'icon-only' }, ROW);
    expect(screen.getByRole('button').classList).not.toContain('MuiButton-sizeSmall');
    expect(screen.getByRole('button').classList).not.toContain('MuiIconButton-sizeSmall');
  });
});


describe('TLButton with a key as MUI Button', () => {
  it('ends the tooltip with the configured key and announces it', () => {
    mountButton({ label: 'Speichern', keyGesture: GESTURE_SAVE, keyHint: true });

    const button = screen.getByRole('button', { name: 'Speichern' });
    // The names of the keys are the ones the test environment answers (formatGesture).
    expect(button.getAttribute(TOOLTIP_ATTR)).toBe(`text:Speichern (${formatGesture(GESTURE_SAVE)})`);
    expect(button.hasAttribute(TOOLTIP_WHEN_ATTR)).toBe(false);
    expect(button.getAttribute('aria-keyshortcuts')).toBe('Control+S');
  });

  it('announces a key by convention but leaves it out of the tooltip', () => {
    mountButton({ label: 'OK', keyGesture: 'ENTER' });

    const button = screen.getByRole('button', { name: 'OK' });
    expect(button.getAttribute(TOOLTIP_ATTR)).toBe('text:OK');
    expect(button.getAttribute(TOOLTIP_WHEN_ATTR)).toBe(WHEN_TRUNCATED);
    expect(button.getAttribute('aria-keyshortcuts')).toBe('Enter');
  });

  it('shows the key of a menu entry at its end, not in its tooltip', () => {
    mountInContainer({ label: 'Archivieren', keyGesture: 'F8', keyHint: true }, IN_MENU);

    const entry = screen.getByRole('menuitem', { name: 'Archivieren' });
    expect(entry.textContent).toBe('ArchivierenF8');
    expect(entry.getAttribute(TOOLTIP_ATTR)).toBe('text:Archivieren');
    expect(entry.getAttribute('aria-keyshortcuts')).toBe('F8');
  });
});

describe('TLButton with a content as MUI Button', () => {
  const CONTENT = { controlId: 'content', module: 'TestContent', viewSource: '', state: {} };

  it('lays an empty button named by its label over the content', () => {
    register('TestContent', ({ controlId }: TLCellProps) => <a id={controlId} href="#x">3 / 12</a>);
    mountButton({ label: '3 / 12, M1', content: CONTENT, appearance: 'link' });

    const button = screen.getByRole('button', { name: '3 / 12, M1' });
    expect(button.classList).toContain('MuiButtonBase-root');
    expect(button.classList).not.toContain('MuiButton-root');
    expect(button.textContent).toBe('');
    expect(button.hasAttribute(TOOLTIP_ATTR)).toBe(false);
    expect(document.getElementById('content')!.closest('[inert]')).not.toBeNull();
  });

  it('gives the reason of a disabled command as tooltip', () => {
    register('TestContent', ({ controlId }: TLCellProps) => <span id={controlId}>0 / 12</span>);
    mountButton({ label: '0 / 12, M1', content: CONTENT, disabled: true, tooltip: 'No tickets' });

    const button = screen.getByRole<HTMLButtonElement>('button', { name: '0 / 12, M1' });
    expect(button.disabled).toBe(true);
    expect(button.getAttribute(TOOLTIP_ATTR)).toBe('text:No tickets');
  });
});
