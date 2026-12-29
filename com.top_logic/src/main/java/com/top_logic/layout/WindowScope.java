/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.io.IOException;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.layout.history.BrowserHistory;
import com.top_logic.mig.html.layout.ComponentName;

/**
 * A representative of a browser window.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface WindowScope extends BrowserHistory {

	/**
	 * The (internal, technical) name of the window.
	 */
	ComponentName getName();

	/**
	 * Returns the opener window of this window or <code>null</code> if it is
	 * the main window. It is expected that the window of the document
	 * represented by the {@link #getTopLevelFrameScope() top frame scope} of
	 * the returned opener is the client side window which has opened this
	 * window.
	 */
	public WindowScope getOpener();

	/**
	 * Returns the frame scope corresponding to the top level document displayed
	 * in the window represented by this {@link WindowScope}.
	 * 
	 * <p>
	 * Must not be called before the {@link WindowScope} has a client side
	 * representation.
	 * </p>
	 */
	public FrameScope getTopLevelFrameScope();

	/**
	 * This method returns a client-side reference from the
	 * {@link #getTopLevelFrameScope() top level frame scope} of this
	 * {@link WindowScope} to the top level {@link FrameScope} of the given
	 * <code>openedWindow</code>.
	 * 
	 * @param out
	 *        the {@link Appendable} to append reference to. never
	 *        <code>null</code>.
	 * @param openedWindow
	 *        a window opened by this window, i.e.
	 *        {@link WindowScope#getOpener()} applied in
	 *        <code>openedWindow</code> returns this {@link WindowScope}.
	 * 
	 * @return a reference to the given {@link Appendable}
	 * 
	 * @throws IOException
	 *         iff the given {@link Appendable} throws some
	 */
	public <T extends Appendable> T appendReference(T out, WindowScope openedWindow) throws IOException;

	/**
	 * Appends a Javascript command to close all windows which were opened by
	 * this window
	 * 
	 * @param <T>
	 *        the concrete type of the {@link Appendable} to add the command to.
	 * @param out
	 *        the stream to write the command to.
	 * @param source
	 *        the {@link FrameScope} which represents the client side document to render
	 *        the command in.
	 * 
	 * @return a reference to the given {@link Appendable}
	 * 
	 * @throws IOException
	 *         iff the given {@link Appendable} throws some.
	 */
	public <T extends Appendable> T appendCloseAllWindowsCommand(T out, FrameScope source) throws IOException;
	
	/**
	 * Delivers the given {@link BinaryData} to the client
	 * 
	 * @param data
	 *        the item to offer the user for download
	 * @param showInline
	 *        whether the browser should try to open the content inline or
	 *        directly offer for download
	 */
	public void deliverContent(BinaryDataSource data, boolean showInline);

	/**
	 * Delivers the given {@link BinaryData} as download.
	 * 
	 * @see #deliverContent(BinaryDataSource, boolean)
	 */
	default void deliverContent(BinaryDataSource data) {
		deliverContent(data, false);
	}

	/**
	 * Delivers the given {@link BinaryData} displayed inline.
	 *
	 * @see #deliverContent(BinaryDataSource, boolean)
	 */
	default void deliverContentInline(BinaryDataSource data) {
		deliverContent(data, true);
	}

	/**
	 * The page title shown in the browser tab and title bar of this window.
	 * 
	 * @see #setPageTitle(String)
	 */
	String getPageTitle();

	/**
	 * Sets the page title shown in the browser tab and title bar of this window.
	 *
	 * <p>
	 * The title is sent literally to the browser. Pass <code>null</code> or the empty string to
	 * clear the title. To restore the title configured for the window,
	 * the caller must pass the resolved default string.
	 * </p>
	 * 
	 * @see #getPageTitle()
	 */
	void setPageTitle(String title);

}
