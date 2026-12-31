import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('./sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from './tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLChoiceGroup from '../controls/TLChoiceGroup';
import TLOptionChips from '../controls/TLOptionChips';
import CheckboxPart from '../controls/form/CheckboxPart';
import ChipPart from '../controls/chip/ChipPart';
import ButtonPart from '../controls/button/ButtonPart';
import FieldValuePart from '../controls/form/FieldValuePart';
import { optionBlocks } from './option-groups';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const FIELD_ID = 'choice';

/** Two options in the group "Greek", one in "Latin", one in the trailing group without heading. */
const GROUPS = [{ label: 'Greek' }, { label: 'Latin' }, {}];
const OPTIONS = [
  { value: 'a', label: 'Alpha', group: 0 },
  { value: 'b', label: 'Beta', group: 0 },
  { value: 'l', label: 'Lambda', group: 1 },
  { value: 'x', label: 'Other', group: 2 },
];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Checkbox', CheckboxPart);
  registerPart('Chip', ChipPart);
  registerPart('Button', ButtonPart);
  registerPart('FieldValue', FieldValuePart);
  register('TLChoiceGroup', TLChoiceGroup);
  register('TLOptionChips', TLOptionChips);
});

afterEach(async () => {
  act(() => unmount(FIELD_ID));
  findMountPoint(FIELD_ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Mounts the given control with the given state. */
function mountField(module: string, state: Record<string, unknown>): HTMLElement {
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, FIELD_ID);
  document.body.appendChild(element);
  act(() => mount(FIELD_ID, module, { options: OPTIONS, groups: GROUPS, value: [], optionsLoaded: true, ...state },
    'w', '/ctx'));
  return document.getElementById(FIELD_ID)!;
}

/** Waits until the command channel and the translation requests are idle. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** The headings and the option texts of each block, the headings in brackets. */
function blocksOf(root: HTMLElement): string[][] {
  return [...root.querySelectorAll<HTMLElement>('.tl-option-groups__group')].map((block) => {
    const heading = block.querySelector('.tl-option-groups__label');
    const texts = [...block.querySelectorAll('.tl-choice, .tl-chip')].map((e) => e.textContent ?? '');
    return heading ? [`[${heading.textContent}]`, ...texts] : texts;
  });
}

describe('optionBlocks', () => {
  it('divides the options into the runs of their groups, the trailing group without label', () => {
    const blocks = optionBlocks(OPTIONS, GROUPS)!;
    expect(blocks.map((b) => [b.label, b.entries.map((e) => e.index)])).toEqual([
      ['Greek', [0, 1]], ['Latin', [2]], [undefined, [3]],
    ]);
  });

  it('answers null for options without groups', () => {
    expect(optionBlocks(OPTIONS, undefined)).toBeNull();
    expect(optionBlocks(OPTIONS, [])).toBeNull();
  });

  it('leaves out a group without option', () => {
    const blocks = optionBlocks(OPTIONS.filter((o) => o.group !== 0), GROUPS)!;
    expect(blocks.map((b) => b.label)).toEqual(['Latin', undefined]);
  });
});

describe('a group of radio buttons with grouped options', () => {
  it('shows the choice of no value first, then one block per group under its heading', () => {
    const root = mountField('TLChoiceGroup', {});
    expect(root.getAttribute('role')).toBe('radiogroup');
    expect(root.classList.contains('tl-option-groups')).toBe(true);
    expect(blocksOf(root)).toEqual([[''], ['[Greek]', 'Alpha', 'Beta'], ['[Latin]', 'Lambda'], ['Other']]);
    // All radios share one name: the arrow keys move through every block.
    const names = new Set([...root.querySelectorAll<HTMLInputElement>('input[type="radio"]')].map((r) => r.name));
    expect(names.size).toBe(1);
  });

  it('names each block with a heading by its heading', () => {
    const root = mountField('TLChoiceGroup', { mandatory: true });
    const named = [...root.querySelectorAll<HTMLElement>('[role="group"]')];
    expect(named.map((g) => document.getElementById(g.getAttribute('aria-labelledby')!)!.textContent))
      .toEqual(['Greek', 'Latin']);
  });

  it('lays the blocks side by side where the field is laid out horizontally, the options of a block one below the other', () => {
    const root = mountField('TLChoiceGroup', { mandatory: true, orientation: 'horizontal' });
    expect(root.classList.contains('tl-option-groups--horizontal')).toBe(true);
    for (const block of root.querySelectorAll('.tl-option-groups__group')) {
      expect(block.querySelector('.tl-choice-group--vertical')).not.toBeNull();
    }
  });

  it('shows checkboxes in the blocks of a field taking several values', () => {
    const root = mountField('TLChoiceGroup', { multiSelect: true });
    expect(root.getAttribute('role')).toBe('group');
    expect(blocksOf(root).map((b) => b.length)).toEqual([3, 2, 1]);
    expect(root.querySelectorAll('input[type="checkbox"]')).toHaveLength(4);
  });

  it('shows no blocks for options without groups', () => {
    const root = mountField('TLChoiceGroup', { groups: undefined, mandatory: true });
    expect(root.classList.contains('tl-choice-group')).toBe(true);
    expect(root.querySelector('.tl-option-groups__group')).toBeNull();
  });
});

describe('chips with grouped options', () => {
  it('shows one chip group per group under its heading', () => {
    const root = mountField('TLOptionChips', { multiSelect: true });
    expect(root.classList.contains('tl-option-groups')).toBe(true);
    expect(root.querySelectorAll('.tl-option-groups__group > .tl-chip-group')).toHaveLength(3);
    expect(blocksOf(root)).toEqual([['[Greek]', 'Alpha', 'Beta'], ['[Latin]', 'Lambda'], ['Other']]);
  });

  it('shows a single chip group for options without groups', () => {
    const root = mountField('TLOptionChips', { groups: undefined });
    expect(root.classList.contains('tl-chip-group')).toBe(true);
    expect(root.querySelector('.tl-option-groups__group')).toBeNull();
  });
});

describe('the read-only values of grouped options', () => {
  /** Lambda and Alpha chosen: Alpha in the group "Greek" (index 0), Lambda in "Latin" (1), Other without group (2). */
  const VALUE_STATE = {
    editable: false,
    value: [
      { value: 'l', label: 'Lambda', group: 1 },
      { value: 'x', label: 'Other', group: 2 },
      { value: 'a', label: 'Alpha', group: 0, link: true },
      { value: 'b', label: 'Beta', group: 0 },
    ],
    groups: GROUPS,
  };

  /** The texts of the children of the list of values, in order. */
  function parts(root: HTMLElement): string[] {
    return [...root.children].map((e) => e.textContent ?? '');
  }

  it('stand group by group, each after its heading, the values without group last', () => {
    const root = mountField('TLOptionChips', VALUE_STATE);
    expect(root.classList.contains('tl-select__values')).toBe(true);
    expect(parts(root)).toEqual(['Greek: Alpha', ', ', 'Beta', '; ', 'Latin: Lambda', '; ', 'Other']);
    expect([...root.querySelectorAll('.tl-select__values-heading')].map((e) => e.textContent))
      .toEqual(['Greek: ', 'Latin: ']);
    expect(root.querySelectorAll('.tl-select__values-break')).toHaveLength(2);
  });

  it('keep each heading together with the first value of its group', () => {
    const root = mountField('TLOptionChips', VALUE_STATE);
    const leads = [...root.querySelectorAll(':scope > .tl-select__values-lead')];
    expect(leads.map((lead) => [...lead.children].map((e) => e.textContent))).toEqual([
      ['Greek: ', 'Alpha'],
      ['Latin: ', 'Lambda'],
    ]);
    expect(leads[0].firstElementChild!.classList.contains('tl-select__values-heading')).toBe(true);
  });

  it('keep their links', () => {
    const root = mountField('TLChoiceGroup', VALUE_STATE);
    const links = [...root.querySelectorAll('a, button, [role="link"]')].map((e) => e.textContent);
    expect(links).toEqual(['Alpha']);
  });

  it('stand as they are without groups', () => {
    const root = mountField('TLChoiceGroup', { ...VALUE_STATE, groups: undefined });
    expect(root.querySelector('.tl-select__values-heading')).toBeNull();
    expect(parts(root)).toEqual(['Lambda', ', ', 'Other', ', ', 'Alpha', ', ', 'Beta']);
  });
});
