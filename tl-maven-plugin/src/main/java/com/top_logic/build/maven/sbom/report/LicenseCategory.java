/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Category of licenses with similar conditions, from the most permissive one to the strictest one.
 *
 * @see LicenseCategories
 */
public enum LicenseCategory {

	/** Use in any software, only notices are required. */
	PERMISSIVE("permissive", "Permissive"),

	/** Modifications of the library itself must be published under its license. */
	WEAK_COPYLEFT("weak-copyleft", "Weak copyleft"),

	/** Software containing the library must be published under its license. */
	STRONG_COPYLEFT("strong-copyleft", "Strong copyleft"),

	/** Proprietary license, or one with restrictions on the use of the software. */
	OTHER("other", "Other/proprietary"),

	/** There is no license, or one that is not assigned to a category. */
	UNDETERMINED("undetermined", "Missing/undetermined");

	private final String _id;

	private final String _label;

	private LicenseCategory(String id, String label) {
		_id = id;
		_label = label;
	}

	/**
	 * The name of this category in files and parameters.
	 */
	public String getId() {
		return _id;
	}

	/**
	 * The text displayed for this category.
	 */
	public String getLabel() {
		return _label;
	}

	/**
	 * Whether a library of this category must be examined before it is delivered.
	 */
	public boolean isCritical() {
		return compareTo(STRONG_COPYLEFT) >= 0;
	}

	/**
	 * The category that applies if both licenses must be complied with.
	 */
	public LicenseCategory and(LicenseCategory other) {
		return compareTo(other) >= 0 ? this : other;
	}

	/**
	 * The category that applies if one of the licenses can be chosen.
	 */
	public LicenseCategory or(LicenseCategory other) {
		return compareTo(other) <= 0 ? this : other;
	}

	/**
	 * The category with the given {@link #getId() name}.
	 *
	 * @throws IllegalArgumentException
	 *         If there is none. The message names the valid ones.
	 */
	public static LicenseCategory byId(String id) {
		return Arrays.stream(values())
			.filter(category -> category.getId().equals(id))
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("Unknown license category '" + id + "', expected one of: "
				+ Arrays.stream(values()).map(LicenseCategory::getId).collect(Collectors.joining(", "))));
	}

}
