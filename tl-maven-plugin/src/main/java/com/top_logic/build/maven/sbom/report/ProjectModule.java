/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.Property;

import com.top_logic.build.maven.sbom.Library;

/**
 * A module of the project a {@link DependencyReport} describes.
 *
 * @param library
 *        The description of the module.
 * @param delivered
 *        Whether the module is part of a delivery. What a module that is not delivered requires is
 *        only used to build and test.
 * @param reason
 *        Why the module is classified this way.
 */
public record ProjectModule(Library library, boolean delivered, String reason) {

	/**
	 * Name of the {@link Property} marking a component that is a module of the project described and
	 * no library. The value is {@link #DELIVERED} or {@link #NOT_DELIVERED}.
	 */
	public static final String MODULE_PROPERTY = "toplogic:module";

	/** Value of the {@link #MODULE_PROPERTY} of a module that is part of a delivery. */
	public static final String DELIVERED = "delivered";

	/** Value of the {@link #MODULE_PROPERTY} of a module that is not part of any delivery. */
	public static final String NOT_DELIVERED = "not delivered";

	/**
	 * Creates a {@link ProjectModule}, whose component gets the {@link #MODULE_PROPERTY}.
	 */
	public ProjectModule {
		library.getComponent().addProperty(new Property(MODULE_PROPERTY, delivered ? DELIVERED : NOT_DELIVERED));
	}

	/**
	 * Whether the given component of a bill of materials is a module of the project described.
	 */
	static boolean isModule(Component component) {
		return Library.property(component.getProperties(), MODULE_PROPERTY) != null;
	}

	/**
	 * The name of the module in the report.
	 */
	public String name() {
		return library.getComponent().getName();
	}

}
