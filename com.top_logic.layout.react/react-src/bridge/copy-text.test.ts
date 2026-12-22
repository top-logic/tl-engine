import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const enqueueCommand = vi.fn((_url: string, _payload: unknown, _options?: unknown) => Promise.resolve(undefined));

vi.mock('./command-channel', () => ({
  BACKGROUND_COMMAND: { background: true },
  enqueueCommand: (url: string, payload: unknown, options?: unknown) => enqueueCommand(url, payload, options),
}));

vi.mock('./page-context', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./page-context')>()),
  getApiBase: () => '/ctx/',
}));

import { ARG_COPIED, ARG_COPY_KEY, CMD_COPY_TEXT_OUTCOME, handleCopyText } from './copy-text';

let writeText: ReturnType<typeof vi.fn<(text: string) => Promise<void>>>;

let execCommand: ReturnType<typeof vi.fn<(command: string) => boolean>>;

/** The element the text area of the copy command is placed in, one per copy command. */
let containers: (Element | null | undefined)[];

/** Expects a single report of the given outcome, sent in the background. */
function expectReport(copied: boolean): void {
  expect(enqueueCommand).toHaveBeenCalledTimes(1);
  expect(enqueueCommand).toHaveBeenCalledWith('/ctx/react-api/command', {
    controlId: '',
    command: CMD_COPY_TEXT_OUTCOME,
    windowName: 'w1',
    arguments: { [ARG_COPY_KEY]: 'k1', [ARG_COPIED]: copied },
  }, { background: true });
}

beforeEach(() => {
  enqueueCommand.mockClear();
  document.body.dataset.windowName = 'w1';
  containers = [];
  writeText = vi.fn((_text: string) => Promise.resolve());
  execCommand = vi.fn((_command: string) => {
    containers.push(document.activeElement?.parentElement);
    return false;
  });
  Object.defineProperty(window, 'isSecureContext', { value: true, configurable: true });
  Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
  Object.defineProperty(document, 'execCommand', { value: execCommand, configurable: true });
  vi.spyOn(console, 'warn').mockImplementation(() => {});
});

afterEach(() => {
  document.body.replaceChildren();
  Reflect.deleteProperty(window, 'isSecureContext');
  Reflect.deleteProperty(navigator, 'clipboard');
  Reflect.deleteProperty(document, 'execCommand');
  vi.restoreAllMocks();
});

describe('a text the browser copies', () => {
  it('is written at once and reported in the background', async () => {
    const handled = handleCopyText({ key: 'k1', text: 'a\n\tb', confirm: true });
    expect(writeText).toHaveBeenCalledWith('a\n\tb');

    await handled;

    expectReport(true);
  });

  it('is reported when the event does not say otherwise', async () => {
    await handleCopyText({ key: 'k1', text: 'x' });

    expectReport(true);
  });

  it('is not reported without a confirmation', async () => {
    await handleCopyText({ key: 'k1', text: 'x', confirm: false });

    expect(writeText).toHaveBeenCalledWith('x');
    expect(enqueueCommand).not.toHaveBeenCalled();
  });
});

describe('a text the browser refuses', () => {
  beforeEach(() => {
    writeText.mockImplementation(() => Promise.reject(new Error('denied')));
  });

  it('is reported as refused', async () => {
    await handleCopyText({ key: 'k1', text: 'x', confirm: true });

    expectReport(false);
  });

  it('is reported as refused also without a confirmation', async () => {
    await handleCopyText({ key: 'k1', text: 'x', confirm: false });

    expectReport(false);
  });

  it('is copied by the copy command beside the focused element, which keeps the focus', async () => {
    const dialog = document.body.appendChild(document.createElement('div'));
    const button = dialog.appendChild(document.createElement('button'));
    button.focus();

    await handleCopyText({ key: 'k1', text: 'x' });

    expect(containers).toEqual([dialog]);
    expect(document.activeElement).toBe(button);
  });

  it('is copied by the copy command within the body when nothing is focused', async () => {
    await handleCopyText({ key: 'k1', text: 'x' });

    expect(containers).toEqual([document.body]);
  });
});
