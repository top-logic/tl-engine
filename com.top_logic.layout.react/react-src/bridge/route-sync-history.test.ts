import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

/** The attribute marking a page kept over a refused URL; spelled out to check the wire name. */
const REFUSED_LOAD_ATTR = 'data-refused-load';

type RouteSync = typeof import('./route-sync');

const BASE = '/ctx/view/';

interface Entry {
  key: string;
  url: string;
  state: unknown;
  /** The document showing the entry; an entry of another one is reached by loading its page. */
  doc: number;
}

/**
 * The history of a browser tab over several page loads, and the server side of the tab: a display
 * that shows one URL and refuses to leave it while it is dirty.
 */
class Tab {
  entries: Entry[] = [];
  index = -1;
  /** The page loaded, whose popstate listener is the one called. */
  page!: RouteSync;
  /** The number of pages loaded. */
  loads = 0;

  displayed = '';
  dirty = false;

  private _doc = 0;
  private _keys = 0;
  private _onPopState: ((event: PopStateEvent) => void) | null = null;
  /** A move started by the page, carried out when the page is done. */
  private _travel: number | null = null;

  /** The routes in the history, the current one in brackets. */
  routes(): string[] {
    return this.entries.map((entry, index) => {
      const route = entry.url.substring(BASE.length);
      return index === this.index ? `[${route}]` : route;
    });
  }

  install(navigationApi: boolean): void {
    vi.spyOn(history, 'pushState').mockImplementation((state, _title, url) => {
      this.entries.length = this.index + 1;
      this.entries.push(this.entry(String(url), state));
      this.arrive(this.index + 1);
    });
    vi.spyOn(history, 'replaceState').mockImplementation((state, _title, url) => {
      Object.assign(this.entries[this.index], { state, url: String(url) });
      this.arrive(this.index);
    });
    vi.spyOn(history, 'go').mockImplementation(delta => {
      this._travel = delta ?? 0;
    });
    const add = window.addEventListener.bind(window);
    vi.spyOn(window, 'addEventListener').mockImplementation((type: string, listener: unknown, options?: unknown) => {
      if (type === 'popstate') {
        this._onPopState = listener as (event: PopStateEvent) => void;
      } else {
        add(type, listener as EventListener, options as AddEventListenerOptions);
      }
    });
    vi.stubGlobal('navigation', navigationApi ? this.navigation() : undefined);
    vi.stubGlobal('fetch', vi.fn(async (_url: string, init: RequestInit) => {
      const url = JSON.parse(String(init.body)).arguments.url as string;
      const refused = !this.takeUp(url);
      return new Response(JSON.stringify(refused ? { refused, currentUrl: this.displayed } : { success: true }));
    }));
  }

  /** The user enters an address. */
  async enter(route: string): Promise<void> {
    this.entries.length = this.index + 1;
    this.entries.push(this.entry(BASE + route, null));
    this.index++;
    await this.load();
  }

  /** The user reloads the page. */
  async reload(): Promise<void> {
    await this.load();
  }

  /** The display navigates, as a command of the application does. */
  navigate(route: string): void {
    this.displayed = route;
    this.page.handleRouteChangeEvent({ url: route, replace: false });
  }

  /** The user moves in the history. */
  async go(delta: number): Promise<void> {
    const source = this.entries[this.index];
    this.arrive(this.index + delta);
    const target = this.entries[this.index];
    if (target.doc !== source.doc) {
      await this.load();
      return;
    }
    this._onPopState!(new PopStateEvent('popstate', { state: target.state }));
    await this.settle();
  }

  /** The user discards the changes that refused the move to the given route. */
  async discard(route: string, load = false): Promise<void> {
    this.dirty = false;
    this.page.handleRouteResumeEvent({ url: route, load });
    await this.settle();
  }

  private takeUp(route: string): boolean {
    if (this.dirty && route !== this.displayed) return false;
    this.displayed = route;
    return true;
  }

  /** Loads the page of the current entry, whose state is lost with its document. */
  private async load(): Promise<void> {
    this.loads++;
    const entry = this.entries[this.index];
    entry.doc = ++this._doc;
    entry.state = null;
    this.arrive(this.index);
    const route = entry.url.substring(BASE.length);
    const refused = !this.takeUp(route);
    document.body.removeAttribute(REFUSED_LOAD_ATTR);
    if (refused) document.body.setAttribute(REFUSED_LOAD_ATTR, route);
    vi.resetModules();
    this.page = await import('./route-sync');
    this.page.initRouteSync();
    if (refused && this._travel === null) {
      // The server corrects the address of a page that stays.
      this.page.handleRouteChangeEvent({ url: this.displayed, replace: true });
    }
    await this.settle();
  }

  private async settle(): Promise<void> {
    await new Promise(resolve => setTimeout(resolve, 0));
    const travel = this._travel;
    this._travel = null;
    if (travel !== null) await this.go(travel);
  }

