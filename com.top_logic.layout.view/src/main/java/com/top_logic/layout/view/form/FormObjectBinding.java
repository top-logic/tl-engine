/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.List;

import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * Binds a channel of a view embedded in a form to the object the form shows.
 *
 * <p>
 * The channel holds the {@link FormModel#getBaseObject() object the form shows}, not the buffer
 * holding the values entered: the stored object, or the new object for a form of an object that is
 * not stored yet. Its value therefore changes when the form shows another object, not while values
 * are typed, and not when the form enters or leaves edit mode.
 * </p>
 *
 * <p>
 * The channel cannot be written by the embedded view: it is a {@link DerivedViewChannel} without
 * reverse function over a channel of this binding, which follows the form.
 * </p>
 */
public final class FormObjectBinding implements FormModelListener {

	private final FormModel _form;

	private final FormObject _object;

	private final DerivedViewChannel _channel;

	private boolean _released;

	private FormObjectBinding(String name, FormModel form) {
		_form = form;
		_object = new FormObject(name);
		_object.follow(form == null ? null : form.getBaseObject());
		_channel = new DerivedViewChannel(name);
		_channel.bind(List.of(_object), args -> args[0]);
		if (form != null) {
			form.addFormModelListener(this);
		}
	}

	/**
	 * Registers a channel holding the object of the given form in the given context.
	 *
	 * <p>
	 * The channel stays bound to the form until the binding is {@link #release() released}, which
	 * the caller does when the control built in the given context is disposed.
	 * </p>
	 *
	 * @param context
	 *        The context of the embedded view, in which the channel is registered.
	 * @param name
	 *        The name of the channel in the embedded view.
	 * @param form
	 *        The form whose object the channel holds, {@code null} for a channel without object.
	 * @return The binding to release when the embedded view is disposed.
	 */
	public static FormObjectBinding register(ViewContext context, String name, FormModel form) {
		FormObjectBinding result = new FormObjectBinding(name, form);
		context.registerChannel(name, result.getChannel());
		return result;
	}

	/**
	 * The channel holding the object of the form.
	 */
	public ViewChannel getChannel() {
		return _channel;
	}

	@Override
	public void onFormStateChanged(FormModel source) {
		if (_released) {
			// A form notifies a snapshot of its listeners.
			return;
		}
		// Unchanged for a change of the mode or a reset of the entered values: no notification.
		_object.follow(_form.getBaseObject());
	}

	/**
	 * Stops following the form.
	 */
	public void release() {
		if (_released) {
			return;
		}
		_released = true;
		if (_form != null) {
			_form.removeFormModelListener(this);
		}
		_channel.release();
	}

	/**
	 * The channel following the object of the form.
	 */
	private static final class FormObject extends DefaultViewChannel {

		FormObject(String name) {
			super(name);
		}

		/**
		 * Takes the object the form shows, without asking about unsaved changes: the form shows it
		 * already.
		 */
		void follow(Object object) {
			replace(object);
		}
	}

}
