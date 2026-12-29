/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.List;

import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;

/**
 * Configuration of one {@code <drop>} of an element: which dragged objects it accepts, when it
 * applies, and what it does.
 *
 * <p>
 * The dragged objects are the list {@value #OBJECTS_ARGUMENT}, or the one named by {@link #getAs()},
 * for the {@link #getRefuseIf() refusal function} and the {@link #getActions() actions}. Files
 * dragged from outside the browser are never given to a {@code <drop>}, but to a
 * {@link FileDropConfig}.
 * </p>
 *
 * @see DropBinding
 */
@TagName(DropConfig.TAG_NAME)
public interface DropConfig extends DropOperationConfig {

	/** The tag a {@link DropConfig} is written with in a list of drops. */
	String TAG_NAME = "drop";

	/** Configuration name for {@link #getAccept()}. */
	String ACCEPT = "accept";

	/** Name of the argument holding the dropped objects when no other {@link #getAs() name} is given. */
	String OBJECTS_ARGUMENT = "objects";

	/**
	 * The name of the argument holding the dropped objects, the main argument of the
	 * {@link #getActions() actions} and a variable of the {@link #getRefuseIf() refusal function}.
	 *
	 * <p>
	 * Without a name, the argument is called {@value #OBJECTS_ARGUMENT}.
	 * </p>
	 */
	@Override
	@Name(AS)
	@Nullable
	String getAs();

	/**
	 * The {@link DragConfig#getKind() kinds} of the drags this drop accepts.
	 *
	 * <p>
	 * Empty (default), the drop accepts every drag, of any kind or none. Otherwise it accepts
	 * exactly the drags of a listed kind; a drag without a kind is then refused. The client is told
	 * the accepted kinds, so a drag the drop cannot take is not offered to it in the first place.
	 * Which objects the drop takes beyond that - for instance only those of a certain model type -
	 * is decided by the {@link #getRefuseIf() refusal function}.
	 * </p>
	 */
	@Name(ACCEPT)
	@Format(CommaSeparatedStrings.class)
	List<String> getAccept();

}
