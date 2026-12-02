import React, { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { FILL_CLASS, FillGate, FillProvider, useFill, useFillHost } from './fill';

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
