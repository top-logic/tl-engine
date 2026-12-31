/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;

import test.com.top_logic.layout.view.command.AnsweredDialogs;

import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.form.StateHandler;

/**
 * A window with a channel whose value a form with unsaved input depends on: every change of the
 * channel asks the user what happens to the input.
 *
 * <p>
 * The tests let an input of the window write the channel, and compare what the input shows with
 * what the channel holds before and after the question is answered.
 * </p>
 */
public class VetoFixture {

	/** The dialogs of the window. */
	public final AnsweredDialogs dialogs = new AnsweredDialogs();

	/** The context the tested input is displayed in. */
	public final ViewContext context;

	/** The unsaved input of the form. */
	public final UnsavedInput form = new UnsavedInput();

	/** Whether the channels refuse every change finally, without a question. */
	public boolean refuseFinally;

	/**
	 * Creates a {@link VetoFixture}.
	 */
	public VetoFixture() {
		SSEUpdateQueue queue = new SSEUpdateQueue();
		queue.setDialogManager(dialogs);
		context = new DefaultViewContext(new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")));
	}

	/**
	 * A channel with the given value, on which the form with the unsaved input depends.
	 */
	public ViewChannel channel(String name, Object value) {
		DefaultViewChannel channel = new DefaultViewChannel(name);
		channel.set(value);
		dependOn(channel);
		return channel;
	}

	/**
	 * Lets the form with the unsaved input depend on the given channel.
	 */
	public void dependOn(ViewChannel channel) {
		channel.addVetoListener((sender, oldValue, newValue) -> {
			if (refuseFinally) {
				throw new Refused();
			}
			return form.isDirty() ? List.<StateHandler> of(form) : List.<StateHandler> of();
		});
	}

	/**
	 * The final refusal of a change.
	 */
	public static class Refused extends RuntimeException {
		// Identified by its type.
	}

	/**
	 * Input the user has not saved.
	 */
	public static class UnsavedInput implements StateHandler {

		private boolean _dirty = true;

		/** Lets the user enter something again. */
		public void edit() {
			_dirty = true;
		}

		@Override
		public boolean isDirty() {
			return _dirty;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			_dirty = false;
		}

		@Override
		public void executeDiscard() {
			_dirty = false;
		}

		@Override
		public String getDescription() {
			return "form";
		}
	}

}
