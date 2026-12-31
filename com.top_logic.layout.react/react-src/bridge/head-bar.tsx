/**
 * The one head above the content of a phone: a bar with a way back, a title and commands, which an element inside
 * fills with its own head instead of drawing a second one below it.
 *
 * <p>The bar has three places: the start (the way back), the title and the end (the commands). An element showing the
 * bar - the receiver - offers it to the control directly below it, by the ID of that control ({@link HeadOffer}). A
 * control asks for the offer with its own ID ({@link useOfferedHead}) and either puts the parts of its head into the bar
 * ({@link HeadPart}), or passes the offer on to the one child that adjoins the bar over the full width. An offer names
 * one control, so at most one element hands its head over, and an element that knows nothing of the bar ends the
 * chain: whatever is inside it keeps its head.</p>
 *
 * <p>The parts are portaled into the bar. The content of the element handing over stays where it is, so it keeps its
 * state when the head is handed over and when it is taken back.</p>
 *
 * <p>A receiver:</p>
 * <pre>
 * const bar = useHeadBar();
 * const outer = useOfferedHead(controlId);
 * &lt;HeadBar bar={bar} within={outer} start={back} title={name} end={commands} /&gt;
 * &lt;HeadOffer head={bar.head} to={childId}&gt;{content}&lt;/HeadOffer&gt;
 * </pre>
 *
 * <p>A receiver that is offered a head itself ({@code within}) draws no bar of its own: its parts stand in the one it is
 * offered, those of its content among them.</p>
 */
