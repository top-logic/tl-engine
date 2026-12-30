/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.List;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.base.locking.token.TokenService;
import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tells the user something in passing - that what they asked for happened, or why it did not.
 *
 * <p>
 * The message goes to the {@link ErrorSink} of the window being served, which shows it where the
 * user is looking. A context without a sink - a command running outside a window - says nothing
 * rather than failing.
 * </p>
 */
public class ViewMessages {

	/**
	 * Reports that something the user asked for has happened.
	 */
	public static void info(ReactContext context, ResKey message) {
		show(context, message, ErrorSink::showInfo);
	}

	/**
	 * Reports something the user should be aware of without it having stopped them.
	 */
	public static void warning(ReactContext context, ResKey message) {
		show(context, message, ErrorSink::showWarning);
	}

	/**
	 * Reports something the user should be aware of without it having stopped them, with details
	 * listed below the message.
	 */
	public static void warning(ReactContext context, ResKey message, List<ResKey> details) {
		TopLogicException warning = TopLogicException.warning(message);
		warning.initCause(CommandErrors.error(details.get(0), details.subList(1, details.size())));
		CommandErrors.show(context == null ? null : context.getErrorSink(), warning);
	}

	/**
	 * Reports that something the user asked for did not happen.
	 */
	public static void error(ReactContext context, ResKey message) {
		show(context, message, ErrorSink::showError);
	}

	/**
	 * Reports that something the user asked for did not happen, and what stood in the way.
	 *
	 * @param details
	 *        Listed below the message: what went wrong underneath - typically the message of an
	 *        exception, which says something to whoever reports the problem even when it says little
	 *        to the user.
	 */
	public static void error(ReactContext context, ResKey message, ResKey details) {
		CommandErrors.show(context == null ? null : context.getErrorSink(),
			CommandErrors.error(message, List.of(details)));
	}

	/**
	 * Reports that an object was not edited, because someone else holds its lock.
	 *
	 * @param title
	 *        What became of the user's edit, e.g. that the object is shown read-only.
	 * @param conflict
	 *        The failure of acquiring the lock, whose details say who holds it (where the
	 *        application reports the holder of a lock).
	 */
	public static void lockConflict(ReactContext context, ResKey title, TopLogicException conflict) {
		TopLogicException info = new TopLogicException(title);
		info.initDetails(conflict.getDetails());
		info.initSeverity(ErrorSeverity.INFO);
		CommandErrors.show(context == null ? null : context.getErrorSink(), info);
	}

	/**
	 * The given lock conflict with a message naming the type and the label of the object, for an edit
	 * of several objects, where "the selected object" does not tell which one is locked.
	 *
	 * <p>
	 * An object the current user may not discover is not named. Neither is one in a message the
	 * application's {@link TokenService} has created in its own way.
	 * </p>
	 *
	 * @param conflict
	 *        The failure of acquiring the lock of the object.
	 * @param object
	 *        The object the user wanted to edit.
	 * @return The conflict to report, the given one if the object is not named.
	 */
	public static TopLogicException namingObject(TopLogicException conflict, TLObject object) {
		ResKey message = conflict.getErrorKey();
		if (!message.hasKey() || !ModelAccessRights.getInstance().isDiscoverAllowed(object)) {
			return conflict;
		}
		String key = message.getKey();
		TLStructuredType type = object.tType();
		ResKey naming;
		if (key.equals(com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT_OWN.getKey())) {
			naming = I18NConstants.ERROR_LOCK_CONFLICT_OWN__TYPE_OBJECT.fill(type, object);
		} else if (key.equals(com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT.getKey())) {
			naming = I18NConstants.ERROR_LOCK_CONFLICT__TYPE_OBJECT.fill(type, object);
		} else if (key.equals(
			com.top_logic.base.locking.token.I18NConstants.ERROR_LOCK_CONFLICT__OWNER_TIMEOUT_NODE.getKey())) {
			naming = I18NConstants.ERROR_LOCK_CONFLICT__TYPE_OBJECT_OWNER.fill(type, object, message.arguments()[0]);
		} else {
			return conflict;
		}
		TopLogicException result = new TopLogicException(naming);
		// As the cause, it would be listed below the message.
		result.addSuppressed(conflict);
		result.initSeverity(conflict.getSeverity());
		return result;
	}

	private static void show(ReactContext context, ResKey message, Report report) {
		ErrorSink sink = context == null ? null : context.getErrorSink();
		if (sink == null) {
			return;
		}
		report.to(sink, Fragments.text(Resources.getInstance().getString(message)));
	}

	/**
	 * One of the {@link ErrorSink} methods, so that the three kinds of message differ in nothing
	 * but which of them is called.
	 */
	private interface Report {
		/**
		 * Shows the given content on the given sink.
		 */
		void to(ErrorSink sink, HTMLFragment content);
	}

}
