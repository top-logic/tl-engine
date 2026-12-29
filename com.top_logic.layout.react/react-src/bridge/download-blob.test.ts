import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { downloadBlob } from './download-blob';

/** What the server answers a data request with, see `ReactServlet#sendError`. */
const refusal = (errorCode?: string) => JSON.stringify({ success: false, errorCode, error: 'Refused.' });

/** Downloads against the given answer and returns the reported failures. */
async function failures(answer: () => Promise<Response>): Promise<string[]> {
  vi.stubGlobal('fetch', vi.fn(answer));
  const reported: string[] = [];
  expect(await downloadBlob('/data', 'a.txt', (failure) => reported.push(failure))).toBe(false);
  return reported;
}

beforeEach(() => {
  vi.spyOn(console, 'error').mockImplementation(() => {});
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('why a download failed (downloadBlob)', () => {
  it('reports data the control does not have as not found', async () => {
    expect(await failures(async () => new Response(refusal('no-data'), { status: 404 }))).toEqual(['not-found']);
  });

  it('does not take the 404 of a control that is gone, of a proxy or of a container as missing data', async () => {
    expect(await failures(async () => new Response(refusal(), { status: 404 }))).toEqual(['error']);
    expect(await failures(async () => new Response('<h1>Not Found</h1>', { status: 404 }))).toEqual(['error']);
    expect(await failures(async () => new Response('', { status: 404 }))).toEqual(['error']);
  });

  it('reports a server error and a network error as an error', async () => {
    expect(await failures(async () => new Response('', { status: 500 }))).toEqual(['error']);
    expect(await failures(async () => { throw new TypeError('Failed to fetch'); })).toEqual(['error']);
  });
});