import React, { createContext, useCallback, useContext, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';

/** The class of the bar; the design system draws it (`head-bar.css`). */
export const HEAD_BAR_CLASS = 'tl-head-bar';

/** The places of a head. */
export type HeadPlace = 'start' | 'title' | 'end';

/** The places of a head, in their order. */
const PLACES: readonly HeadPlace[] = ['start', 'title', 'end'];

/**
 * A head an element can put the parts of its own one into, see {@link useOfferedHead}.
 */
export interface Head {
  /** The element of each place, `null` until the bar is rendered. */
  readonly places: Readonly<Record<HeadPlace, HTMLElement | null>>;

  /** Declares that the title is given, in place of the one of the receiver; the returned function withdraws it. */
  readonly holdTitle: () => () => void;
}

/** A head and the only control that may take it. */
interface Offer {
  readonly head: Head;
  readonly to: string;
}

const HeadContext = createContext<Offer | null>(null);

/** The state of a bar, see {@link useHeadBar}. */
export interface HeadBarHost {
  /** The head to offer to the content, see {@link HeadOffer}. */
  readonly head: Head;

  /** Whether the content gives the title. */
  readonly titled: boolean;

  /** Whether the given element stands in the bar among the parts of this receiver or of its content. */
  readonly contains: (element: Node | null) => boolean;

  /** Receives the element of each place that takes the parts of the content. */
  readonly placeRefs: Readonly<Record<HeadPlace, (element: HTMLElement | null) => void>>;

  /** Receives the element around the parts of each place. */
  readonly partRefs: Readonly<Record<HeadPlace, (element: HTMLElement | null) => void>>;
}

/**
 * Makes the calling component a receiver: the control below it can put its head into the bar the component renders with
 * {@link HeadBar}.
 */
export function useHeadBar(): HeadBarHost {
  const [start, startRef] = useState<HTMLElement | null>(null);
  const [title, titleRef] = useState<HTMLElement | null>(null);
  const [end, endRef] = useState<HTMLElement | null>(null);
  const [titles, setTitles] = useState(0);

  const holdTitle = useCallback(() => {
    setTitles(count => count + 1);
    return () => setTitles(count => count - 1);
  }, []);

  const parts = useRef<Partial<Record<HeadPlace, HTMLElement | null>>>({});
  const partRefs = useMemo(() => {
    const refOf = (place: HeadPlace) => (element: HTMLElement | null) => { parts.current[place] = element; };
    return { start: refOf('start'), title: refOf('title'), end: refOf('end') };
  }, []);
  const contains = useCallback(
    (element: Node | null) => element !== null && PLACES.some(place => parts.current[place]?.contains(element)), []);

  const head = useMemo<Head>(() => ({ places: { start, title, end }, holdTitle }), [start, title, end, holdTitle]);
  const placeRefs = useMemo(() => ({ start: startRef, title: titleRef, end: endRef }), []);
  return { head, titled: titles > 0, contains, placeRefs, partRefs };
}

/**
 * Offers a head to the control with the given ID, and to no other one inside.
 *
 * <p>An element that sometimes offers a head renders this always, with `null` while it offers none: its content then
 * stays mounted.</p>
 */
export function HeadOffer({ head, to, children }: React.PropsWithChildren<{ head: Head | null; to: string }>) {
  const offer = useMemo(() => (head === null || to === '' ? null : { head, to }), [head, to]);
  return <HeadContext.Provider value={offer}>{children}</HeadContext.Provider>;
}

/**
 * The head offered to the control with the given ID, `null` for none: the control then draws its own.
 */
export function useOfferedHead(controlId: string): Head | null {
  const offer = useContext(HeadContext);
  return offer !== null && offer.to === controlId ? offer.head : null;
}

/**
 * Declares that the calling component gives the title of the head, see {@link Head#holdTitle}.
 *
 * @param head The head the component hands its own one over to, `null` for none.
 * @param titled Whether it has a title.
 */
export function useHeadTitle(head: Head | null, titled: boolean): void {
  const holdTitle = titled ? head?.holdTitle : undefined;
  useLayoutEffect(() => holdTitle?.(), [holdTitle]);
}

/**
 * Renders its children in a place of the given head. Nothing before the bar is rendered, which is before the browser
 * paints.
 */
export function HeadPart({ head, place, children }: React.PropsWithChildren<{ head: Head; place: HeadPlace }>) {
  const container = head.places[place];
  return container === null ? null : createPortal(children, container);
}

/**
 * The name of what is shown, as a title in a head: a heading on one line. Cut off, it shows its full text as tooltip.
 */
export function HeadName({ children, ...props }: React.HTMLAttributes<HTMLHeadingElement>) {
  return <h2 {...props} className={`${HEAD_BAR_CLASS}__name tl-type-heading-sm`}>{children}</h2>;
}

/** The properties of a {@link HeadBar}. */
export interface HeadBarProps {
  /** The state of the bar. */
  bar: HeadBarHost;

  /** The head the receiver is offered itself: its parts stand there, and no bar is drawn. */
  within?: Head | null;

  /** Receives the bar and the element around the commands, e.g. for {@link useBarFocus}. */
  barRef?: (element: HTMLElement | null) => void;

  /** Another class of the bar. */
  className?: string;

  /** The way back. */
  start?: React.ReactNode;

  /** The title while the content gives none. */
  title?: string | null;

  /** The commands of the receiver, behind those of the content. */
  end?: React.ReactNode;
}

/**
 * The bar of a receiver, see {@link useHeadBar}.
 */
export function HeadBar({ bar, within = null, barRef, className, start, title, end }: HeadBarProps) {
  const { placeRefs, partRefs, titled } = bar;
  const named = !titled && !!title;
  useHeadTitle(within, titled || named);

  const endRef = useCallback((element: HTMLElement | null) => {
    partRefs.end(element);
    barRef?.(element);
  }, [partRefs, barRef]);

  const startPart = (
    <div ref={partRefs.start} className={`${HEAD_BAR_CLASS}__start`}>
      {start}
      <div ref={placeRefs.start} className={`${HEAD_BAR_CLASS}__place`} />
    </div>
  );
  const titlePart = (
    <div ref={partRefs.title} className={`${HEAD_BAR_CLASS}__title`}>
      <div ref={placeRefs.title} className={`${HEAD_BAR_CLASS}__place`} />
      {named && <HeadName>{title}</HeadName>}
    </div>
  );
  const endPart = (
    <div ref={endRef} className={`${HEAD_BAR_CLASS}__end`}>
      <div ref={placeRefs.end} className={`${HEAD_BAR_CLASS}__place`} />
      {end}
    </div>
  );

  if (within) {
    return (
      <>
        <HeadPart head={within} place="start">{startPart}</HeadPart>
        <HeadPart head={within} place="title">{titlePart}</HeadPart>
        <HeadPart head={within} place="end">{endPart}</HeadPart>
      </>
    );
  }
  return (
    <div ref={barRef} className={className ? `${HEAD_BAR_CLASS} ${className}` : HEAD_BAR_CLASS}>
      {startPart}
      {titlePart}
      {endPart}
    </div>
  );
}

/**
 * The bar the given element stands in, `null` outside of every one.
 */
export function headBarOf(element: Element | null | undefined): HTMLElement | null {
  return element?.closest<HTMLElement>('.' + HEAD_BAR_CLASS) ?? null;
}
