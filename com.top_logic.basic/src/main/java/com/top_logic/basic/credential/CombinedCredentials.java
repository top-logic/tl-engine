/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.util.List;

import com.top_logic.basic.util.ResKey;

/**
 * {@link CredentialProvider} adding the credentials of several providers to each request.
 *
 * <p>
 * Each request is authenticated by all providers in their order, so that e.g. an API key in one
 * header and a gateway token in another are sent together. A provider setting a header set by a
 * provider before it replaces that value.
 * </p>
 *
 * @see Authentications#create(com.top_logic.basic.config.InstantiationContext, String, List, String,
 *      String)
 */
public class CombinedCredentials implements CredentialProvider {

	private final List<CredentialProvider> _providers;

	/**
	 * Creates a {@link CombinedCredentials}.
	 *
	 * @param providers
	 *        The providers authenticating each request, in the order they are asked.
	 */
	public CombinedCredentials(List<? extends CredentialProvider> providers) {
		_providers = List.copyOf(providers);
	}

	/**
	 * The providers authenticating each request, in the order they are asked.
	 */
	public List<CredentialProvider> getProviders() {
		return _providers;
	}

	@Override
	public void authenticate(RequestAuthentication request) {
		for (CredentialProvider provider : _providers) {
			provider.authenticate(request);
		}
	}

	/**
	 * Passes the rejection on to all providers, since the response does not tell which of the
	 * credentials the server rejected.
	 */
	@Override
	public void invalidate() {
		for (CredentialProvider provider : _providers) {
			provider.invalidate();
		}
	}

	/**
	 * Whether all providers can add their credentials now.
	 */
	@Override
	public boolean isAvailable() {
		for (CredentialProvider provider : _providers) {
			if (!provider.isAvailable()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The {@link CredentialProvider#reference() reference} of the first provider that is not
	 * {@link #isAvailable() available}, so that a user is told the secret that is missing; if all
	 * are available, the first reference a provider tells.
	 */
	@Override
	public ResKey reference() {
		ResKey first = null;
		for (CredentialProvider provider : _providers) {
			ResKey reference = provider.reference();
			if (!provider.isAvailable() && reference != null) {
				return reference;
			}
			if (first == null) {
				first = reference;
			}
		}
		return first;
	}

}
