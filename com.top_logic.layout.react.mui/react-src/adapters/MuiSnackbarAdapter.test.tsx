// The wire contract of TLSnackbar, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach } from 'vitest';
import { screen, cleanup, act, render, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { React, RELEASE_GRACE_MS, useTransientOverlayRects } from 'tl-react-bridge';
import type { SnackbarStateJson } from 'tl-react-bridge';
import MuiSnackbarAdapter from './MuiSnackbarAdapter';
import { CONTROL_ID, fakeDebounceTimers, mountAdapter, patchState, settle } from './wire-test-support';

/** Command dismissing the message shown. */
const CMD_DISMISS = 'dismiss';

/** Argument of {@link CMD_DISMISS}: the generation of the message dismissed. */
const ARG_GENERATION = 'generation';

/** The label of the close button: the key, as the test stub translates each key to itself. */
const LABEL_DISMISS = 'js.snackbar.dismiss';

/** The name of a scrolling message: the key, as {@link LABEL_DISMISS}. */
const LABEL_MESSAGE = 'js.snackbar.message';

/** The pointer that holds a message by pointing at it. */
const MOUSE = { pointerType: 'mouse' };

/** The display time of the messages of the tests. */
const DURATION_MS = 3000;

function mountSnackbar(state: Partial<SnackbarStateJson>) {
  return mountAdapter(MuiSnackbarAdapter, {
    visible: true, message: 'Gespeichert', variant: 'success', duration: DURATION_MS, generation: 3, ...state,
  });
}

/** Shows the number of transient overlays reported on the page. */
function OverlayCount() {
  return <output data-testid="overlays">{useTransientOverlayRects().length}</output>;
}

/** The number of transient overlays reported on the page, as {@link OverlayCount} shows it. */
function overlayCount(): number {
  return Number(screen.getByTestId('overlays').textContent);
}

function dismissed(generation: number) {
  return [CMD_DISMISS, { [ARG_GENERATION]: generation }];
}

afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe('TLSnackbar as MUI Snackbar', () => {
  it('shows its message in a filled MUI alert of the severity of its variant', () => {
    mountSnackbar({ cssClass: 'my-snackbar' });

    const root = document.getElementById(CONTROL_ID)!;
    expect(root.classList).toContain('MuiSnackbar-root');
    expect(root.classList).toContain('my-snackbar');
    const alert = screen.getByRole('status');
    expect(alert.textContent).toContain('Gespeichert');
    expect(alert.classList).toContain('MuiAlert-filled');
    expect(alert.classList).toContain('MuiAlert-colorSuccess');
  });

  it('shows the HTML content instead of the text', () => {
    mountSnackbar({ content: '<b>Fehler</b> in Zeile 3', variant: 'error' });

    const alert = screen.getByRole('alert');
    expect(alert.querySelector('b')?.textContent).toBe('Fehler');
    expect(alert.classList).toContain('MuiAlert-colorError');
  });

  it.each([['error', 'alert'], ['warning', 'status'], ['success', 'status'], ['info', 'status']] as const)(
    'announces a message of the variant %s once, as %s', (variant, role) => {
      mountSnackbar({ variant });

      const live = document.querySelectorAll('[role="alert"], [role="status"], [role="log"], [aria-live]');
      expect([...live].map(element => element.getAttribute('role'))).toEqual([role]);
      expect(live[0].classList).toContain('MuiAlert-root');
    });

  it('renders nothing while not visible', () => {
    mountSnackbar({ visible: false });

    expect(screen.queryByRole('status')).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('sends dismiss with its generation once its display time is over', async () => {
    fakeDebounceTimers();
    const sent = mountSnackbar({});

    act(() => vi.advanceTimersByTime(DURATION_MS - 1));
    await settle();
    expect(sent).not.toHaveBeenCalled();

    act(() => vi.advanceTimersByTime(1));
    await settle();
    expect(sent.mock.calls).toEqual([dismissed(3)]);
  });

  it('times the next message of a series anew', async () => {
    fakeDebounceTimers();
    const sent = mountSnackbar({});

    act(() => vi.advanceTimersByTime(DURATION_MS - 1));
    patchState({ message: 'Zweite', generation: 4 });
    act(() => vi.advanceTimersByTime(DURATION_MS - 1));
    await settle();
    expect(sent).not.toHaveBeenCalled();
    expect(screen.getByRole('status').textContent).toContain('Zweite');

    act(() => vi.advanceTimersByTime(1));
    await settle();
    expect(sent.mock.calls).toEqual([dismissed(4)]);
  });

  it('keeps a message without display time until it is dismissed by its close button', async () => {
    fakeDebounceTimers();
    const sent = mountSnackbar({ duration: 0 });

    act(() => vi.advanceTimersByTime(60_000));
    await settle();
    expect(sent).not.toHaveBeenCalled();

    vi.useRealTimers();
    await userEvent.click(screen.getByRole('button', { name: LABEL_DISMISS }));
    await settle();
    expect(sent.mock.calls).toEqual([dismissed(3)]);
  });

  it('stays while it is pointed at or holds the focus, and afterwards for the rest of its time', async () => {
    fakeDebounceTimers();
    const sent = mountSnackbar({});
    const root = document.getElementById(CONTROL_ID)!;
    const close = screen.getByRole('button', { name: LABEL_DISMISS });

    act(() => vi.advanceTimersByTime(1000));
    fireEvent.pointerEnter(root, MOUSE);
    act(() => close.focus());
    act(() => vi.advanceTimersByTime(1000));
    fireEvent.pointerLeave(root, MOUSE);
    act(() => vi.advanceTimersByTime(60_000));
    await settle();
    expect(sent).not.toHaveBeenCalled();

    act(() => close.blur());
    act(() => vi.advanceTimersByTime(RELEASE_GRACE_MS - 1));
    await settle();
    expect(sent).not.toHaveBeenCalled();
    act(() => vi.advanceTimersByTime(1));
    await settle();
    expect(sent.mock.calls).toEqual([dismissed(3)]);
  });

  it('goes on under a finger, which does not leave the message', async () => {
    fakeDebounceTimers();
    const sent = mountSnackbar({});

    fireEvent.pointerEnter(document.getElementById(CONTROL_ID)!, { pointerType: 'touch' });
    act(() => vi.advanceTimersByTime(DURATION_MS));
    await settle();
    expect(sent.mock.calls).toEqual([dismissed(3)]);
  });

  it('is not shortened by a pointer passing over it', async () => {
    fakeDebounceTimers();
    const sent = mountSnackbar({});
    const root = document.getElementById(CONTROL_ID)!;

    fireEvent.pointerEnter(root, MOUSE);
    act(() => vi.advanceTimersByTime(100));
    fireEvent.pointerLeave(root, MOUSE);
    act(() => vi.advanceTimersByTime(DURATION_MS - 101));
    await settle();
    expect(sent).not.toHaveBeenCalled();
    act(() => vi.advanceTimersByTime(1));
    await settle();
    expect(sent.mock.calls).toEqual([dismissed(3)]);
  });

  it('times the message after one closed under the pointer', async () => {
    fakeDebounceTimers();
    const sent = mountSnackbar({});

    fireEvent.pointerEnter(document.getElementById(CONTROL_ID)!, MOUSE);
    fireEvent.click(screen.getByRole('button', { name: LABEL_DISMISS }));
    patchState({ visible: false });
    act(() => vi.advanceTimersByTime(1000));
    patchState({ visible: true, message: 'Zweite', generation: 4 });
    act(() => vi.advanceTimersByTime(DURATION_MS));
    await settle();
    expect(sent.mock.calls).toEqual([dismissed(3), dismissed(4)]);
  });

  it('is a tab stop with a name while its text scrolls', () => {
    mountSnackbar({});
    expect(screen.queryByRole('group')).toBeNull();
    cleanup();

    const scrollHeight = vi.spyOn(Element.prototype, 'scrollHeight', 'get').mockReturnValue(900);
    const clientHeight = vi.spyOn(Element.prototype, 'clientHeight', 'get').mockReturnValue(400);
    try {
      mountSnackbar({});
      const text = screen.getByRole('group', { name: LABEL_MESSAGE });
      expect(text.classList).toContain('MuiAlert-message');
      expect(text.tabIndex).toBe(0);
    } finally {
      scrollHeight.mockRestore();
      clientHeight.mockRestore();
    }
  });

  it('stays for a click beside it', async () => {
    const sent = mountSnackbar({ duration: 0 });

    await userEvent.click(document.body);
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('reports itself as a transient overlay while it shows a message', () => {
    render(<OverlayCount />);
    expect(overlayCount()).toBe(0);

    mountSnackbar({});
    expect(overlayCount()).toBe(1);

    patchState({ message: 'Zweite', generation: 4 });
    expect(overlayCount()).toBe(1);

    patchState({ visible: false });
    expect(overlayCount()).toBe(0);
  });
});
