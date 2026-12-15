import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import React, { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';

// The TopLogic drawing of the part Listbox: an entry is its label, or its icon, label and description.

vi.mock('../../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import '../../bridge/tl-react-bridge';
import type { ListboxEntry } from 'tl-react-bridge';
import ListboxPart from './ListboxPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

let container: HTMLDivElement;
let root: Root;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
});

/** Draws the list with the given entries, at an anchor of its own. */
function draw(entries: ListboxEntry[]): void {
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
  act(() => root.render(<ListboxPart id="list" anchor={container} entries={entries} activeIndex={0} onPick={() => {}} />));
}

function option(id: string): HTMLElement {
  return document.getElementById(id)!;
}

describe('an entry of the list', () => {
  it('is its label alone without icon and description', () => {
    draw([{ id: 'plain', label: 'Plain' }]);

    const plain = option('plain');
    expect(plain.innerHTML).toBe('Plain');
    expect(plain.getAttribute('role')).toBe('option');
    expect(plain.hasAttribute('aria-describedby')).toBe(false);
  });

  it('draws its icon before the label, hidden from assistive technology', () => {
    draw([{ id: 'icon', label: 'With icon', icon: <svg data-icon="doc" /> }]);

    expect(option('icon').innerHTML).toBe(
      '<span class="tl-select__option-icon tl-icon-sm" aria-hidden="true"><svg data-icon="doc"></svg></span>With icon');
  });

  it('draws its description as a second line, which describes the entry and is no part of its name', () => {
    draw([{ id: 'described', label: 'Concept.docx', description: 'Documents' }]);

    const described = option('described');
    expect(described.innerHTML).toBe('<span class="tl-select__option-text">'
      + '<span class="tl-select__option-label">Concept.docx</span>'
      + '<span class="tl-select__option-description tl-type-label" id="described-description" aria-hidden="true">Documents</span>'
      + '</span>');
    expect(described.getAttribute('aria-describedby')).toBe('described-description');
  });
});
