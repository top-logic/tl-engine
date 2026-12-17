// The part Card drawn with Material UI: the frame of a panel drawn as a card is a MUI Card that keeps the states of the
// panel, its layout and its content.

import { describe, it, expect, vi, afterEach } from 'vitest';
import { cleanup, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { React, FILL_CLASS, register, registerPart, replacePart, useFill } from 'tl-react-bridge';
import type { TLCellProps, ChildControlJson } from 'tl-react-bridge';
import TLPanel from '../../../com.top_logic.layout.react/react-src/controls/TLPanel';
import ButtonPart from '../../../com.top_logic.layout.react/react-src/controls/button/ButtonPart';
import MuiCardAdapter from './MuiCardAdapter';
import { CONTROL_ID, childControl, mountAdapter, patchState, settle, styleRules } from './wire-test-support';

registerPart('Button', ButtonPart);
replacePart('Card', MuiCardAdapter);

/** The attribute carrying the state words of an element. */
const STATE_ATTR = 'data-tl-state';

const LABEL_MINIMIZE = 'js.panel.minimize';
const LABEL_MAXIMIZE = 'js.panel.maximize';
const LABEL_RESTORE = 'js.panel.restore';

/** The content of a panel with a state of its own, which is lost when the content is mounted anew. */
register('CardTestTyping', ({ controlId }: TLCellProps) => {
  const [text, setText] = React.useState('');
  return <input id={controlId} value={text} onChange={event => setText(event.target.value)} />;
});

/** A control that fills the height its container offers, as a table does. */
register('CardTestFilling', ({ controlId }: TLCellProps) => <div id={controlId} className={useFill(true)} />);

/** The descriptor of a control of the given module. */
function child(controlId: string, module: string): ChildControlJson {
  return { controlId, module, state: {} } as ChildControlJson;
}

async function mountPanel(state: Record<string, unknown> = {}) {
  const sent = mountAdapter(TLPanel, {
    title: 'Kontakt', appearance: 'card', expansionState: 'NORMALIZED', showMinimize: true, showMaximize: true,
    child: childControl('content', 'Inhalt'), ...state,
  });
  await settle();
  return sent;
}

function root(): HTMLElement {
  return document.getElementById(CONTROL_ID)!;
}

/** The properties the MUI styles declare for the given element. */
function declaredProperties(element: Element): Map<string, string> {
  const result = new Map<string, string>();
  for (const rule of styleRules()) {
    if (element.matches(rule.selectorText)) {
      for (const name of Array.from(rule.style)) {
        result.set(name, rule.style.getPropertyValue(name));
      }
    }
  }
  return result;
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe('a panel as MUI Card', () => {
  it('is outlined as a card', async () => {
    await mountPanel({ cssClass: 'my-card' });

    expect([...root().classList]).toEqual(expect.arrayContaining(
      ['MuiCard-root', 'MuiPaper-outlined', 'tl-panel', 'my-card']));
    expect(root().classList).not.toContain('tl-card');
    expect([...root().children].map(element => element.className)).toEqual(['tl-titlebar', 'tl-panel__body']);
    expect(document.getElementById('content')!.textContent).toBe('Inhalt');
  });

  it('is raised by a shadow instead of a border as an elevated card', async () => {
    await mountPanel({ appearance: 'elevated-card' });

    expect(root().classList).toContain('MuiPaper-elevation1');
    expect(root().classList).not.toContain('MuiPaper-outlined');
  });

  it('is no MUI Card without the appearance of a card', async () => {
    await mountPanel({ appearance: 'default' });

    expect(root().classList).not.toContain('MuiCard-root');
  });

  it('minimizes to its head and opens again', async () => {
    const sent = await mountPanel();

    await userEvent.click(screen.getByRole('button', { name: LABEL_MINIMIZE }));
    await settle();
    expect(sent).toHaveBeenCalledWith('toggleMinimize', expect.anything());
    patchState({ expansionState: 'MINIMIZED' });
    expect(root().getAttribute(STATE_ATTR)).toBe('minimized');
    expect(document.getElementById('content')).toBeNull();

    await userEvent.click(screen.getByRole('button', { name: LABEL_RESTORE }));
    await settle();
    expect(sent).toHaveBeenCalledTimes(2);
    patchState({ expansionState: 'NORMALIZED' });
    expect(root().hasAttribute(STATE_ATTR)).toBe(false);
    expect(document.getElementById('content')).not.toBeNull();
  });

  it('keeps its content mounted while it is maximized, restored and edited', async () => {
    const sent = await mountPanel({ child: child('typing', 'CardTestTyping') });
    const card = root();
    const input = document.getElementById('typing') as HTMLInputElement;
    await userEvent.type(input, 'abc');

    await userEvent.click(screen.getByRole('button', { name: LABEL_MAXIMIZE }));
    await settle();
    expect(sent).toHaveBeenCalledWith('toggleMaximize', expect.anything());
    patchState({ expansionState: 'MAXIMIZED' });
    expect(root().getAttribute(STATE_ATTR)).toBe('maximized');
    expect(root().style.width).toBe('');
    patchState({ expansionState: 'NORMALIZED' });
    patchState({ toolbar: childControl('toolbar', 'Speichern'), buttonBar: childControl('bar', 'Abbrechen') });
    patchState({ appearance: 'elevated-card' });

    expect(root()).toBe(card);
    expect(document.getElementById('typing')).toBe(input);
    expect(input.value).toBe('abc');
  });

  it('leaves place and size to the classes of the panel', async () => {
    for (const appearance of ['card', 'elevated-card']) {
      await mountPanel({ appearance });

      const declared = declaredProperties(root());
      expect(declared.get('overflow')).toBe('clip');
      for (const property of ['position', 'display', 'flex', 'min-height', 'height', 'width', 'padding', 'inset']) {
        expect([property, declared.get(property)]).toEqual([property, undefined]);
      }
      cleanup();
    }
  });

  it('fills while its content fills', async () => {
    await mountPanel({ child: child('filling', 'CardTestFilling') });
    expect(root().classList).toContain(FILL_CLASS);
    cleanup();

    await mountPanel({ child: child('filling', 'CardTestFilling'), fill: false });
    expect(root().classList).not.toContain(FILL_CLASS);
  });
});

describe('the MUI Card in an item', () => {
  /** Mounts the panel inside the given item and returns what the MUI styles declare for the card. */
  async function declaredIn(Item: React.FC<React.PropsWithChildren>): Promise<Map<string, string>> {
    const Adapter: React.FC<TLCellProps> = props => <Item><TLPanel {...props} /></Item>;
    mountAdapter(Adapter, { appearance: 'card', child: childControl('content', 'Inhalt') });
    await settle();
    return declaredProperties(root());
  }

  it.each([['tl-item'], ['tl-columns__column']])('lets the surface of a selected %s through', async itemClass => {
    const item = (selected: boolean): React.FC<React.PropsWithChildren> =>
      ({ children }) => <div className={itemClass} aria-selected={selected}>{children}</div>;

    expect((await declaredIn(item(true))).get('background')).toBe('inherit');
    cleanup();
    expect((await declaredIn(item(false))).get('background')).toBeUndefined();
  });

  it('shows the border of an interactive element while the element it opens is hovered', async () => {
    await mountPanel();

    const rule = styleRules().find(candidate => candidate.selectorText.startsWith('.tl-activatable:has('));
    expect(rule?.selectorText).toContain(':hover .');
    expect(rule?.style.getPropertyValue('border-color')).toBe('var(--tl-border-interactive)');
  });
});
