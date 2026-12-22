/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import com.top_logic.layout.react.ReactContext;

/**
 * A {@link ReactControl} that draws nothing in the browser.
 *
 * <p>
 * Base class for a control that exists for its server-side life cycle only: it lives exactly as
 * long as the view that creates it, and it learns when that view comes on screen
 * ({@link #onAttach()}) and leaves it ({@link #onDetach()}). A subclass does its work in these
 * hooks and in cleanup actions ({@link #addCleanupAction(Runnable)}).
 * </p>
 *
 * <p>
 * The client module {@value #REACT_MODULE} renders nothing.
 * </p>
 */
public class InvisibleReactControl extends ReactControl {

	/**
	 * The client module that renders nothing.
	 */
	public static final String REACT_MODULE = "TLInvisible";

	/**
	 * Creates a {@link InvisibleReactControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 */
	public InvisibleReactControl(ReactContext context) {
		super(context, null, REACT_MODULE);
	}

	/** Structural: an invisible helper, left out of the headless projection. */
	@Override
	public boolean scriptingTransparent() {
		return true;
	}

}
