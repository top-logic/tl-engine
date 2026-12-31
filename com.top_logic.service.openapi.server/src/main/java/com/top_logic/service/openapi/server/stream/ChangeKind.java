/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import com.top_logic.basic.config.CommaSeparatedEnum;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.element.changelog.model.Change;
import com.top_logic.element.changelog.model.Creation;
import com.top_logic.element.changelog.model.Deletion;

/**
 * What has happened to an object that is observed by an {@link EventSource}.
 */
@Label("Kind of change")
public enum ChangeKind implements ExternallyNamed {

	/** The object has been created. */
	CREATED("created"),

	/** An attribute of the object has been changed. */
	CHANGED("changed"),

	/** The object has been deleted. */
	DELETED("deleted");

	private final String _externalName;

	ChangeKind(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

	/**
	 * The kind of the given change.
	 */
	static ChangeKind of(Change change) {
		return change instanceof Creation ? CREATED : change instanceof Deletion ? DELETED : CHANGED;
	}

	/**
	 * Format of a list of {@link ChangeKind}s.
	 */
	public static class ListFormat extends CommaSeparatedEnum<ChangeKind> {

		/** Creates a {@link ListFormat}. */
		public ListFormat() {
			super(ChangeKind.class);
		}
	}

}
