// The wire contract of TLAppBar, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach } from 'vitest';
import { screen, cleanup } from '@testing-library/react';
import React from 'react';
import { register, replacePart, useButtonDefaults, TOOLTIP_ATTR } from 'tl-react-bridge';
import type { TLCellProps, ChildControlJson, AppBarStateJson, ButtonStateJson, DisplayClass } from 'tl-react-bridge';
import TLButton from '../../../com.top_logic.layout.react/react-src/controls/TLButton';
import MuiAppBarAdapter from './MuiAppBarAdapter';
import MuiButtonAdapter from './MuiButtonAdapter';
import { CONTROL_ID, childControl, mountAdapter } from './wire-test-support';


/** The component name of a stand-in showing the appearance its container gives its buttons. */
const DEFAULTS_PROBE = 'MuiButtonDefaultsProbeAppBar';

register(DEFAULTS_PROBE, ({ controlId }: TLCellProps) => <span id={controlId}>{useButtonDefaults().appearance}</span>);

/** A control showing the appearance its container gives its buttons. */
function defaultsProbe(controlId: string): ChildControlJson {
  return { controlId, module: DEFAULTS_PROBE, state: {} } as ChildControlJson;
}

replacePart('Button', MuiButtonAdapter);
register('TLButton', TLButton);

/** An icon font image in its encoded form. */
const IMAGE_HELP = 'css:bi bi-question-circle';

/** A button of the bar. */
function button(controlId: string, state: Partial<ButtonStateJson>): ChildControlJson {
  return { controlId, module: 'TLButton', state } as ChildControlJson;
}

/** The component name of a stand-in for the content of a menu trigger: an icon and a text marked as its label. */
const LABELED_CONTENT = 'MuiAppBarLabeledContent';

/** The component name of a stand-in for the content of a menu trigger without an icon. */
const LABEL_ALONE = 'MuiAppBarLabelAlone';

register(LABELED_CONTENT, ({ controlId }: TLCellProps) => (
  <button type="button" id={controlId}><i aria-hidden="true" /><span className="tl-button__label">Konto</span></button>
));
register(LABEL_ALONE, ({ controlId }: TLCellProps) => (
  <button type="button" id={controlId}><span className="tl-button__label">Konto</span></button>
));

function mountBar(state: Partial<AppBarStateJson>, displayClass?: DisplayClass) {
  return mountAdapter(MuiAppBarAdapter, { title: 'Demo', ...state }, { displayClass });
}

function root(): HTMLElement {
  return document.getElementById(CONTROL_ID)!;
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe('TLAppBar as MUI AppBar', () => {
  it('gives the buttons of its actions the ghost look, as TLAppBar does', () => {
    mountBar({ actions: defaultsProbe('toolbar'), trailing: defaultsProbe('user') });

    expect(document.getElementById('toolbar')!.textContent).toBe('ghost');
    expect(document.getElementById('user')!.textContent).toBe('');
  });

  it('renders a flat static MUI app bar of the neutral color with its title', () => {
    mountBar({ cssClass: 'my-bar' });

    const bar = root();
    expect(bar.classList).toContain('MuiAppBar-root');
    expect(bar.classList).toContain('MuiAppBar-positionStatic');
    expect(bar.classList).toContain('MuiAppBar-colorDefault');
    expect(bar.classList).toContain('MuiPaper-elevation0');
    expect(bar.classList).toContain('my-bar');
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Demo');
  });

  it('raises an elevated bar', () => {
    mountBar({ variant: 'elevated' });

    expect(root().classList).toContain('MuiPaper-elevation4');
  });

  it('renders leading, children, actions and trailing in their slots, in this order', () => {
    mountBar({
      leading: childControl('menu', 'Menü'),
      children: [childControl('search', 'Suche')],
      actions: childControl('toolbar', 'Befehle'),
      trailing: childControl('user', 'Benutzer'),
    });

    const toolbar = root().querySelector('.MuiToolbar-root')!;
    const slots = Array.from(toolbar.children).map(slot => slot.getAttribute('data-slot'));
    expect(slots[0]).toBe('leading');
    expect(slots[2]).toBe('children');
    expect(slots[3]).toBe('actions');
    expect(slots[4]).toBe('trailing');
    expect(toolbar.querySelector('[data-slot="leading"] > #menu')).not.toBeNull();
    expect(toolbar.querySelector('[data-slot="children"] > #search')).not.toBeNull();
    expect(toolbar.querySelector('[data-slot="actions"] > #toolbar')).not.toBeNull();
    expect(toolbar.querySelector('[data-slot="trailing"] > #user')).not.toBeNull();
  });

  it('renders no slot for a part the state does not have', () => {
    mountBar({});

    const toolbar = root().querySelector('.MuiToolbar-root')!;
    expect(toolbar.children).toHaveLength(1);
  });

  it('renders nothing while hidden', () => {
    mountBar({ hidden: true });

    expect(document.getElementById(CONTROL_ID)).toBeNull();
  });
});

describe('The end of the MUI app bar by display class', () => {
  const HELP = button('help', { label: 'Hilfe', image: IMAGE_HELP, displayMode: 'icon-label' });

  it('shows a button with an icon as icon button in the compact display class, named by its label, with a tooltip', () => {
    mountBar({ trailing: HELP }, 'compact');

    const help = screen.getByRole('button', { name: 'Hilfe' });
    expect(help.classList).toContain('MuiIconButton-root');
    expect(help.textContent).toBe('');
    expect(help.getAttribute(TOOLTIP_ATTR)).toBe('text:Hilfe');
  });

  it('shows the label of that button in the regular display class', () => {
    mountBar({ trailing: HELP }, 'regular');

    expect(screen.getByRole('button', { name: 'Hilfe' }).textContent).toBe('Hilfe');
  });

  it('keeps the label of a button without an icon in the compact display class', () => {
    mountBar({ trailing: button('login', { label: 'Anmelden' }) }, 'compact');

    expect(screen.getByRole('button', { name: 'Anmelden' }).textContent).toBe('Anmelden');
  });

  it('leaves the buttons of the other areas to their containers', () => {
    mountBar({ children: [HELP] }, 'compact');

    expect(screen.getByRole('button', { name: 'Hilfe' }).textContent).toBe('Hilfe');
  });

  it('hides the label beside the icon of a menu trigger visually in the compact display class only', () => {
    const trailing = { controlId: 'account', module: LABELED_CONTENT, state: {} } as ChildControlJson;
    mountBar({ trailing }, 'compact');
    expect(getComputedStyle(screen.getByText('Konto')).position).toBe('absolute');
    expect(getComputedStyle(screen.getByText('Konto')).width).toBe('1px');
    expect(screen.getByRole('button', { name: 'Konto' }).id).toBe('account');
    cleanup();

    mountBar({ trailing }, 'regular');
    expect(getComputedStyle(screen.getByText('Konto')).position).not.toBe('absolute');
  });

  it('keeps the label of a menu trigger without an icon', () => {
    mountBar({ trailing: { controlId: 'account', module: LABEL_ALONE, state: {} } as ChildControlJson }, 'compact');

    expect(getComputedStyle(screen.getByText('Konto')).position).not.toBe('absolute');
  });

  it('lets the title give way before the children in the compact display class', () => {
    mountBar({}, 'compact');
    expect(getComputedStyle(screen.getByRole('heading', { level: 1 })).flexShrink).toBe('1000');
    cleanup();

    mountBar({}, 'regular');
    expect(getComputedStyle(screen.getByRole('heading', { level: 1 })).flexShrink).toBe('1');
  });
});
