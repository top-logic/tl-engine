import React, { act, useRef } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { initFocusTrap } from './focus-trap';
import { addBinding, initKeyboardDispatcher, pageScope } from './keyboard-dispatcher';
import { KeyboardScopeProvider, useFocusTrap } from './tl-react-bridge';

/**
 * A surface that becomes modal while it is open, as a dock that fills the window when the device is turned.
 */
function Surface({ id, modal, beneath }: { id: string; modal: boolean; beneath?: boolean }) {
  const ref = useRef<HTMLDivElement>(null);
  useFocusTrap(modal, ref, 'container', { beneath });
  return <KeyboardScopeProvider modal={modal}><div id={id} ref={ref} tabIndex={-1} /></KeyboardScopeProvider>;
}

let host: HTMLElement;
let root: Root;

beforeEach(() => {
  initFocusTrap();
  initKeyboardDispatcher();
  host = document.createElement('div');
  document.body.append(host);
  root = createRoot(host);
});

afterEach(() => {
  act(() => root.unmount());
  host.remove();
});

const show = (surfaces: React.ReactNode) => act(() => root.render(surfaces));
const byId = (id: string) => document.getElementById(id)!;

describe('a surface that becomes modal while it is open', () => {
  it('keeps the keys from the page behind only while it is modal', () => {
    const onPage = vi.fn(() => true);
    const remove = addBinding(pageScope(), 'F9', onPage);
    const press = () => act(() => {
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'F9', bubbles: true, cancelable: true }));
    });
    show(<Surface id="dock" modal={false} />);
    press();
    expect(onPage).toHaveBeenCalledTimes(1);
    show(<Surface id="dock" modal={true} />);
    press();
    expect(onPage).toHaveBeenCalledTimes(1);
    show(<Surface id="dock" modal={false} />);
    press();
    expect(onPage).toHaveBeenCalledTimes(2);
    remove();
  });

  it('leaves the focus in the dialog open above it', () => {
    show(<><Surface id="dock" modal={false} beneath /><Surface key="dialog" id="dialog" modal={true} /></>);
    expect(document.activeElement).toBe(byId('dialog'));

    show(<><Surface id="dock" modal={true} beneath /><Surface key="dialog" id="dialog" modal={true} /></>);
    expect(document.activeElement).toBe(byId('dialog'));
    act(() => byId('dock').focus());
    expect(document.activeElement).toBe(byId('dialog'));

    show(<Surface id="dock" modal={true} beneath />);
    act(() => byId('dock').focus());
    expect(document.activeElement).toBe(byId('dock'));
  });
});
