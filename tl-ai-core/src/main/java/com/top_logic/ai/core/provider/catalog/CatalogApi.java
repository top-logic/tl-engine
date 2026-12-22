/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.ai.core.provider.LLMProviderConfig;

/**
 * Declares that an {@link LLMProviderConfig} implementation serves the {@link CatalogProvider}s of
 * the model catalog that speak the given API interface.
 *
 * <p>
 * Adding a provider offers each catalog provider whose {@link CatalogProvider#npm() API interface}
 * a provider class declares, see {@link ProviderOptions}. The configuration created for it is
 * prefilled from the catalog, see {@link CatalogProviderTemplate}.
 * </p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(CatalogApis.class)
public @interface CatalogApi {

	/**
	 * The {@link CatalogProvider#npm() API interface} served, e.g.
	 * <code>@ai-sdk/openai-compatible</code>.
	 */
	String npm();

	/**
	 * The base URL of a provider of this API interface for which the catalog gives
	 * {@link CatalogProvider#api() none}, e.g. the address of the vendor whose own API the interface
	 * is, including the version of the API, e.g. <code>https://api.openai.com/v1</code>.
	 *
	 * <p>
	 * Empty: a catalog provider without base URL is served only if the provider class does not need
	 * one, i.e. it derives the address itself or has a default.
	 * </p>
	 */
	String url() default "";
}
