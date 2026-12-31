import React, { act } from 'react';
import { createRoot } from 'react-dom/client';
import { flushSync } from 'react-dom';
import type { Root } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { FILL_CLASS, FillBarrier, FillGate, FillProvider, FlowRegion, useFill, useFillHost, useFlowHeight } from './fill';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

let container: HTMLDivElement;
let root: Root;

beforeEach(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
});

/** A child that always fills and counts how often it is mounted. */
let mounts = 0;

const FillingChild: React.FC = () => {
  React.useEffect(() => {
    mounts++;
  }, []);
  return <div id="child" className={useFill(true)} />;
};

/** A container whose fill follows its child behind a gate. */
const Host: React.FC<{ open: boolean }> = ({ open }) => {
  const [fillClass, host] = useFillHost();
  return (
    <div id="host" className={fillClass}>
      <FillProvider host={host}>
        <FillGate open={open}><FillingChild /></FillGate>
      </FillProvider>
    </div>
  );
};

function hostFills(): boolean {
  return document.getElementById('host')!.classList.contains(FILL_CLASS);
}

describe('a fill gate', () => {
  it('passes the fill request of its children on while it is open', () => {
    act(() => root.render(<Host open />));

    expect(hostFills()).toBe(true);
  });

  it('holds the fill request back while it is closed, keeping its children mounted', () => {
    mounts = 0;
    act(() => root.render(<Host open />));
    const child = document.getElementById('child');

    act(() => root.render(<Host open={false} />));
    expect(hostFills()).toBe(false);

    act(() => root.render(<Host open />));
    expect(hostFills()).toBe(true);
    expect(document.getElementById('child')).toBe(child);
    expect(mounts).toBe(1);
  });
});

describe('a chain of containers', () => {
  const DEPTH = 60;

  /** The gated child in containers nested {@link DEPTH} deep; counts how often a container is rendered. */
  let renders = 0;

  const Level: React.FC<{ depth: number; open: boolean }> = ({ depth, open }) => {
    renders++;
    const [fillClass, host] = useFillHost();
    return (
      <div data-level={depth} className={fillClass}>
        <FillProvider host={host}>
          {depth > 1 ? <Level depth={depth - 1} open={open} /> : <FillGate open={open}><FillingChild /></FillGate>}
        </FillProvider>
      </div>
    );
  };

  /** Displays the chain as the page does: without act(), which would run the passive effects as well. */
  function display(open: boolean): number {
    globalThis.IS_REACT_ACT_ENVIRONMENT = false;
    try {
      flushSync(() => root.render(<Level depth={DEPTH} open={open} />));
    } finally {
      globalThis.IS_REACT_ACT_ENVIRONMENT = true;
    }
    return container.querySelectorAll(`[data-level].${FILL_CLASS}`).length;
  }

  it('fills before the browser lays out the child displayed again', () => {
    expect(display(true)).toBe(DEPTH);
    expect(display(false)).toBe(0);
    expect(display(true)).toBe(DEPTH);
  });

  it('follows its child in one further rendering, however deep it is', () => {
    display(false);
    renders = 0;

    display(true);
    expect(renders).toBe(2 * DEPTH);
  });
});

/** A control with a natural height of its own, like a table. */
const OwnHeightChild: React.FC = () => <div id="own" className={useFill(true, true)} />;

/** A control without one, like a PDF viewer. */
const ViewerChild: React.FC = () => <div id="viewer" className={useFill(true)} />;

function fills(id: string): boolean {
  return document.getElementById(id)!.classList.contains(FILL_CLASS);
}

describe('a flow region', () => {
  it('lets a control with a height of its own take it instead of filling', () => {
    act(() => root.render(<FlowRegion flowing><OwnHeightChild /><ViewerChild /></FlowRegion>));

    expect(fills('own')).toBe(false);
    expect(fills('viewer')).toBe(true);
  });

  it('ends at a fill barrier', () => {
    act(() => root.render(<FlowRegion flowing><FillBarrier><OwnHeightChild /></FillBarrier></FlowRegion>));

    expect(fills('own')).toBe(true);
  });

  it('keeps its children mounted when its height is given or not, and passes the enclosing one on without', () => {
    const Child: React.FC = () => <div id="height">{useFlowHeight()}</div>;
    const render = (height: number | undefined) =>
      act(() => root.render(<FlowRegion flowing height={600}><FlowRegion flowing height={height}><Child /></FlowRegion></FlowRegion>));
    render(undefined);
    const child = document.getElementById('height')!;
    expect(child.textContent).toBe('600');

    render(300);
    expect(child.textContent).toBe('300');
    render(undefined);
    expect(child.textContent).toBe('600');
    expect(document.getElementById('height')).toBe(child);
  });

  it('lets the control fill again when the region stops flowing', () => {
    act(() => root.render(<FlowRegion flowing><OwnHeightChild /></FlowRegion>));
    act(() => root.render(<FlowRegion flowing={false}><OwnHeightChild /></FlowRegion>));

    expect(fills('own')).toBe(true);
  });
});
