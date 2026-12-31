import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, mount, unmount } from '../bridge/tl-react-bridge';
import { register } from 'tl-react-bridge';
import TLRelativeTime from './TLRelativeTime';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTROL_ID = 'since';

const DAY = 86400000;

const TIMESTAMP = Date.parse('2026-12-23T15:30:00Z');

/** What the server writes for a user in Kiritimati, whose clock shows the day after. */
const STATE = { timestamp: TIMESTAMP, label: '24.12.2026 05:30:00', date: '24.12.2026', locale: 'de-DE' };

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  register('TLRelativeTime', TLRelativeTime);
});

afterEach(() => {
  act(() => unmount(CONTROL_ID));
  document.body.replaceChildren();
  vi.useRealTimers();
  vi.unstubAllEnvs();
});

/** Shows the time the given number of milliseconds after it. */
function show(age: number, state: Record<string, unknown> = STATE): () => string | null {
  vi.stubEnv('TZ', 'Pacific/Honolulu');
  vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'], now: TIMESTAMP + age });
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CONTROL_ID);
  document.body.appendChild(element);
  act(() => mount(CONTROL_ID, 'TLRelativeTime', state, 'w', '/ctx'));
  return () => document.getElementById(CONTROL_ID)!.textContent;
}

describe('TLRelativeTime', () => {
  it('shows how long ago a time of the last week is', () => {
    expect(show(6 * DAY)()).toBe('vor 6 Tagen');
  });

  it('shows the date the server has written for an older time, whatever the time zone of the browser is', () => {
    expect(show(8 * DAY)()).toBe('24.12.2026');
  });

  it('changes to the date once the time is a week old while the page stays open', () => {
    const text = show(7 * DAY - 60_000);
    expect(text()).toBe('vor 6 Tagen');

    act(() => {
      vi.advanceTimersByTime(90_000);
    });
    expect(text()).toBe('24.12.2026');
  });

  it('shows nothing without a time', () => {
    expect(show(0, { timestamp: null, label: null, date: null, locale: 'de-DE' })()).toBe('');
  });
});