  /** Makes the entry of the given position the current one. */
  private arrive(index: number): void {
    this.index = index;
    Object.getPrototypeOf(history).replaceState.call(history, null, '', this.entries[index].url);
  }

  private entry(url: string, state: unknown): Entry {
    return { key: `key-${this._keys++}`, url, state, doc: this._doc };
  }

  private navigation(): unknown {
    const describe = () => this.entries.map(({ key }, index) => ({ key, index }));
    return {
      get currentEntry() { return describe()[tab.index]; },
      entries: describe,
    };
  }
}

let tab: Tab;

describe('browser history over page loads', () => {
  beforeEach(() => {
    sessionStorage.clear();
    document.body.dataset.contextPath = '/ctx';
    tab = new Tab();
    tab.install(true);
  });

  afterEach(() => {
    document.body.removeAttribute(REFUSED_LOAD_ATTR);
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  /** A display on `ticket`, reached over `list` and `item`, loaded again there with unsaved input. */
  async function dirtyAfterReload(): Promise<void> {
    await tab.enter('list');
    tab.navigate('item');
    tab.navigate('ticket');
    await tab.reload();
    tab.dirty = true;
  }

  it('returns to the entry of the display when a page load is refused', async () => {
    await dirtyAfterReload();

    await tab.go(-1);

    expect(tab.routes()).toEqual(['list', 'item', '[ticket]']);
    expect(tab.displayed).toBe('ticket');
  });

  it('keeps every entry however often the refused move is cancelled', async () => {
    await dirtyAfterReload();

    await tab.go(-1);
    await tab.go(-1);
    await tab.go(-2);

    expect(tab.routes()).toEqual(['list', 'item', '[ticket]']);
  });

  it('makes the refused move again once the changes are discarded', async () => {
    await dirtyAfterReload();
    await tab.go(-1);

    await tab.discard('item');

    expect(tab.routes()).toEqual(['list', '[item]', 'ticket']);
    expect(tab.displayed).toBe('item');

    await tab.go(1);
    expect(tab.routes()).toEqual(['list', 'item', '[ticket]']);
    expect(tab.displayed).toBe('ticket');
  });

  it('makes a refused move over several entries again', async () => {
    await dirtyAfterReload();
    await tab.go(-2);

    await tab.discard('list');

    expect(tab.routes()).toEqual(['[list]', 'item', 'ticket']);
  });

  it('makes the refused move again on a page loaded while the question was open', async () => {
    await dirtyAfterReload();
    await tab.go(-1);
    await tab.reload();

    await tab.discard('item');

    expect(tab.routes()).toEqual(['list', '[item]', 'ticket']);
  });

  it('returns from an entry ahead', async () => {
    await tab.enter('list');
    tab.navigate('item');
    tab.navigate('ticket');
    await tab.go(-1);
    await tab.reload();
    tab.dirty = true;

    await tab.go(1);
    expect(tab.routes()).toEqual(['list', '[item]', 'ticket']);

    await tab.discard('ticket');
    expect(tab.routes()).toEqual(['list', 'item', '[ticket]']);
    expect(tab.displayed).toBe('ticket');
  });

  it('returns from an address entered by hand, which stays ahead', async () => {
    await tab.enter('list');
    tab.navigate('item');
    tab.dirty = true;

    await tab.enter('other');
    expect(tab.routes()).toEqual(['list', '[item]', 'other']);

    await tab.discard('other');
    expect(tab.routes()).toEqual(['list', 'item', '[other]']);
  });

  it('travels to a refused page that replaces the display', async () => {
    await dirtyAfterReload();
    await tab.go(-1);

    await tab.discard('item', true);

    expect(tab.routes()).toEqual(['list', '[item]', 'ticket']);
  });

  it('returns within the page without loading it', async () => {
    await tab.enter('list');
    tab.navigate('item');
    tab.dirty = true;

    await tab.go(-1);
    expect(tab.routes()).toEqual(['list', '[item]']);

    await tab.discard('list');
    expect(tab.routes()).toEqual(['[list]', 'item']);
    expect(tab.loads).toBe(1);
  });

  it('counts further entries from the one loaded', async () => {
    await dirtyAfterReload();
    tab.dirty = false;
    await tab.go(-1);
    tab.navigate('second');
    tab.dirty = true;

    await tab.go(-1);

    expect(tab.routes()).toEqual(['list', 'item', '[second]']);
  });

  it('shows the address of the kept page where the browser does not describe its history', async () => {
    vi.restoreAllMocks();
    tab = new Tab();
    tab.install(false);
    await dirtyAfterReload();

    await tab.go(-1);

    expect(tab.routes()).toEqual(['list', '[ticket]', 'ticket']);
  });
});
