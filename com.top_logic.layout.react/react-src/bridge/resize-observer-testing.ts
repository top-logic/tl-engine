/**
 * Test support for code observing the size of elements: jsdom has no layout, hence no `ResizeObserver`.
 */

/**
 * A resize observer reporting a size change only when the test says so, see {@link reportResize}. A test installs it as
 * the global `ResizeObserver`.
 */
export class FakeResizeObserver {
  /** The observers created and not disconnected. */
  static readonly all = new Set<FakeResizeObserver>();

  /** How many observers were created. */
  static created = 0;

  private readonly _observed = new Set<Element>();

  constructor(private readonly _callback: ResizeObserverCallback) {
    FakeResizeObserver.all.add(this);
    FakeResizeObserver.created++;
  }

  observe(element: Element): void { this._observed.add(element); }

  unobserve(element: Element): void { this._observed.delete(element); }

  disconnect(): void {
    this._observed.clear();
    FakeResizeObserver.all.delete(this);
  }

  /** Whether this observer watches the element. */
  observes(element: Element): boolean { return this._observed.has(element); }

  /** Reports a size change of the element, if this observer watches it. */
  deliver(element: Element): void {
    if (this._observed.has(element)) {
      const width = (element as HTMLElement).offsetWidth;
      const entry = { target: element, contentRect: { width } } as unknown as ResizeObserverEntry;
      this._callback([entry], this as unknown as ResizeObserver);
    }
  }
}

/** Whether any observer watches the element. */
export function isObserved(element: Element): boolean {
  return [...FakeResizeObserver.all].some(observer => observer.observes(element));
}

/** Reports a size change of the element to every observer watching it. */
export function reportResize(element: Element): void {
  for (const observer of [...FakeResizeObserver.all]) {
    observer.deliver(element);
  }
}
