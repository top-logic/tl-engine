// Whether content is displayed: which of the mounted controls the user can currently see.
//
// Many containers keep content mounted that they do not display - a collapsed section, the list behind the detail
// covering it, a hidden control -, so that it keeps its state and goes on receiving its updates. Content whose effect
// reaches beyond its own element - a title naming the element around it - has to know, since it must not act while
// nobody sees it.

import React, { createContext, useContext } from 'react';

/** Whether the content rendered inside is displayed. */
const DisplayedContext = createContext<boolean>(true);

/**
 * Whether the calling control is displayed: no container around it keeps it mounted without displaying it (see
 * {@link DisplayedRegion}), and it is not hidden itself.
 *
 * It tells what the containers decided, not whether the control is scrolled into view.
 */
export function useDisplayed(): boolean {
  return useContext(DisplayedContext);
}

/**
 * Tells the children rendered inside whether they are displayed. Nothing in a region that is not displayed is
 * displayed, whatever the regions inside say.
 *
 * Provided by every container that keeps content mounted while it does not display it. The state `hidden` every
 * control carries (`ControlState`) needs no region of its own: the bridge provides it around each control. The region is
 * there in both cases, so that displaying the content and hiding it keeps it mounted.
 *
 * @param displayed Whether the container displays the children.
 */
export const DisplayedRegion: React.FC<{ displayed: boolean; children?: React.ReactNode }> =
  ({ displayed, children }) => {
    const outer = useDisplayed();
    return React.createElement(DisplayedContext.Provider, { value: outer && displayed }, children);
  };
