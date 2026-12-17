/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

/**
 * What a library is used for.
 */
public enum Area {

	/** The library is part of the delivery of some module. */
	PRODUCTION("production"),

	/** The library is only used to build and test the modules. */
	BUILD("build");

	private final String _id;

	private Area(String id) {
		_id = id;
	}

	/**
	 * The name of this area in files and file names.
	 */
	public String getId() {
		return _id;
	}

}
