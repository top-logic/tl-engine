/**
 * Setup of every test file of the module (see vitest.config.ts).
 *
 * Answers the translation requests of the i18n service (bridge/i18n.ts) with no translations, so that
 * the components show their fallback texts. A mount() makes the context path known, and the keys
 * requested by the rendered components go out to the server; without a server to answer them, each
 * such request would fail and log an error. A test that stubs {@link fetch} itself answers these
 * requests on its own.
 *
 * Accepts the report of the display class (bridge/display-class-report.ts) likewise, which the first
 * mount() of a page sends.
 */

/**
 * The command reporting the display class. Spelled out, since importing the module defining it would
 * load the bridge before a test can replace parts of it.
 */
const CMD_REPORT_DISPLAY_CLASS = 'reportDisplayClass';

/** The fetch function of the test environment, used for every other request. */
const environmentFetch = globalThis.fetch;

globalThis.fetch = (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
  const url = typeof input === 'string' ? input : input instanceof URL ? input.href : input.url;
  if (url.includes('react-api/i18n')) {
    return Promise.resolve(new Response('{}', { status: 200 }));
  }
  if (typeof init?.body === 'string' && init.body.includes(`"command":"${CMD_REPORT_DISPLAY_CLASS}"`)) {
    return Promise.resolve(new Response('{"success":true}', { status: 200 }));
  }
  return environmentFetch(input, init);
};
