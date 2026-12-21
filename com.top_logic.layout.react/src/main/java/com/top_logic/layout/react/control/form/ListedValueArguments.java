/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.function.ToIntFunction;

import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.layout.react.control.ReactCommand;

/**
 * Arguments of a command working on one of the values a field displays as a list, which either its
 * {@link #getKey() key} or its {@link #getIndex() position} names.
 *
 * <p>
 * A browser names the value by its key: the list it displays may be behind the one of the server,
 * so a position could be the one of another value by the time the command arrives. A key designates
 * the same value for as long as the field displays it, and none afterwards. It holds only for the
 * control that issued it, so a recorded step names the value by its position, see
 * {@link #recordPosition(ReactCommand, ToIntFunction)}.
 * </p>
 */
@Abstract
public interface ListedValueArguments extends ReactCommand {

	/** @see #getKey() */
	String KEY = "key";

	/** @see #getIndex() */
	String INDEX = "index";

	/** The {@link #getIndex() position} of a value the field does not display. */
	int NO_INDEX = -1;

	/**
	 * The key the control displays the value under, absent where its position names the value.
	 */
	@Name(KEY)
	@Nullable
	String getKey();

	/** @see #getKey() */
	void setKey(String value);

	/**
	 * The position of the value, counted from {@code 0}; ignored where a key names the value.
	 */
	@Name(INDEX)
	@IntDefault(NO_INDEX)
	int getIndex();

	/** @see #getIndex() */
	void setIndex(int value);

	/**
	 * The position of the value the given arguments name.
	 *
	 * @param positionOfKey
	 *        Finds the position of the value displayed under a key, a negative number for a key no
	 *        value is displayed under.
	 * @return The position, which may be none the field displays a value at.
	 */
	static int position(ListedValueArguments arguments, ToIntFunction<String> positionOfKey) {
		String key = arguments.getKey();
		return key == null ? arguments.getIndex() : positionOfKey.applyAsInt(key);
	}

	/**
	 * Replaces the key in the given command by the position of the value, the replay-stable form of
	 * a recorded step. A command of another kind stays as it is.
	 *
	 * @param positionOfKey
	 *        See {@link #position(ListedValueArguments, ToIntFunction)}.
	 */
	static void recordPosition(ReactCommand command, ToIntFunction<String> positionOfKey) {
		if (command instanceof ListedValueArguments arguments && arguments.getKey() != null) {
			arguments.setIndex(position(arguments, positionOfKey));
			arguments.setKey(null);
		}
	}

}
