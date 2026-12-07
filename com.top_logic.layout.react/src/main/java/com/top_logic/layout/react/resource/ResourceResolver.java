/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.resource;

import java.util.List;

/**
 * Resolves a {@link ResourceConfig} declaration to the concrete context-relative URL(s) to emit.
 *
 * <p>
 * A resolved URL may differ from the declared resource path, e.g. by a content version in its
 * query string (see {@link DefaultResourceResolver}). The resolved URL changes when the resource
 * content changes, so all references to one resource on a page must use a single resolved URL.
 * </p>
 */
public interface ResourceResolver {

	/**
	 * Resolves the given resource declaration.
	 *
	 * @param resource
	 *        The declared resource.
	 * @return The context-relative URLs to emit, in order; empty when the resource resolves to
	 *         nothing.
	 */
	List<String> resolve(ResourceConfig resource);

	/**
	 * Resolves a single resource path, as {@link #resolve(ResourceConfig)} resolves the path of a
	 * script or stylesheet declaration.
	 *
	 * <p>
	 * For a resource a page loads outside the registered {@link ResourceConfig declarations}, e.g.
	 * a script that boots the registered ones into a page that is not a React page.
	 * </p>
	 *
	 * @param resource
	 *        The context-relative path of the resource, a {@code webjar:} reference or an absolute
	 *        URL.
	 * @return The URL to emit, context-relative for a context-relative path.
	 */
	String resolvePath(String resource);

}
