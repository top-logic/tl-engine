/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.UnaryOperator;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.TupleFactory;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.DiscoverRight;

/**
 * {@link ValueConverter} converting a script value to the message of a failed
 * {@link ConstraintCheck}.
 *
 * <ul>
 * <li><code>null</code> and <code>true</code> report success (no message).</li>
 * <li>A {@link ResKey} is the internationalized reason of the failure.</li>
 * <li>A text is used as reason that is not internationalized.</li>
 * <li>Every other value (e.g. <code>false</code>) reports a failure with a general reason.</li>
 * </ul>
 *
 * <p>
 * Since a check sees all objects, the arguments of the message that the current user may not
 * discover are replaced by a placeholder, see {@link #maskUndiscoverable(ResKey)}. A message
 * rendered to a text inside the script is not masked.
 * </p>
 *
 * @see ScriptConversion
 * @see ConstraintCheck#check(TLObject, com.top_logic.model.TLStructuredTypePart)
 */
public final class ToConstraintMessage implements ValueConverter {

	/** Singleton {@link ToConstraintMessage} instance. */
	public static final ToConstraintMessage INSTANCE = new ToConstraintMessage();

	private ToConstraintMessage() {
		// Singleton constructor.
	}

	@Override
	public ResKey fromScript(Object scriptValue) {
		return maskUndiscoverable(toMessage(scriptValue));
	}

	private static ResKey toMessage(Object result) {
		if (result == null || Boolean.TRUE.equals(result)) {
			return null;
		}
		if (result instanceof ResKey) {
			return (ResKey) result;
		} else if (result instanceof String) {
			return ResKey.text((String) result);
		} else {
			return I18NConstants.ERROR_INVALID_VALUE;
		}
	}

	/**
	 * Replaces every argument of the given message that the current user may not discover by
	 * {@link I18NConstants#MASKED_OBJECT}, also in nested messages.
	 * 
	 * @param message
	 *        The message to mask, may be <code>null</code>.
	 * @return The given message, if nothing had to be masked, otherwise a copy with masked
	 *         arguments.
	 */
	@FrameworkInternal
	public static ResKey maskUndiscoverable(ResKey message) {
		return maskUndiscoverable(message, UnaryOperator.identity());
	}

	/**
	 * Like {@link #maskUndiscoverable(ResKey)}, for a message whose other values are not known to be
	 * visible to the current user either.
	 * 
	 * @param message
	 *        The message to mask, may be <code>null</code>.
	 * @param values
	 *        Delivers the replacement of each argument that is neither an object, nor a nested
	 *        message with a key, nor a collection of arguments - or the argument itself to keep it.
	 * @return The given message, if nothing had to be masked, otherwise a copy with masked
	 *         arguments.
	 */
	@FrameworkInternal
	public static ResKey maskUndiscoverable(ResKey message, UnaryOperator<Object> values) {
		if (message == null) {
			return null;
		}
		Object[] arguments = message.arguments();
		if (arguments == null || arguments.length == 0) {
			return message;
		}
		Object[] masked = new Object[arguments.length];
		boolean changed = false;
		for (int n = 0; n < arguments.length; n++) {
			Object argument = arguments[n];
			masked[n] = maskArgument(argument, values);
			changed |= masked[n] != argument;
		}
		return changed ? message.plain().asResKeyN().fill(masked) : message;
	}

	/**
	 * Replaces every object the current user may not discover by {@link I18NConstants#MASKED_OBJECT}.
	 * 
	 * @param objects
	 *        The objects to name in a message.
	 * @return The given objects, if nothing had to be masked, otherwise a copy with masked elements.
	 */
	@FrameworkInternal
	public static List<?> maskUndiscoverable(List<?> objects) {
		return (List<?>) maskElements(objects, objects, UnaryOperator.identity());
	}

	private static Object maskArgument(Object argument, UnaryOperator<Object> values) {
		if (argument instanceof TLObject object) {
			return DiscoverRight.isDiscoverable(object) ? argument : I18NConstants.MASKED_OBJECT;
		} else if (argument instanceof ResKey nested) {
			return nested.hasKey() ? maskUndiscoverable(nested, values) : values.apply(nested);
		} else if (argument instanceof Collection<?> collection) {
			return maskElements(argument, collection, values);
		} else if (argument instanceof TupleFactory.Tuple tuple) {
			// Rendered element-wise like a collection.
			return maskElements(argument, Arrays.asList(TupleFactory.toArray(tuple)), values);
		} else if (argument instanceof Object[] array) {
			Object[] result = new Object[array.length];
			boolean changed = false;
			for (int n = 0; n < array.length; n++) {
				result[n] = maskArgument(array[n], values);
				changed |= result[n] != array[n];
			}
			return changed ? result : argument;
		}
		return values.apply(argument);
	}

	private static Object maskElements(Object original, Collection<?> elements,
			UnaryOperator<Object> values) {
		List<Object> result = new ArrayList<>(elements.size());
		boolean changed = false;
		for (Object element : elements) {
			Object maskedElement = maskArgument(element, values);
			changed |= maskedElement != element;
			result.add(maskedElement);
		}
		return changed ? result : original;
	}

}
