/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.schema.setup.config;

import com.top_logic.basic.Log;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.db.schema.setup.SchemaSetup;

/**
 * Algorithm that adds type definitions to a {@link SchemaConfiguration} while it is resolved.
 *
 * <p>
 * The contributed definitions are part of the {@link SchemaSetup#resolve(InstantiationContext)
 * resolved} configuration, as if they were read from a resource listed in
 * {@link SchemaConfiguration#getDeclarations()}. Table creation, the schema stored in the database
 * and the running application therefore use the same definitions. In contrast, a
 * {@link TypeProvider} adds types to a type repository only.
 * </p>
 *
 * <p>
 * An instance contributes to the schema of a single {@link SchemaSetup}, which may be resolved
 * several times, also concurrently. An implementation may therefore keep an expensive result.
 * </p>
 *
 * @see SchemaConfiguration#getContributors()
 */
public interface SchemaContributor {

	/**
	 * Adds definitions to the given schema.
	 *
	 * @param log
	 *        The {@link Log} to report errors to.
	 * @param schema
	 *        The schema to modify. All types from {@link SchemaConfiguration#getDeclarations()} are
	 *        contained in its {@link SchemaConfiguration#getMetaObjects()}.
	 */
	void contribute(Log log, SchemaConfiguration schema);

}
