import { afterEach, beforeAll, describe, expect, it } from 'vitest';
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { React } from 'tl-react-bridge';
import { useRovingFocus } from './useRovingFocus';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const Items: React.FC<{ ids: string[]; selected?: string }> = ({ ids, selected }) => {
  const ref = React.useRef<HTMLDivElement>(null);
  const roving = useRovingFocus(ref, ':scope > button', ids.length, ids.indexOf(selected ?? ''));
  return (
    <div ref={ref} onFocus={roving.onFocus} onKeyDown={roving.onKeyDown}>
      {ids.map((id, index) => <button key={id} type="button" tabIndex={roving.tabIndexOf(index)}>{id}</button>)}
    </div>
  );
};

let root: Root | null = null;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
});

afterEach(() => {
  act(() => root?.unmount());
  document.body.replaceChildren();
});

function show(ids: string[], selected?: string): void {
  act(() => root!.render(<Items ids={ids} selected={selected} />));
}

const tabStop = () => document.querySelector<HTMLElement>('[tabindex="0"]')?.textContent;

describe('the tab stop after the selected item is deleted', () => {
  it.each([
    ['b', ['a', 'c', 'd'], 'c'],
    ['d', ['a', 'b', 'c'], 'c'],
  ])('is at the place of %s', (deleted, remaining, expected) => {
    root = createRoot(document.body.appendChild(document.createElement('div')));
    show(['a', 'b', 'c', 'd']);
    act(() => [...document.querySelectorAll('button')].find(button => button.textContent === deleted)!.focus());
    show(['a', 'b', 'c', 'd'], deleted);
    act(() => (document.activeElement as HTMLElement).blur());

    show(remaining);

    expect(tabStop()).toBe(expected);
  });
});
