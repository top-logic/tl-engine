/**
 * The time a message that goes by itself - a snackbar - stays on the page.
 *
 * Pointing at the message and the keyboard focus within it hold the message. Holding never shortens its time: once
 * released, the message stays for what is left of its display time, at least for a short grace period.
 */
import React from 'react';

/** The time in ms a message stays at least once it is no longer held. */
export const RELEASE_GRACE_MS = 250;

/** The event handlers for the element of the message, by which the user holds it. */
export interface HoldProps {
  onMouseEnter: () => void;
  onMouseLeave: () => void;
  onFocus: () => void;
  onBlur: (event: React.FocusEvent<HTMLElement>) => void;
}

/** What {@link useDisplayTime} returns. */
export interface DisplayTime {
  /** The time in ms, counted from when this value changed, after which the message goes; null: it does not go. */
  readonly remaining: number | null;
  /** To be set on the element of the message. */
  readonly holdProps: HoldProps;
}

/**
 * The remaining display time of the message a component shows.
 *
 * The time counts from the mount of the component, and what holds the message is forgotten with it: a component
 * showing one message after the other mounts a new instance for each (a `key` naming the message). An element that
 * is removed reports neither that the pointer has left it nor that it has lost the focus, so a hold kept beyond the
 * message would never end.
 *
 * @param duration The display time of the message in ms, zero for a message that does not go by itself.
 */
export function useDisplayTime(duration: number): DisplayTime {
  const [hovered, setHovered] = React.useState(false);
  const [focused, setFocused] = React.useState(false);
  const [remaining, setRemaining] = React.useState(duration);
  const [shownAt] = React.useState(() => Date.now());

  const holdProps = React.useMemo<HoldProps>(() => {
    const release = () => setRemaining(Math.max(RELEASE_GRACE_MS, duration - (Date.now() - shownAt)));
    return {
      onMouseEnter: () => setHovered(true),
      onMouseLeave: () => {
        setHovered(false);
        release();
      },
      onFocus: () => setFocused(true),
      onBlur: (event) => {
        if (event.currentTarget.contains(event.relatedTarget)) return;
        setFocused(false);
        release();
      },
    };
  }, [duration, shownAt]);

  return { remaining: duration === 0 || hovered || focused ? null : remaining, holdProps };
}
