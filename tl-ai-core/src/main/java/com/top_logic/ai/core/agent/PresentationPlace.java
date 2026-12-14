/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.ai.tool.api.ToolExecutionContext;

/**
 * The place beside the conversation where a tool shows the user what it made, such as a document.
 *
 * <p>
 * Where that place is - a channel of the page the run's chat is on - is known only to the module
 * that renders the chat, and this module does not depend on it. That module
 * {@link #install(PresentationPlace) installs} its implementation when it starts; without one no
 * run has a place.
 * </p>
 *
 * @see RunWindow The same pattern for the browser window of a run.
 */
public interface PresentationPlace {

	/**
	 * The answer of a run without a place, when no implementation is installed.
	 */
	String NO_PLACE = "No page is attached to this run, so there is nothing to show on. Answer in text instead.";

	/**
	 * Why the given run has no place to show anything, or <code>null</code> when it has one.
	 *
	 * <p>
	 * A tool that shows what it made names this as its {@code unavailable} reason, so that a run
	 * without a place is not offered the tool.
	 * </p>
	 *
	 * @param context
	 *        The run.
	 * @return The reason, phrased for the model, or <code>null</code>.
	 */
	String noPlace(ToolExecutionContext context);

	/**
	 * Shows the given value beside the conversation of the given run.
	 *
	 * @param value
	 *        What to show; readable by the acting user.
	 * @param context
	 *        The run.
	 * @return <code>null</code> when the user now sees the value, otherwise the sentence the model
	 *         is answered with instead.
	 */
	String show(Object value, ToolContext context);

	/**
	 * The installed implementation; one that offers no place when none is installed.
	 */
	static PresentationPlace get() {
		PresentationPlace installed = Holder.INSTALLED;
		return installed == null ? Holder.NONE : installed;
	}

	/**
	 * Installs the implementation, or removes it with <code>null</code>.
	 */
	static void install(PresentationPlace implementation) {
		Holder.INSTALLED = implementation;
	}

	/**
	 * Holds the {@link #install(PresentationPlace) installed} implementation.
	 */
	final class Holder {

		static final PresentationPlace NONE = new PresentationPlace() {
			@Override
			public String noPlace(ToolExecutionContext context) {
				return NO_PLACE;
			}

			@Override
			public String show(Object value, ToolContext context) {
				return NO_PLACE;
			}
		};

		static volatile PresentationPlace INSTALLED;

		private Holder() {
			// Holder only.
		}
	}
}
