import { beforeEach, describe, expect, it, vi } from 'vitest';

const COMMAND_ID = 'command-1';

/** Loads the module as a page of its own does: every browser window has its own instance. */
async function openPage(): Promise<typeof import('./command-guard')> {
  vi.resetModules();
  return import('./command-guard');
}

/** A run that lasts until the test ends it. */
function startable() {
  let finish: (value: string) => void = () => {};
  let fail: (reason: Error) => void = () => {};
  const run = vi.fn(() => new Promise<string>((resolve, reject) => {
    finish = resolve;
    fail = reject;
  }));
  return { run, finish: (value: string) => finish(value), fail: (reason: Error) => fail(reason) };
}

describe('the guard of a command', () => {
  let page: typeof import('./command-guard');

  beforeEach(async () => {
    page = await openPage();
  });

  it('refuses a run while one is processed, and allows it afterwards', async () => {
    const first = startable();
    const second = startable();
    const result = page.runCommandOnce(COMMAND_ID, first.run);
    expect(page.isCommandRunning(COMMAND_ID)).toBe(true);
    expect(await page.runCommandOnce(COMMAND_ID, second.run)).toBeUndefined();
    expect(second.run).not.toHaveBeenCalled();

    first.finish('done');
    expect(await result).toBe('done');
    expect(page.isCommandRunning(COMMAND_ID)).toBe(false);
    void page.runCommandOnce(COMMAND_ID, second.run);
    expect(second.run).toHaveBeenCalledTimes(1);
  });

  it('allows a run after a failed one', async () => {
    const first = startable();
    const result = page.runCommandOnce(COMMAND_ID, first.run);
    first.fail(new Error('failed'));
    await expect(result).rejects.toThrow('failed');
    expect(page.isCommandRunning(COMMAND_ID)).toBe(false);
  });

  it('does not connect commands without an ID', () => {
    const first = startable();
    const second = startable();
    void page.runCommandOnce(undefined, first.run);
    void page.runCommandOnce(undefined, second.run);
    expect(second.run).toHaveBeenCalledTimes(1);
    expect(page.isCommandRunning(undefined)).toBe(false);
  });

  it('does not block the page in another window', async () => {
    const first = startable();
    const second = startable();
    void page.runCommandOnce(COMMAND_ID, first.run);

    const otherPage = await openPage();
    expect(otherPage.isCommandRunning(COMMAND_ID)).toBe(false);
    void otherPage.runCommandOnce(COMMAND_ID, second.run);
    expect(second.run).toHaveBeenCalledTimes(1);
  });
});
