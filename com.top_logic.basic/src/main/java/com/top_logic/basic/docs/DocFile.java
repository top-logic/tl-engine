/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

/**
 * A file listed by a {@link DocSource}.
 *
 * @param path
 *        The path of the file relative to the root of its {@link DocSource}, with {@code /} as
 *        separator, e.g. {@code views/tables.md}.
 * @param module
 *        The module the file comes from, {@code null} if it cannot be told.
 * @param location
 *        Where the file is found in its {@link DocSource}, e.g. its path on the class path or its
 *        web application resource name, to find it in the sources.
 */
public record DocFile(String path, String module, String location) {
	// Pure data.
}
