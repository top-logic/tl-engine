import { afterEach, describe, expect, it, vi } from 'vitest';
import { writeToClipboard } from './clipboard';

/** Installs what the page offers for copying. */
function install(secure: boolean, writeText: ((text: string) => Promise<void>) | undefined, command: () => boolean) {
  Object.defineProperty(window, 'isSecureContext', { value: secure, configurable: true });
  Object.defineProperty(navigator, 'clipboard', { value: writeText && { writeText }, configurable: true });
  Object.defineProperty(document, 'execCommand', { value: command, configurable: true });
}

afterEach(() => {
  Reflect.deleteProperty(window, 'isSecureContext');
  Reflect.deleteProperty(navigator, 'clipboard');
  Reflect.deleteProperty(document, 'execCommand');
});

describe('writeToClipboard', () => {
  it('writes through the clipboard API in a secure context', async () => {
    const writeText = vi.fn(() => Promise.resolve());
    const command = vi.fn(() => true);
    install(true, writeText, command);

    expect(await writeToClipboard('x')).toBe(true);

    expect(writeText).toHaveBeenCalledWith('x');
    expect(command).not.toHaveBeenCalled();
  });

  it('runs the copy command before it returns where the API is missing', async () => {
    const command = vi.fn(() => true);
    install(true, undefined, command);

    const written = writeToClipboard('x');

    expect(command).toHaveBeenCalledTimes(1);
    expect(await written).toBe(true);
  });

  it('runs the copy command before it returns where the page is no secure context', async () => {
    const writeText = vi.fn(() => Promise.resolve());
    const command = vi.fn(() => true);
    install(false, writeText, command);

    const written = writeToClipboard('x');

    expect(command).toHaveBeenCalledTimes(1);
    expect(writeText).not.toHaveBeenCalled();
    expect(await written).toBe(true);
  });

  it('runs the copy command where the API refuses the text', async () => {
    const command = vi.fn(() => true);
    install(true, () => Promise.reject(new Error('denied')), command);

    expect(await writeToClipboard('x')).toBe(true);

    expect(command).toHaveBeenCalledTimes(1);
  });

  it('tells that nothing was copied where both fail', async () => {
    install(true, () => Promise.reject(new Error('denied')), () => false);

    expect(await writeToClipboard('x')).toBe(false);
  });
});
