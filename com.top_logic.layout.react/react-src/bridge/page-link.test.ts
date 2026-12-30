// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { followedPageLink } from './page-link';

const ORIGIN = window.location.origin;

beforeEach(() => {
  document.body.dataset.contextPath = '/demo';
  window.history.replaceState(null, '', '/demo/view/orders?tab=open');
});

afterEach(() => {
  document.body.replaceChildren();
  delete document.body.dataset.contextPath;
  window.history.replaceState(null, '', '/');
});

/** What a click on the text inside a link with the given attributes is taken for. */
function click(attributes: Record<string, string>, init: MouseEventInit = {}, handled = false): string | null {
  const link = document.createElement('a');
  for (const [name, value] of Object.entries(attributes)) link.setAttribute(name, value);
  const text = link.appendChild(document.createElement('b'));
  document.body.append(link);
  if (handled) link.addEventListener('click', event => event.preventDefault());
  let followed: string | null = null;
  const listener = (event: MouseEvent) => {
    followed = followedPageLink(event);
    event.preventDefault();
  };
  document.body.addEventListener('click', listener);
  text.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, ...init }));
  document.body.removeEventListener('click', listener);
  return followed;
}

describe('followedPageLink', () => {
  it('names the page of the application the link leads to', () => {
    expect(click({ href: '/demo/view/customers/7' })).toBe(ORIGIN + '/demo/view/customers/7');
    expect(click({ href: 'customers' })).toBe(ORIGIN + '/demo/view/customers');
    expect(click({ href: ORIGIN + '/demo/view/customers#notes', target: '_self' }))
      .toBe(ORIGIN + '/demo/view/customers#notes');
    expect(click({ href: '/demo/view/orders?tab=closed' })).toBe(ORIGIN + '/demo/view/orders?tab=closed');
    expect(click({ href: '/demo/' })).toBe(ORIGIN + '/demo/');
    expect(click({ href: '/demo/view' })).toBe(ORIGIN + '/demo/view');
  });

  it('ignores a link to another site or another application', () => {
    expect(click({ href: 'https://example.com/demo/view/customers' })).toBeNull();
    expect(click({ href: '/other/view/customers' })).toBeNull();
    expect(click({ href: '/demo-two/view/customers' })).toBeNull();
    expect(click({ href: 'mailto:somebody@example.com' })).toBeNull();
  });

  it('ignores a file and data of the application', () => {
    expect(click({ href: '/demo/react-api/data?key=image' })).toBeNull();
    expect(click({ href: '/demo/view/report', download: '' })).toBeNull();
  });

  it('ignores a click that opens a window or a tab', () => {
    const href = '/demo/view/customers';
    expect(click({ href, target: '_blank' })).toBeNull();
    for (const init of [{ ctrlKey: true }, { metaKey: true }, { shiftKey: true }, { altKey: true }, { button: 1 }]) {
      expect(click({ href }, init)).toBeNull();
    }
  });

  it('ignores a jump within the page displayed', () => {
    expect(click({ href: '#notes' })).toBeNull();
    expect(click({ href: '#' })).toBeNull();
    expect(click({ href: '/demo/view/orders?tab=open#notes' })).toBeNull();
  });

  it('ignores a click the element handled itself, and one beside a link', () => {
    expect(click({ href: '/demo/view/customers' }, {}, true)).toBeNull();
    expect(click({ name: 'anchor' })).toBeNull();
  });

  it('takes no address for a view while the page is outside the views', () => {
    window.history.replaceState(null, '', '/demo/start');
    expect(click({ href: '/demo/react-api/data' })).toBeNull();
  });
});
