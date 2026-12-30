// The wire contract of TLBreadcrumb, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach } from 'vitest';
import { screen, cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { WAY_BACK_ATTR } from 'tl-react-bridge';
import type { BreadcrumbStateJson, DisplayClass } from 'tl-react-bridge';
import MuiBreadcrumbAdapter from './MuiBreadcrumbAdapter';
import { CONTROL_ID, mountAdapter, settle } from './wire-test-support';

/** Command jumping back to an item of the trail. */
const CMD_NAVIGATE = 'navigate';

/** Argument of {@link CMD_NAVIGATE}: the ID of the item. */
const ARG_ITEM_ID = 'itemId';

/** The name of the trail: the key, as the test stub translates each key to itself. */
const LABEL_TRAIL = 'js.breadcrumb.label';

const ITEMS: BreadcrumbStateJson.Item[] = [
  { id: 'root', label: 'Projekte' },
  { id: 'p1', label: 'Projekt 1' },
  { id: 'm1', label: 'Meilenstein 1' },
];

function mountTrail(state: Partial<BreadcrumbStateJson>, displayClass?: DisplayClass) {
  return mountAdapter(MuiBreadcrumbAdapter, { items: ITEMS, ...state }, { displayClass });
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe('TLBreadcrumb as MUI Breadcrumbs', () => {
  it('renders MUI breadcrumbs: links to the outer items, the current one as text', async () => {
    mountTrail({ cssClass: 'my-trail' });

    const nav = await screen.findByRole('navigation', { name: LABEL_TRAIL });
    expect(nav.id).toBe(CONTROL_ID);
    expect(nav.classList).toContain('MuiBreadcrumbs-root');
    expect(nav.classList).toContain('my-trail');
    expect(screen.getAllByRole('button').map(button => button.textContent)).toEqual(['Projekte', 'Projekt 1']);
    const current = screen.getByText('Meilenstein 1');
    expect(current.getAttribute('aria-current')).toBe('page');
    expect(current.closest('button')).toBeNull();
  });

  it('sends navigate with the ID of the item clicked', async () => {
    const sent = mountTrail({});

    await userEvent.click(screen.getByRole('button', { name: 'Projekt 1' }));
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_NAVIGATE, { [ARG_ITEM_ID]: 'p1' }]]);
  });

  it('sends nothing for a click on the current item', async () => {
    const sent = mountTrail({});

    await userEvent.click(screen.getByText('Meilenstein 1'));
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('keeps the current item on one line, cut off with an ellipsis as a whole', async () => {
    mountTrail({});

    const current = await screen.findByText('Meilenstein 1');
    expect(current.classList).toContain('MuiTypography-noWrap');
    expect(getComputedStyle(current).whiteSpace).toBe('nowrap');
    expect(getComputedStyle(current).textOverflow).toBe('ellipsis');
  });

  it('renders nothing while hidden', () => {
    mountTrail({ hidden: true });

    expect(document.getElementById(CONTROL_ID)).toBeNull();
  });
});

describe('TLBreadcrumb as MUI Breadcrumbs in the compact display class', () => {
  it('shows only the way back: the item before the last, led by a back glyph', () => {
    mountTrail({ cssClass: 'my-trail' }, 'compact');

    const nav = screen.getByRole('navigation', { name: LABEL_TRAIL });
    expect(nav.id).toBe(CONTROL_ID);
    expect(nav.classList).toContain('my-trail');
    const back = screen.getByRole('button', { name: 'Projekt 1' });
    expect(screen.getAllByRole('button')).toEqual([back]);
    expect(back.querySelector('.fa-chevron-left')?.getAttribute('aria-hidden')).toBe('true');
    expect(nav.textContent).toBe('Projekt 1');
    expect(nav.querySelector('.MuiBreadcrumbs-separator')).toBeNull();
  });

  it('makes the way back a touch target large and cuts its label off with an ellipsis', () => {
    mountTrail({}, 'compact');

    const back = screen.getByRole('button', { name: 'Projekt 1' });
    expect(getComputedStyle(back).minHeight).toBe('var(--tl-size-touch-target)');
    expect(getComputedStyle(back).minWidth).toBe('var(--tl-size-touch-target)');
    const label = screen.getByText('Projekt 1');
    expect(getComputedStyle(label).textOverflow).toBe('ellipsis');
    expect(getComputedStyle(label).whiteSpace).toBe('nowrap');
  });

  it('sends navigate with the ID of the item before the last', async () => {
    const sent = mountTrail({}, 'compact');

    await userEvent.click(screen.getByRole('button', { name: 'Projekt 1' }));
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_NAVIGATE, { [ARG_ITEM_ID]: 'p1' }]]);
  });

  it('shows nothing where there is no way back, and marks that for the row around it', () => {
    mountTrail({ items: ITEMS.slice(0, 1) }, 'compact');

    const trail = document.getElementById(CONTROL_ID)!;
    expect(trail.hidden).toBe(true);
    expect(trail.childNodes).toHaveLength(0);
    // The app bar gives a slot holding nothing but div elements no room.
    expect(trail.tagName).toBe('DIV');
    expect(trail.getAttribute(WAY_BACK_ATTR)).toBe('none');
  });

  it('marks the way back in every display class', () => {
    for (const displayClass of ['compact', 'regular'] as const) {
      mountTrail({}, displayClass);
      expect(document.getElementById(CONTROL_ID)!.getAttribute(WAY_BACK_ATTR)).toBe('link');
      cleanup();
    }
    mountTrail({ items: ITEMS.slice(0, 1) }, 'regular');
    expect(document.getElementById(CONTROL_ID)!.getAttribute(WAY_BACK_ATTR)).toBe('none');
  });

  it('shows every item in the regular display class', () => {
    mountTrail({}, 'regular');

    expect(screen.getAllByRole('button').map(button => button.textContent)).toEqual(['Projekte', 'Projekt 1']);
    expect(document.querySelector('.fa-chevron-left')).toBeNull();
  });
});
