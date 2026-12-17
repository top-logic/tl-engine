/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

/**
 * Something that makes a {@link DependencyReport} incomplete.
 *
 * @param subject
 *        The module or library concerned.
 * @param message
 *        What could not be determined, and why.
 */
public record Problem(String subject, String message) {
	// Pure data.
}
